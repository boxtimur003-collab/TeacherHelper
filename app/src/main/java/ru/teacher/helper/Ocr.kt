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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Распознавание текста на фото и в PDF прямо в телефоне (Tesseract, русский, модель tessdata_best).
 * Чтобы читалось лучше, фото сначала готовится: выравнивается яркость и контраст, тёмный фон
 * переворачивается, наклон строк исправляется, тень и неровный свет убираются адаптивной бинаризацией.
 * Если первый проход уверенный — берём его, иначе пробуем второй вариант и выбираем лучший по уверенности.
 * После распознавания типичные ошибки (латиница вместо кириллицы, цифры внутри слов) исправляются по словарю.
 */
object Ocr {
    private const val MAX_PDF_PAGES = 5
    private const val MODEL_VERSION = "best-1"
    private const val GOOD_CONF = 86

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

    private class Read(val text: String, val conf: Int)

    private fun read(t: TessBaseAPI, bmp: Bitmap): Read {
        t.setImage(bmp)
        val s = t.getUTF8Text() ?: ""
        return Read(s, t.meanConfidence())
    }

    /** Фото: onStatus сообщает этап («Улучшаю изображение…», «Распознаю…»). */
    fun run(ctx: Context, uri: Uri, onStatus: (String) -> Unit = {}): String = withTess(ctx) { t ->
        onStatus("Улучшаю изображение…")
        val src = load(ctx, uri)
        val prepared = prepare(src)
        val g = prepared.gray
        src.recycle()
        onStatus("Распознаю текст…")
        val a = g.toBitmap()
        val ra = read(t, a)
        a.recycle()
        var best = ra
        if (ra.conf < GOOD_CONF) {
            onStatus("Уточняю распознавание…")
            val b = (prepared.binary ?: binarize(g)).toBitmap()
            val rb = read(t, b)
            b.recycle()
            if (rb.conf > ra.conf) best = rb
        }
        OcrFix.clean(best.text)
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
                    // цифровой PDF чистый: достаточно одного прохода без бинаризации
                    val bmp = Bitmap.createBitmap(pg.width * 3, pg.height * 3, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val txt = read(t, bmp).text
                    bmp.recycle()
                    sb.append(OcrFix.clean(txt)).append("\n")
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
        val deg = when (orient) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (deg != 0f) {
            val m = Matrix().apply { postRotate(deg) }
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
            val row = IntArray(w)
            for (y in 0 until h) {
                val o = y * w
                for (x in 0 until w) {
                    val v = px[o + x].toInt() and 255
                    row[x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                }
                bmp.setPixels(row, 0, w, 0, y, w, 1)
            }
            return bmp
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
                val c = row[x]
                val r = (c shr 16) and 255
                val g = (c shr 8) and 255
                val bl = c and 255
                out[o + x] = ((r * 299 + g * 587 + bl * 114) / 1000).toByte()
            }
        }
        return Gray(w, h, out)
    }

    /** Масштаб, оттенки серого, растяжение контраста, переворот тёмного фона, исправление наклона. */
    private class Prepared(val gray: Gray, val binary: Gray?)
    private fun prepare(src: Bitmap): Prepared {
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
        var g = fromBitmap(scaled)
        if (scaled !== src) scaled.recycle()
        g = stretch(g)
        val binary = binarize(g)
        val angle = skewAngle(binary)
        return if (abs(angle) >= 0.4f) Prepared(rotate(g, -angle), null) else Prepared(g, binary)
    }

    /** Растягивает яркость между 1% и 99% и переворачивает светлый текст на тёмном. */
    private fun stretch(g: Gray): Gray {
        val hist = IntArray(256)
        for (i in g.px.indices) hist[g.at(i)]++
        val total = g.px.size
        var lo = 0
        var acc = 0
        while (lo < 255 && acc + hist[lo] < total * 0.01) { acc += hist[lo]; lo++ }
        var hi = 255
        acc = 0
        while (hi > 0 && acc + hist[hi] < total * 0.01) { acc += hist[hi]; hi-- }
        if (hi - lo < 20) return g
        // медиана: если фон тёмный, переворачиваем
        var med = 0
        acc = 0
        while (med < 255 && acc + hist[med] < total / 2) { acc += hist[med]; med++ }
        val invert = med < lo + (hi - lo) * 0.45
        val out = ByteArray(total)
        val k = 255f / (hi - lo)
        for (i in 0 until total) {
            var v = ((g.at(i) - lo) * k).toInt().coerceIn(0, 255)
            if (invert) v = 255 - v
            out[i] = v.toByte()
        }
        return Gray(g.w, g.h, out)
    }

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

    /** Угол наклона строк (градусы, по часовой) по профилю проекций тёмных точек; ищем от −6° до +6°. */
    private fun skewAngle(bin: Gray): Float {
        val step = max(1, bin.w / 700)
        val sw = bin.w / step
        val sh = bin.h / step
        val xs = ArrayList<Int>()
        val ys = ArrayList<Int>()
        for (y in 0 until sh) {
            for (x in 0 until sw) {
                if (bin.at(y * step * bin.w + x * step) == 0) { xs.add(x); ys.add(y) }
            }
        }
        if (xs.size < 500) return 0f
        val xa = xs.toIntArray()
        val ya = ys.toIntArray()
        var bestAngle = 0f
        var bestScore = -1.0
        val hist = IntArray(sh + 2 * sw + 4)
        var a = -6.0f
        while (a <= 6.0f) {
            val rad = a * PI.toFloat() / 180f
            val c = cos(rad)
            val s = sin(rad)
            java.util.Arrays.fill(hist, 0)
            for (i in xa.indices) {
                hist[(ya[i] * c - xa[i] * s).roundToInt() + sw]++
            }
            var score = 0.0
            for (v in hist) score += v.toDouble() * v
            if (score > bestScore) { bestScore = score; bestAngle = a }
            a += 0.5f
        }
        return bestAngle
    }

    /** Поворот вокруг центра на белом фоне, размер не меняется. */
    private fun rotate(g: Gray, deg: Float): Gray {
        val src = g.toBitmap()
        val dst = Bitmap.createBitmap(g.w, g.h, Bitmap.Config.ARGB_8888)
        dst.eraseColor(Color.WHITE)
        val m = Matrix().apply { postRotate(deg, g.w / 2f, g.h / 2f) }
        Canvas(dst).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
        src.recycle()
        val res = fromBitmap(dst)
        dst.recycle()
        return res
    }
}
