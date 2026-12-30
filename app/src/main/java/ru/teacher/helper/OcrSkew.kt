package ru.teacher.helper

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Projection of observed dark pixels only; no text prediction. */
internal object OcrSkew {
    fun angle(w: Int, h: Int, px: ByteArray): Float {
        if (w <= 0 || h <= 0 || w.toLong() * h != px.size.toLong()) return 0f
        val step = max(1, w / 700)
        val sw = w / step
        val sh = h / step
        // The sampled grid is bounded by the existing prepared bitmap dimensions.
        val xs = IntArray(sw * sh)
        val ys = IntArray(sw * sh)
        var count = 0
        for (y in 0 until sh) for (x in 0 until sw) {
            if (px[y * step * w + x * step].toInt() == 0) {
                xs[count] = x
                ys[count++] = y
            }
        }
        if (count < 500) return 0f
        val hist = IntArray(sh + 2 * sw + 4)
        fun score(deg: Float): Double {
            val rad = deg * PI.toFloat() / 180f
            val c = cos(rad)
            val s = sin(rad)
            hist.fill(0)
            for (i in 0 until count) hist[(ys[i] * c - xs[i] * s).roundToInt() + sw]++
            return hist.sumOf { it.toDouble() * it }
        }
        val upright = score(0f)
        var legacyAngle = 0f
        var legacyScore = -1.0
        for (halfDegree in -12..12) {
            val a = halfDegree * 0.5f
            val s = if (a == 0f) upright else score(a)
            if (s > legacyScore) { legacyScore = s; legacyAngle = a }
        }
        var extendedAngle = legacyAngle
        var extendedScore = legacyScore
        for (halfDegree in -32..32) {
            if (halfDegree in -12..12) continue
            val a = halfDegree * 0.5f
            val s = score(a)
            if (s > extendedScore) { extendedScore = s; extendedAngle = a }
        }
        fun multipleBands(deg: Float): Boolean {
            score(deg) // fills the projection histogram for this direction
            val threshold = max(3, (hist.maxOrNull() ?: return false) / 4)
            var runs = 0
            var length = 0
            var lastEnd = -100
            for (i in hist.indices) {
                if (hist[i] >= threshold) {
                    length++
                } else if (length > 0) {
                    if (length >= 2 && i - length - lastEnd >= 6) runs++
                    if (length >= 2) lastEnd = i
                    length = 0
                }
            }
            return runs >= 2
        }
        // Never accept a clipped maximum at the edge of the search or a weak
        // improvement from blocks/shadows. Require a clear, interior peak over
        // both the upright baseline and the previous narrow range.
        if (abs(extendedAngle) > 6f &&
            extendedScore >= upright * 1.35 && extendedScore >= legacyScore * 1.20
        ) {
            return if (abs(extendedAngle) < 16f && multipleBands(extendedAngle)) extendedAngle else 0f
        }
        if (legacyScore < upright * 1.12) return 0f
        return legacyAngle
    }
}
