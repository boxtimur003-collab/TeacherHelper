package ru.teacher.helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/** Распознавание текста на фото прямо в телефоне (Tesseract, русский язык). */
object Ocr {
    fun run(ctx: Context, uri: Uri): String {
        val bmp = load(ctx, uri)
        val base = File(ctx.filesDir, "tess")
        val td = File(base, "tessdata").apply { mkdirs() }
        val f = File(td, "rus.traineddata")
        if (!f.exists() || f.length() < 1000) {
            ctx.assets.open("tessdata/rus.traineddata").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        }
        val t = TessBaseAPI()
        try {
            if (!t.init(base.absolutePath, "rus")) return ""
            t.setImage(bmp)
            return t.getUTF8Text() ?: ""
        } finally {
            t.recycle()
        }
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
