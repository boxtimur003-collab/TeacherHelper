package ru.teacher.helper

import java.io.File
import kotlin.math.roundToInt

// Host-only stand-in for dictionary lookup; production uses the actual Dict.exactKnown.
object Dict {
    private val known = setOf("слово", "земля")
    fun exactKnown(word: String) = word.lowercase() in known
}

// Frozen baseline projection from build47 Ocr.kt for a real-model regression comparison.
private fun legacySkew(w: Int, h: Int, px: ByteArray): Float {
    val step = kotlin.math.max(1, w / 700)
    val sw = w / step
    val sh = h / step
    val xs = ArrayList<Int>()
    val ys = ArrayList<Int>()
    for (y in 0 until sh) for (x in 0 until sw) {
        if (px[y * step * w + x * step].toInt() == 0) { xs.add(x); ys.add(y) }
    }
    if (xs.size < 500) return 0f
    val hist = IntArray(sh + 2 * sw + 4)
    var bestAngle = 0f
    var bestScore = -1.0
    for (halfDegree in -12..12) {
        val a = halfDegree * 0.5f
        val rad = a * kotlin.math.PI.toFloat() / 180f
        val c = kotlin.math.cos(rad)
        val sin = kotlin.math.sin(rad)
        hist.fill(0)
        for (i in xs.indices) hist[(ys[i] * c - xs[i] * sin).roundToInt() + sw]++
        val score = hist.sumOf { it.toDouble() * it }
        if (score > bestScore) { bestAngle = a; bestScore = score }
    }
    return bestAngle
}

