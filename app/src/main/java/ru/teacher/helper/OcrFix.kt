package ru.teacher.helper

/**
 * Исправление типичных ошибок распознавания.
 * Пропуски в заданиях («к..рта», «з_мля», «в…сна») не трогаем: правим только слова, где смешаны кириллица и похожие
 * латинские буквы или цифры, и только если после замены слово есть в словаре.
 */
object OcrFix {
    // латинская буква → похожая кириллическая
    private val LAT = mapOf(
        'a' to 'а', 'c' to 'с', 'e' to 'е', 'o' to 'о', 'p' to 'р', 'x' to 'х', 'y' to 'у', 'k' to 'к', 'm' to 'м', 'h' to 'н', 't' to 'т', 'b' to 'в',
        'A' to 'А', 'B' to 'В', 'C' to 'С', 'E' to 'Е', 'H' to 'Н', 'K' to 'К', 'M' to 'М', 'O' to 'О', 'P' to 'Р', 'T' to 'Т', 'X' to 'Х', 'Y' to 'У',
    )

    // цифра внутри слова → буква
    private val DIG = mapOf('0' to 'о', '3' to 'з', '6' to 'б', '4' to 'ч')

    private val TOKEN = Regex("[A-Za-zА-Яа-яЁё0-9]+")
    // Numbered worksheet sub-items such as 4а) or 3б. are not dictionary words.
    private val ITEM_LABEL = Regex("(?m)^[ \t]*([0-9]+[А-Яа-яЁё])[.)](?=[ \t]|$)")
    private fun isCyr(c: Char) = c in 'А'..'я' || c == 'Ё' || c == 'ё'
    private fun isLat(c: Char) = c in 'A'..'Z' || c in 'a'..'z'

    fun clean(text: String): String {
        var t = text.replace('\u00A0', ' ').replace("\r", "")
        t = t.replace("\u00AD", "") // мягкий перенос
        // Видимый дефис может быть частью задания или слова, а не переносом.
        // В отличие от мягкого переноса, не удаляем его автоматически.
        val labels = ITEM_LABEL.findAll(t).mapNotNull { it.groups[1]?.range }.toSet()
        t = TOKEN.replace(t) { m -> if (m.range in labels) m.value else fixToken(m.value) }
        // Только лишние пробелы в конце строк; многоточия задания сохраняются.
        return t.lines().joinToString("\n") { it.trimEnd() }.trim()
    }

    private fun fixToken(w: String): String {
        val cyr = w.count { isCyr(it) }
        if (cyr == 0) return w // чисто латинские слова и числа не трогаем
        val lat = w.count { isLat(it) }
        val dig = w.count { it.isDigit() }
        if (lat == 0 && dig == 0) return w
        // слово с кириллицей, где затесались латинские буквы
        var r = w
        if (lat > 0) {
            r = buildString { for (c in w) append(LAT[c] ?: c) }
            if (r.any { isLat(it) }) return w // остались латинские, которых нет в таблице: не уверены
        }
        if (dig > 0) {
            val d = buildString { for (c in r) append(DIG[c] ?: c) }
            // цифры меняем только если получилось известное слово
            if (d.none { it.isDigit() } && Dict.exactKnown(d)) return d
            return w
        }
        return if (Dict.exactKnown(r)) r else w
    }
}
