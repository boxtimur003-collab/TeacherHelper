package ru.teacher.helper

/** EXIF 2..8 map stored pixels to upright pixels; normal/undefined leaves the raster alone.
 * Bitmap.createBitmap translates the transformed bounds to the origin and swaps dimensions
 * when necessary. These signed orthogonal transforms use exact integer coefficients.
 */
internal object OcrPhotoOrientation {
    fun matrixValues(orientation: Int): FloatArray? = when (orientation) {
        2 -> matrix(-1, 0, 0, 1)  // horizontal reflection
        3 -> matrix(-1, 0, 0, -1) // 180°
        4 -> matrix(1, 0, 0, -1)  // vertical reflection
        5 -> matrix(0, 1, 1, 0)   // transpose
        6 -> matrix(0, -1, 1, 0)  // 90° clockwise
        7 -> matrix(0, -1, -1, 0) // transverse reflection
        8 -> matrix(0, 1, -1, 0)  // 270° clockwise
        else -> null
    }

    private fun matrix(a: Int, b: Int, c: Int, d: Int) =
        floatArrayOf(a.toFloat(), b.toFloat(), 0f, c.toFloat(), d.toFloat(), 0f, 0f, 0f, 1f)
}
