package ru.teacher.helper

/** Optional preview of two OCR-interleaved numbered text blocks. Never edits the original. */
internal object OcrColumnPreview {
    private val gutter = Regex(" {3,}")
    private val heading = Regex("^(\\d{1,3})[.)]\\s+\\S")

    fun twoNumberedBlocks(text: String): String? {
        // This is a conservative presentation-only aid, not a way to infer page semantics.
        val pairs = mutableListOf<Pair<String, String>>()
        for (row in text.lineSequence().filter { it.isNotBlank() }) {
            val parts = gutter.split(row.trim())
            if (parts.size != 2 || parts.any { it.isBlank() }) return null
            pairs += parts[0] to parts[1]
        }
        if (pairs.size < 3) return null
        val first = heading.find(pairs.first().first)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val second = heading.find(pairs.first().second)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (second != first + 1) return null
        return pairs.joinToString("\n") { it.first } + "\n\n" + pairs.joinToString("\n") { it.second }
    }
}
