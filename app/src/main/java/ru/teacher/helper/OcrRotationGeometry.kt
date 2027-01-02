package ru.teacher.helper

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class OcrRotationCanvas(val width: Int, val height: Int, val transform: FloatArray)

internal object OcrRotationGeometry {
    fun canvas(w: Int, h: Int, deg: Float): OcrRotationCanvas {
        require(w > 0 && h > 0 && deg.isFinite())
        val rad = deg.toDouble() * PI / 180.0
        val c = cos(rad)
        val s = sin(rad)
        val bw = abs(c) * w + abs(s) * h
        val bh = abs(s) * w + abs(c) * h
        // Reserve room for rounding and a white one-pixel border. Keep the
        // same 8-million-pixel budget as prepare(), including the new canvas.
        val scale = minOf(1.0, 3597.0 / bw, 3597.0 / bh, sqrt(7_950_000.0 / (bw * bh)))
        val width = ceil(bw * scale).toInt() + 2
        val height = ceil(bh * scale).toInt() + 2
        require(width in 1..3600 && height in 1..3600 &&
            width.toLong() * height <= 8_000_000L)
        val cosScaled = c * scale
        val sinScaled = s * scale
        return OcrRotationCanvas(width, height, floatArrayOf(
            cosScaled.toFloat(), (-sinScaled).toFloat(),
            (width / 2.0 - cosScaled * w / 2.0 + sinScaled * h / 2.0).toFloat(),
            sinScaled.toFloat(), cosScaled.toFloat(),
            (height / 2.0 - sinScaled * w / 2.0 - cosScaled * h / 2.0).toFloat(),
            0f, 0f, 1f
        ))
    }
}
