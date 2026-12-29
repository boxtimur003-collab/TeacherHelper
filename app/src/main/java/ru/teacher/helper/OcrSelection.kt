package ru.teacher.helper

/** Conservative selection between real OCR reads of the same pixels. Never concatenate or invent text. */
internal data class OcrRead(val text: String, val confidence: Int, val singleBlock: Boolean = false)

internal object OcrSelection {
    const val GOOD_CONFIDENCE = 86
    private fun words(text: String): List<String> = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    private fun meaningful(text: String) = text.count { it.isLetterOrDigit() }
    private fun subsequence(needle: List<String>, haystack: List<String>): Boolean {
        var i = 0
        for (word in haystack) if (i < needle.size && word == needle[i]) i++
        return i == needle.size
    }

    /**
     * Confidence is averaged only over *recognized* words, not missing words.
     * Prefer an alternate reading that preserves the first reading in order while
     * recovering additional words, if its confidence is comparable.
     * With differing readings require clearly higher confidence and similar text coverage.
     */
    fun prefer(first: OcrRead, other: OcrRead): OcrRead {
        val a = meaningful(first.text)
        val b = meaningful(other.text)
        if (b == 0) return first
        if (a == 0) return if (other.confidence > 0) other else first
        val wa = words(first.text)
        val wb = words(other.text)
        if (wa == wb || wa.sorted() == wb.sorted()) return first // preserve original page layout/order
        val addition = wb.size > wa.size && b > a && subsequence(wa, wb)
        if (addition && other.confidence >= first.confidence - 5) return other
        if (first.confidence < GOOD_CONFIDENCE && other.confidence >= first.confidence + 8 &&
            b.toLong() * 100 >= a.toLong() * 95 &&
            wb.size.toLong() * 100 >= wa.size.toLong() * 90
        ) return other
        return first
    }

    /**
     * Sample only local light background estimates. A smooth, broad difference in
     * those estimates signals uneven illumination, unlike a black toolbar or
     * isolated glyphs on an otherwise uniformly lit worksheet.
     */
    fun hasUnevenLighting(w: Int, h: Int, at: (Int, Int) -> Int): Boolean {
        if (w < 120 || h < 120) return false
        val tiles = 6
        val samples = 7
        val backing = IntArray(tiles * tiles)
        val local = IntArray(samples * samples)
        for (ty in 0 until tiles) for (tx in 0 until tiles) {
            for (sy in 0 until samples) for (sx in 0 until samples) {
                val x = ((tx * samples + sx) * 2 + 1).toLong() * w / (2 * tiles * samples)
                val y = ((ty * samples + sy) * 2 + 1).toLong() * h / (2 * tiles * samples)
                local[sy * samples + sx] = at(x.toInt(), y.toInt())
            }
            local.sort()
            backing[ty * tiles + tx] = local[local.size * 3 / 4]
        }
        val ordered = backing.sorted()
        if (ordered[ordered.size * 9 / 10] - ordered[ordered.size / 10] < 55) return false
        var gradients = 0
        fun smoothDifference(a: Int, b: Int) = kotlin.math.abs(a - b) in 12..75
        for (ty in 0 until tiles) for (tx in 0 until tiles) {
            val center = backing[ty * tiles + tx]
            if (tx + 1 < tiles && smoothDifference(center, backing[ty * tiles + tx + 1])) gradients++
            if (ty + 1 < tiles && smoothDifference(center, backing[(ty + 1) * tiles + tx])) gradients++
        }
        return gradients >= 10
    }

    /** Same percentile contrast transform used by the photo preparation path. */
    fun stretchGrayscale(px: ByteArray): ByteArray {
        val hist = IntArray(256)
        fun at(i: Int) = px[i].toInt() and 255
        for (i in px.indices) hist[at(i)]++
        val total = px.size
        var lo = 0
        var acc = 0
        while (lo < 255 && acc + hist[lo] < total * 0.01) { acc += hist[lo]; lo++ }
        var hi = 255
        acc = 0
        while (hi > 0 && acc + hist[hi] < total * 0.01) { acc += hist[hi]; hi-- }
        if (hi - lo < 20) return px
        var med = 0
        acc = 0
        while (med < 255 && acc + hist[med] < total / 2) { acc += hist[med]; med++ }
        val invert = med < lo + (hi - lo) * 0.45
        val out = ByteArray(total)
        val k = 255f / (hi - lo)
        for (i in 0 until total) {
            var v = ((at(i) - lo) * k).toInt().coerceIn(0, 255)
            if (invert) v = 255 - v
            out[i] = v.toByte()
        }
        return out
    }

    /** Confidence over a few words can look excellent while shadow hides whole lines. */
    fun shouldTryBinary(read: OcrRead, unevenLighting: Boolean): Boolean =
        unevenLighting || read.text.isBlank() || read.confidence < GOOD_CONFIDENCE

    /**
     * For measured uneven lighting, compare the ordinary reading against the
     * single binary retry. A partial reading can contain a broken fragment
     * rather than an exact subsequence; require much greater coverage AND at
     * least two distinct original words in order before selecting the longer
     * high-confidence reading. Never assemble text or alter spelling.
     */
    fun preferBinary(first: OcrRead, binary: OcrRead, unevenLighting: Boolean): OcrRead {
        val ordinary = prefer(first, binary)
        if (ordinary == binary || !unevenLighting) return ordinary
        if (binary.confidence < GOOD_CONFIDENCE || binary.confidence < first.confidence - 8) return first
        val a = meaningful(first.text)
        val b = meaningful(binary.text)
        val wa = words(first.text)
        val wb = words(binary.text)
        if (a == 0 || wb.size < 5 || b.toLong() * 10 < a.toLong() * 18 ||
            wb.size.toLong() * 2 < wa.size.toLong() * 3
        ) return first
        fun anchor(word: String) = word.lowercase().filter { it.isLetterOrDigit() }
            .takeIf { it.length >= 3 && it.any(Char::isLetter) }
        val from = wa.mapNotNull(::anchor)
        val to = wb.mapNotNull(::anchor)
        val matched = mutableSetOf<String>()
        var start = 0
        for (word in from) {
            if (word in matched) continue
            val index = (start until to.size).firstOrNull { to[it] == word } ?: continue
            matched.add(word)
            start = index + 1
        }
        return if (matched.size >= 2) binary else first
    }

    /** Android returns ARGB pixels: composite semi-transparent ink/background on white first. */
    fun grayOnWhite(argb: Int): Int {
        val a = argb ushr 24
        val r = argb shr 16 and 255
        val g = argb shr 8 and 255
        val b = argb and 255
        val gray = (r * 299 + g * 587 + b * 114) / 1000
        return (gray * a + 255 * (255 - a) + 127) / 255
    }
}
