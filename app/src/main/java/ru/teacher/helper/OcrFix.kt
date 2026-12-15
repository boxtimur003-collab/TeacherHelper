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
    private fun isCyr(c: Char) = c in 'А'..'я' || c == 'Ё' || c == 'ё'
    private fun isLat(c: Char) = c in 'A'..'Z' || c in 'a'..'z'

    fun clean(text: String): String {
        var t = text.replace('\u00A0', ' ').replace("\r", "")
        t = t.replace("\u00AD", "") // мягкий перенос
        // перенос слова в конце строки: «пред-\nложение» → «предложение»
        t = Regex("([а-яё])-\\n([а-яё])").replace(t) { it.groupValues[1] + it.groupValues[2] }
        t = TOKEN.replace(t) { m -> fixToken(m.value) }
        // одиночные пробелы вокруг многоточия и лишние пробелы в конце строк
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
            if (d.none { it.isDigit() } && Dict.ready && (Dict.known(d) || Dict.known(d.lowercase()))) return d
            return if (lat > 0) r else w
        }
        return r
    }
}
