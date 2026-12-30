package ru.teacher.helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Распознавание текста на фото и в PDF прямо в телефоне (Tesseract, русский, модель tessdata_best).
 * Чтобы читалось лучше, фото сначала готовится: выравнивается яркость и контраст, тёмный фон
 * переворачивается, наклон строк исправляется, тень и неровный свет убираются адаптивной бинаризацией.
 * Сверяются автоматическое и одноблочное распознавание; бинаризация помогает при низкой уверенности или неоднородной освещённости.
 * После распознавания типичные ошибки (латиница вместо кириллицы, цифры внутри слов) исправляются по словарю.
 */
object Ocr {
    private const val MAX_PDF_PAGES = 5
    private const val MODEL_VERSION = "best-1"

    private fun withTess(ctx: Context, block: (TessBaseAPI) -> String): String {
        val base = File(ctx.filesDir, "tess")
        val td = File(base, "tessdata").apply { mkdirs() }
        val f = File(td, "rus.traineddata")
        val mark = File(td, "rus.version")
        // модель заменилась — копируем заново
        if (!f.exists() || f.length() < 1000 || !mark.exists() || mark.readText() != MODEL_VERSION) {
            ctx.assets.open("tessdata/rus.traineddata").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            mark.writeText(MODEL_VERSION)
        }
        val t = TessBaseAPI()
        try {
            if (!t.init(base.absolutePath, "rus")) return ""
            t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            t.setVariable("preserve_interword_spaces", "1")
            t.setVariable("user_defined_dpi", "300")
            return block(t)
        } finally {
            t.recycle()
        }
    }

    private fun read(t: TessBaseAPI, bmp: Bitmap, singleBlock: Boolean): OcrRead {
        t.setPageSegMode(if (singleBlock) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK else TessBaseAPI.PageSegMode.PSM_AUTO)
        t.setImage(bmp)
        val text = t.getUTF8Text() ?: ""
        return OcrRead(text, t.meanConfidence(), singleBlock)
    }

    private fun recognize(
        t: TessBaseAPI,
        bmp: Bitmap,
        onStatus: (String) -> Unit,
        unevenLighting: Boolean,
        binary: () -> Bitmap,
    ): OcrRead {
        val automatic = read(t, bmp, false)
        // PSM_AUTO may confidently omit isolated task numbers or even a whole cropped line.
        onStatus("Уточняю распознавание…")
        val block = read(t, bmp, true)
        var best = OcrSelection.prefer(automatic, block)
        if (OcrSelection.shouldTryBinary(best, unevenLighting)) {
            onStatus("Убираю тени и уточняю текст…")
            val alt = binary()
            try {
                best = OcrSelection.preferBinary(best, read(t, alt, best.singleBlock), unevenLighting)
            } finally { alt.recycle() }
        }
        return best
    }

    /** Фото: onStatus сообщает этап («Улучшаю изображение…», «Распознаю…»). */
    fun run(ctx: Context, uri: Uri, onStatus: (String) -> Unit = {}): String = withTess(ctx) { t ->
        onStatus("Улучшаю изображение…")
        val src = load(ctx, uri)
        val prepared = try { prepare(src, detectOutline = true) } finally { src.recycle() }
        onStatus("Распознаю текст…")
        val ordinary = recognizePrepared(t, prepared, onStatus)
        val page = prepared.outline
        // The original reading always wins unless a complete, independently
        // measured sheet provides a clearly better actual OCR alternative.
        val best = if (ordinary.confidence < OcrSelection.GOOD_CONFIDENCE && page != null) {
            OcrPageOutline.preferRetry(ordinary) {
                onStatus("Уточняю перспективу листа…")
                val corrected = rectify(page) ?: return@preferRetry null
                val retry = try { prepare(corrected) } finally { corrected.recycle() }
                recognizePrepared(t, retry, onStatus)
            }
        } else ordinary
        OcrFix.clean(best.text)
    }

    private fun recognizePrepared(t: TessBaseAPI, p: Prepared, onStatus: (String) -> Unit): OcrRead {
        val b = p.gray.toBitmap()
        return try {
            recognize(t, b, onStatus, p.unevenLighting) { (p.binary ?: binarize(p.gray)).toBitmap() }
        } finally { b.recycle() }
    }

