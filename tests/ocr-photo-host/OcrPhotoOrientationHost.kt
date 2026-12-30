package ru.teacher.helper

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Host projection of the product Matrix coefficients on whole-pixel centres. Android's
 * Bitmap.createBitmap translates transformed bounds to zero; test uses that same geometry.
 */
private fun corrected(input: BufferedImage, orientation: Int): BufferedImage {
    val m = OcrPhotoOrientation.matrixValues(orientation) ?: return input
    val a = m[0].toInt(); val b = m[1].toInt(); val c = m[3].toInt(); val d = m[4].toInt()
    check(m.slice(6..8) == listOf(0f,0f,1f) && m[2] == 0f && m[5] == 0f)
    check(kotlin.math.abs(a*d-b*c) == 1)
    val w = input.width; val h = input.height
    val minX = minOf(0,a*(w-1),b*(h-1),a*(w-1)+b*(h-1))
    val minY = minOf(0,c*(w-1),d*(h-1),c*(w-1)+d*(h-1))
    val maxX = maxOf(0,a*(w-1),b*(h-1),a*(w-1)+b*(h-1))
    val maxY = maxOf(0,c*(w-1),d*(h-1),c*(w-1)+d*(h-1))
    val result = BufferedImage(maxX-minX+1,maxY-minY+1,BufferedImage.TYPE_BYTE_GRAY)
    for (y in 0 until h) for (x in 0 until w) {
        result.raster.setSample(a*x+b*y-minX,c*x+d*y-minY,0,input.raster.getSample(x,y,0))
    }
    return result
}

fun main(args:Array<String>) {
    val input = BufferedImage(3,2,BufferedImage.TYPE_BYTE_GRAY)
    for (i in 0..5) input.raster.setSample(i % 3,i / 3,0,i+1)
    val expected = listOf(
        listOf(1,2,3,4,5,6),listOf(3,2,1,6,5,4),listOf(6,5,4,3,2,1),listOf(4,5,6,1,2,3),
        listOf(1,4,2,5,3,6),listOf(4,1,5,2,6,3),listOf(6,3,5,2,4,1),listOf(3,6,2,5,1,4)
    )
    for (tag in 1..8) {
        val r=corrected(input,tag)
        check(r.width == if(tag<5)3 else 2)
        check(r.height == if(tag<5)2 else 3)
        check((0..5).map{r.raster.getSample(it%r.width,it/r.width,0)}==expected[tag-1]) { "orientation $tag" }
    }
    for(tag in listOf(0,-1,9,Int.MAX_VALUE)) check(OcrPhotoOrientation.matrixValues(tag)==null)
    println("PASS all eight orientations on asymmetric 3x2 raster; undefined/invalid leave untouched")
    if(args.isNotEmpty()) for(tag in 1..8){
        val f=File(args[0],"exif$tag-raw.png")
        val upright=corrected(ImageIO.read(f),tag)
        check(upright.width==1200 && upright.height==440)
        ImageIO.write(upright,"png",File(args[0],"exif$tag-corrected.png"))
    }
}