fun main(args: Array<String>) {
    if (args.firstOrNull() == "outline") {
        val w = args[1].toInt(); val h = args[2].toInt()
        val q = OcrPageOutline.detect(w,h,File(args[3]).readBytes())
        if(q == null) print("none") else print("${q.width} ${q.height} "+q.corners.joinToString(" "){"${it.x} ${it.y}"})
        return
    }

    if (args.firstOrNull() == "skew") {
        val w = args[1].toInt(); val h = args[2].toInt()
        val px = File(args[3]).readBytes()
        require(px.size == w * h)
        print("${legacySkew(w,h,px)} ${OcrSkew.angle(w,h,px)}")
        return
    }
    if (args.firstOrNull() == "mode") {
        val first = OcrRead(File(args[1]).readText(), args[2].toInt())
        val other = OcrRead(File(args[3]).readText(), args[4].toInt(), true)
        print(if (OcrSelection.prefer(first, other).singleBlock) 6 else 3)
        return
    }
    if (args.firstOrNull() == "clean") {
        print(OcrFix.clean(File(args[1]).readText()))
        return
    }

    if (args.firstOrNull() == "choose") {
        val first = OcrRead(File(args[1]).readText(), args[2].toInt())
        val other = OcrRead(File(args[3]).readText(), args[4].toInt(), true)
        print(OcrSelection.prefer(first, other).text)
        return
    }

    if (args.firstOrNull() == "lighting") {
        val w = args[1].toInt()
        val h = args[2].toInt()
        val pixels = File(args[3]).readBytes()
        require(pixels.size == w * h)
        print(OcrSelection.hasUnevenLighting(w, h) { x, y -> pixels[y * w + x].toInt() and 255 })
        return
    }
    if (args.firstOrNull() == "stretch") {
        File(args[2]).writeBytes(OcrSelection.stretchGrayscale(File(args[1]).readBytes()))
        return
    }
    if (args.firstOrNull() == "binary") {
        val first = OcrRead(File(args[1]).readText(), args[2].toInt())
        val binary = OcrRead(File(args[3]).readText(), args[4].toInt())
        print(OcrSelection.preferBinary(first, binary, args[5].toBoolean()).text)
        return
    }

    fun r(t: String, c: Int, block: Boolean = false) = OcrRead(t, c, block)
    val original = r("Задание № 10. Укажите все варианты.", 70)
    val improved = r("Задание № 10. Укажите все варианты. Подберите слово.", 96)
    check(OcrPageOutline.optional<String?>(null) { throw IllegalArgumentException("outline failure") } == null)
    check(OcrPageOutline.preferRetry(original) { null } == original)
    check(OcrPageOutline.preferRetry(original) { throw IllegalArgumentException("matrix failure") } == original)
    check(OcrPageOutline.preferRetry(original) { throw IllegalStateException("OCR retry failure") } == original)
    check(OcrPageOutline.preferRetry(original) { improved } == improved)
    check(OcrPageOutline.preferRetry(original) { r("Неверная строка", 40) } == original)
    val confident=original.copy(confidence=95)
    check(OcrPageOutline.preferRetry(confident) { error("unnecessary retry") } == confident)
    var cancelled=false
    try { OcrPageOutline.preferRetry(original) { throw java.util.concurrent.CancellationException("cancel") } }
    catch (_: java.util.concurrent.CancellationException) { cancelled=true }
    check(cancelled)
    var fatal=false
    try { OcrPageOutline.preferRetry(original) { throw OutOfMemoryError("synthetic fatal error") } }
    catch (_: OutOfMemoryError) { fatal=true }
    check(fatal)
    println("OCR OPTIONAL PERSPECTIVE FALLBACK PASS: null/runtime exception preserves original, cancellation/fatal propagate, improved real read selected")
    val a = r("Задание № 10\nУкажите ответ.", 94)
    val same = r("Задание № 10 Укажите ответ.", 99, true)
    check(OcrSelection.prefer(a, same) == a)
    val add = r("Задание № 10\nУкажите ответ.\n1", 90, true)
    check(OcrSelection.prefer(a, add) == add)
    check(OcrSelection.prefer(a, add.copy(confidence = 80)) == a)
    check(OcrSelection.prefer(a, r("Задание № 10", 99, true)) == a)
    check(OcrSelection.prefer(a, r("Укажите ответ. Задание № 10", 99, true)) == a)
    check(OcrSelection.prefer(r("", 0), r("Я", 94, true)).text == "Я")
    check(OcrSelection.prefer(r("", 0), r("Я", 0, true)).text.isEmpty())
    check(OcrSelection.prefer(r("Заdание № 10", 58), r("Задание № 10", 95, true)).text == "Задание № 10")
    check(OcrSelection.prefer(r("Задание № 10", 90), r("Задание № 11", 99, true)).text == "Задание № 10")

    // High average confidence can hide severe missing-text cases under a shadow.
    val partial = r("все варианты. ь.", 92)
    val full = r("Задание № 10. Укажите все варианты. 1) пр..бежать; 2) пр..красный.", 94)
    check(!OcrSelection.shouldTryBinary(partial, false))
    check(OcrSelection.shouldTryBinary(partial, true))
    check(OcrSelection.preferBinary(partial, full, true) == full)
    check(OcrSelection.preferBinary(partial, full, false) == partial)
    check(OcrSelection.preferBinary(partial, full.copy(confidence = 70), true) == partial)
    check(OcrSelection.preferBinary(partial, full.copy(text = "Новые варианты. Один два три четыре пять."), true) == partial)
    check(OcrSelection.preferBinary(partial, full.copy(text = "варианты. все. Текст один два три четыре пять."), true) == partial)
    check(OcrSelection.hasUnevenLighting(1200, 500) { x, _ -> 110 + x * 140 / 1200 })
    check(OcrSelection.hasUnevenLighting(500, 1400) { _, y -> 100 + y * 140 / 1400 })
    check(!OcrSelection.hasUnevenLighting(1200, 500) { _, _ -> 240 })
    check(!OcrSelection.hasUnevenLighting(1200, 500) { _, y -> if (y < 100) 30 else 245 })
    check(!OcrSelection.hasUnevenLighting(100, 100) { x, _ -> x })

    check(OcrSelection.grayOnWhite(0x00000000) == 255)
    check(OcrSelection.grayOnWhite(0xFF000000.toInt()) == 0)
    check(OcrSelection.grayOnWhite(0x80000000.toInt()) == 127)
    check(OcrSelection.grayOnWhite(0xFFFFFFFF.toInt()) == 255)
    check(OcrSelection.grayOnWhite(0xFF008000.toInt()) == 75)

    check(OcrFix.clean("русско-\nанглийский") == "русско-\nанглийский")
    check(OcrFix.clean("пр..бежать  з_мля  10") == "пр..бежать  з_мля  10")
    check(OcrFix.clean("слoво") == "слово")
    check(OcrFix.clean("землЯ").equals("землЯ"))
    check(OcrFix.clean("хeнт") == "хeнт") // unknown: do not make a guess
    check(OcrFix.clean("сл0во") == "слово")
    check(OcrFix.clean("м0дeль") == "м0дeль") // unknown even after all replacements
    println("OCR policy, alpha and conservative text cleanup: PASS")
}