    /** PDF: страницы рисуются в картинки и распознаются (первые 5 страниц). После каждой страницы вызывается onPart с текстом на данный момент. */
    fun runPdf(ctx: Context, uri: Uri, onStatus: (String) -> Unit = {}, onPart: (String) -> Unit = {}): String = withTess(ctx) { t ->
        val sb = StringBuilder()
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return@withTess ""
        PdfRenderer(pfd).use { r ->
            val n = minOf(r.pageCount, MAX_PDF_PAGES)
            for (i in 0 until n) {
                onStatus("Распознаю PDF: страница ${i + 1} из $n…")
                r.openPage(i).use { pg ->
                    // 3x for normal pages; bound very large/unusual PDF page bitmaps.
                    require(pg.width > 0 && pg.height > 0)
                    val scale = minOf(3.0, 3600.0 / max(pg.width, pg.height),
                        Math.sqrt(8_000_000.0 / (pg.width.toDouble() * pg.height)))
                    val bmp = Bitmap.createBitmap(max(1, (pg.width * scale).toInt()),
                        max(1, (pg.height * scale).toInt()), Bitmap.Config.ARGB_8888)
                    try {
                        bmp.eraseColor(Color.WHITE)
                        pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val unevenLighting = OcrSelection.hasUnevenLighting(bmp.width, bmp.height) { x, y ->
                            OcrSelection.grayOnWhite(bmp.getPixel(x, y))
                        }
                        val best = recognize(t, bmp, { onStatus("Уточняю PDF: страница ${i + 1} из $n…") },
                            unevenLighting) {
                            val prepared = prepare(bmp)
                            (prepared.binary ?: binarize(prepared.gray)).toBitmap()
                        }
                        sb.append(OcrFix.clean(best.text)).append("\n")
                    } finally { bmp.recycle() }
                }
                onPart(sb.toString().trim())
            }
        }
        sb.toString()
    }

    // ---------- загрузка ----------

