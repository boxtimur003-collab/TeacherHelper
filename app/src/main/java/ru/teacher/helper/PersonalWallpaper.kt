package ru.teacher.helper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

/** All image I/O/decoding happens off the UI thread, no storage permission or network. */
internal object PersonalWallpaper {
    private const val NAME = "teacher-wallpaper.jpg"
    private const val LIMIT = 1500
    fun exists(ctx: Context) = File(ctx.filesDir,NAME).isFile
    fun key(ctx:Context):String = "photo:" + File(ctx.filesDir,NAME).lastModified()
    fun load(ctx: Context): Bitmap? = BitmapFactory.decodeFile(File(ctx.filesDir,NAME).absolutePath)
    @Synchronized fun save(ctx:Context,uri:Uri): String {
        val cr=ctx.contentResolver
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
        check(bounds.outWidth>0 && bounds.outHeight>0){"Не удалось прочитать изображение"}
        val sample=wallpaperSample(bounds.outWidth,bounds.outHeight,LIMIT)
        val options=BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888}
        var bmp=cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,options) }
            ?: error("Изображение не открылось")
        val tmp=File(ctx.filesDir,"$NAME.partial")
        try {
            val rotation=runCatching{cr.openInputStream(uri)?.use { stream ->
                val exif=ExifInterface(stream)
                when(exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)){
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }}.getOrNull() ?: 0f
            if(rotation!=0f){
                val rotated=Bitmap.createBitmap(bmp,0,0,bmp.width,bmp.height,Matrix().apply{postRotate(rotation)},true)
                if(rotated!==bmp){bmp.recycle();bmp=rotated}
            }
            FileOutputStream(tmp).use { out -> check(bmp.compress(Bitmap.CompressFormat.JPEG,82,out));out.fd.sync() }
            check(tmp.renameTo(File(ctx.filesDir,NAME))){"Не удалось сохранить фон"}
            return key(ctx)
        }finally{ bmp.recycle();tmp.delete() }
    }
    @Synchronized fun remove(ctx:Context){File(ctx.filesDir,NAME).delete()}
}
