package ru.teacher.helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/** Распознавание текста на фото и в PDF прямо в телефоне (Tesseract, русский язык). */
object Ocr {
    private const val MAX_PDF_PAGES = 5

    private fun withTess(ctx: Context, block: (TessBaseAPI) -> String): String {
        val base = File(ctx.filesDir, "tess")
        val td = File(base, "tessdata").apply { mkdirs() }
        val f = File(td, "rus.traineddata")
        if (!f.exists() || f.length() < 1000) {
            ctx.assets.open("tessdata/rus.traineddata").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        }
        val t = TessBaseAPI()
        try {
            if (!t.init(base.absolutePath, "rus")) return ""
            return block(t)
        } finally {
            t.recycle()
        }
    }

    fun run(ctx: Context, uri: Uri): String = withTess(ctx) { t ->
        t.setImage(load(ctx, uri))
        t.getUTF8Text() ?: ""
    }

    /** PDF: страницы рисуются в картинки и распознаются (первые 5 страниц). */
    fun runPdf(ctx: Context, uri: Uri): String = withTess(ctx) { t ->
        val sb = StringBuilder()
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return@withTess ""
        PdfRenderer(pfd).use { r ->
            for (i in 0 until minOf(r.pageCount, MAX_PDF_PAGES)) {
                r.openPage(i).use { pg ->
                    val bmp = Bitmap.createBitmap(pg.width * 3, pg.height * 3, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    t.setImage(bmp)
                    sb.append(t.getUTF8Text() ?: "").append("\n")
                    bmp.recycle()
                }
            }
        }
        sb.toString()
    }

    private fun load(ctx: Context, uri: Uri): Bitmap {
        val cr = ctx.contentResolver
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > 3000) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        var b = cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o2) }!!
        val orient = cr.openInputStream(uri)!!.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        val deg = when (orient) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (deg != 0f) {
            val m = Matrix().apply { postRotate(deg) }
            b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        }
        return b
    }
}