    private fun load(ctx: Context, uri: Uri): Bitmap {
        val cr = ctx.contentResolver
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > 3600) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        var b = cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o2) }!!
        val orient = runCatching {
            cr.openInputStream(uri)!!.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        // BitmapFactory returns the stored raster, not an EXIF-corrected photograph.
        // Both reflection and rotation are necessary for mirrored camera images.
        val matrix = OcrPhotoOrientation.matrixValues(orient)
        if (matrix != null) {
            val m = Matrix().apply { setValues(matrix) }
            val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
            if (r !== b) b.recycle()
            b = r
        }
        return b
    }

    // ---------- подготовка изображения ----------

    private class Gray(val w: Int, val h: Int, val px: ByteArray) {
        fun at(i: Int) = px[i].toInt() and 255

        fun toBitmap(): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            var success = false
            try {
                val row = IntArray(w)
                for (y in 0 until h) {
                    val o = y * w
                    for (x in 0 until w) {
                        val v = px[o + x].toInt() and 255
                        row[x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    }
                    bmp.setPixels(row, 0, w, 0, y, w, 1)
                }
                success = true
                return bmp
            } finally { if (!success) bmp.recycle() }
        }
    }

    private fun fromBitmap(b: Bitmap): Gray {
        val w = b.width
        val h = b.height
        val row = IntArray(w)
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            val o = y * w
            for (x in 0 until w) {
                out[o + x] = OcrSelection.grayOnWhite(row[x]).toByte()
            }
        }
        return Gray(w, h, out)
    }

    /** Масштаб, оттенки серого, растяжение контраста, переворот тёмного фона, исправление наклона. */
    private class Page(val raw: Gray, val quad: OcrPageOutline.Quad)
    private class Prepared(val gray: Gray, val binary: Gray?, val unevenLighting: Boolean, val outline: Page?)
    private fun prepare(src: Bitmap, detectOutline: Boolean = false): Prepared {
        // буквы должны быть достаточно крупными: мелкие фото увеличиваем, огромные уменьшаем
        val longSide = max(src.width, src.height)
        var scale = when {
            longSide < 1800 -> 2200f / longSide
            longSide > 3000 -> 3000f / longSide
            else -> 1f
        }
        if (src.width.toLong() * src.height * scale * scale > 8_000_000L) {
            scale = Math.sqrt(8_000_000.0 / (src.width.toDouble() * src.height)).toFloat()
        }
        val scaled = if (abs(scale - 1f) > 0.02f) {
            Bitmap.createScaledBitmap(src, max(1, (src.width * scale).roundToInt()), max(1, (src.height * scale).roundToInt()), true)
        } else src
        var g = try { fromBitmap(scaled) } finally { if (scaled !== src) scaled.recycle() }
        val outline = if (detectOutline) OcrPageOutline.optional<Page?>(null) {
            OcrPageOutline.detect(g.w, g.h, g.px)?.let { Page(g, it) }
        } else null
        val unevenLighting = OcrSelection.hasUnevenLighting(g.w, g.h) { x, y -> g.at(y * g.w + x) }
        g = stretch(g)
        val binary = binarize(g)
        val angle = skewAngle(binary)
        return if (abs(angle) >= 0.4f) Prepared(rotate(g, -angle), null, unevenLighting, outline) else Prepared(g, binary, unevenLighting, outline)
    }

    /** One bounded perspective mapping, using the measured expanded page corners. */
    private fun rectify(page: Page): Bitmap? {
        val q = page.quad
        if (q.width <= 0 || q.height <= 0 || q.width.toLong() * q.height > 8_000_000L) return null
        val points = q.corners.flatMap { listOf(it.x.toFloat(), it.y.toFloat()) }.toFloatArray()
        val w = q.width.toFloat(); val h = q.height.toFloat()
        val m = Matrix()
        if (!m.setPolyToPoly(points, 0, floatArrayOf(0f,0f,w,0f,w,h,0f,h), 0, 4)) return null
        val src = page.raw.toBitmap()
        try {
            val out = Bitmap.createBitmap(q.width, q.height, Bitmap.Config.ARGB_8888)
            var success = false
            try {
                out.eraseColor(Color.WHITE)
                Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
                success = true
                return out
            } finally { if (!success) out.recycle() }
        } finally { src.recycle() }
    }

    /** Растягивает яркость между 1% и 99% и переворачивает светлый текст на тёмном. */
    private fun stretch(g: Gray): Gray = Gray(g.w, g.h, OcrSelection.stretchGrayscale(g.px))

    /** Адаптивная бинаризация: пиксель чёрный, если заметно темнее среднего в своей окрестности. Убирает тени и неровный свет. */
    private fun binarize(g: Gray): Gray {
        val w = g.w
        val h = g.h
        NativeCore.binarize(g.px, w, h)?.let { return Gray(w, h, it) }
        val w1 = w + 1
        val integ = IntArray(w1 * (h + 1))
        for (y in 1..h) {
            var rowSum = 0
            val o = (y - 1) * w
            for (x in 1..w) {
                rowSum += g.at(o + x - 1)
                integ[y * w1 + x] = integ[(y - 1) * w1 + x] + rowSum
            }
        }
        val r = max(16, min(w, h) / 40)
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - r)
            val y1 = min(h, y + r + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - r)
                val x1 = min(w, x + r + 1)
                val sum = integ[y1 * w1 + x1] - integ[y0 * w1 + x1] - integ[y1 * w1 + x0] + integ[y0 * w1 + x0]
                val cnt = (x1 - x0) * (y1 - y0)
                val mean = sum / cnt
                val v = g.at(y * w + x)
                out[y * w + x] = (if (v < mean * 0.85f) 0 else 255).toByte()
            }
        }
        return Gray(w, h, out)
    }

    /** Conservative correction of measured text-line tilt. */
    private fun skewAngle(bin: Gray): Float = OcrSkew.angle(bin.w, bin.h, bin.px)

    /** Поворот вокруг центра на белом фоне, размер не меняется. */
    private fun rotate(g: Gray, deg: Float): Gray {
        val src = g.toBitmap()
        try {
            val dst = Bitmap.createBitmap(g.w, g.h, Bitmap.Config.ARGB_8888)
            try {
                dst.eraseColor(Color.WHITE)
                val m = Matrix().apply { postRotate(deg, g.w / 2f, g.h / 2f) }
                Canvas(dst).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
                return fromBitmap(dst)
            } finally { dst.recycle() }
        } finally { src.recycle() }
    }
}
