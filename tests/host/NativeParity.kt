package ru.teacher.helper

import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import kotlin.random.Random
import kotlin.system.measureNanoTime

fun mapped(path: String) = RandomAccessFile(path, "r").use {
    SortedFile(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()))
}

fun oldBinary(px: ByteArray, w: Int, h: Int): ByteArray {
    val stride = w + 1
    val integ = IntArray(stride * (h + 1))
    for (y in 1..h) {
        var row = 0
        for (x in 1..w) {
            row += px[(y - 1) * w + x - 1].toInt() and 255
            integ[y * stride + x] = integ[(y - 1) * stride + x] + row
        }
    }
    val r = maxOf(16, minOf(w, h) / 40)
    return ByteArray(w * h) { i ->
        val x = i % w; val y = i / w
        val x0 = maxOf(0,x-r); val x1 = minOf(w,x+r+1)
        val y0 = maxOf(0,y-r); val y1 = minOf(h,y+r+1)
        val mean = (integ[y1*stride+x1]-integ[y0*stride+x1]-integ[y1*stride+x0]+integ[y0*stride+x0])/((x1-x0)*(y1-y0))
        (if ((px[i].toInt() and 255) < mean * .85f) 0 else 255).toByte()
    }
}
fun main(args: Array<String>) {
    check(NativeCore.available) { "JNI not loaded" }
    val words = mapped(args[0]); val stress = mapped(args[1])
    val typos = listOf("паралелграм","сдесь","вдоме","превет","карова","русмкий","подьезд","здраствуйте","извените","кафэ","чюдо","тёплыи","трансформаторр","абвгде","фтшыи")
    val patterns = listOf("к?рта","в?сна","?дравница","з?мля","??рта","??????","?ё?","при?ти","дв?рь","сло??","???")
    fun test(): List<List<String>> = typos.map { Suggester.suggest(words,stress,it) } + patterns.map { Suggester.matchPattern(words,stress,it) }
    // Warm up both paths and then compare every candidate including order.
    NativeCore.enabled = false; val expected = test()
    NativeCore.enabled = true; val actual = test()
    check(expected==actual) { (typos+patterns).zip(expected.zip(actual)).filter { it.second.first!=it.second.second }.toString() }
    NativeCore.enabled = false; val baseline=measureNanoTime { check(test()==expected) }
    NativeCore.enabled = true; val native=measureNanoTime { check(test()==expected) }
    println("Dictionary parity: ${expected.size} exact ordered cases; Kotlin ${baseline/1e6} ms, C++ ${native/1e6} ms; ${baseline.toDouble()/native}x")
    val rng=Random(87)
    for ((w,h) in listOf(1 to 1, 5 to 9, 37 to 49, 100 to 20, 200 to 147, 1000 to 900)) {
        val src=rng.nextBytes(w*h)
        check(NativeCore.binarize(src,w,h)!!.contentEquals(oldBinary(src,w,h))) { "binary parity $w x $h" }
    }
    val w=2800; val h=2000; val src=rng.nextBytes(w*h)
    val expect=oldBinary(src,w,h); check(NativeCore.binarize(src,w,h)!!.contentEquals(expect))
    val b=measureNanoTime { check(oldBinary(src,w,h).contentEquals(expect)) }
    val n=measureNanoTime { check(NativeCore.binarize(src,w,h)!!.contentEquals(expect)) }
    println("OCR binary parity: 7 exact images; 5.6MP Kotlin ${b/1e6} ms, C++ ${n/1e6} ms; ${b.toDouble()/n}x")
}
