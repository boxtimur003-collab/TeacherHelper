package ru.teacher.helper

/** Локальные правила: 18 (вводные слова) и часть 8 (предлоги). Это подсказка, а не гарантия. */
object Syntax {
    private val SURE = listOf("во-первых", "во-вторых", "по-моему", "по-видимому", "к счастью", "к сожалению",
        "по мнению \\S+", "по словам \\S+", "безусловно", "конечно", "кажется", "пожалуй", "разумеется", "вероятно",
        "возможно", "следовательно", "например", "кстати", "впрочем", "несомненно", "итак", "стало быть", "может быть")
    private val DOUBT = listOf("однако", "наконец", "значит", "действительно", "в самом деле", "наоборот", "видно", "верно", "правда")

    /** Пометки (1), (2)… рядом с вводным словом — на их месте нужны запятые. */
    fun intro(text: String): Solver.Result? {
        if (!Regex("\\(\\d+\\)").containsMatchIn(text)) return null
        fun find(list: List<String>): Pair<List<Int>, List<String>> {
            val nums = sortedSetOf<Int>()
            val words = ArrayList<String>()
            for (w in list) {
                val r = Regex("(?iu)(?:\\((\\d+)\\)\\s*)?(?<![а-яё-])($w)(?![а-яё-])(?:\\s*\\((\\d+)\\))?")
                for (m in r.findAll(text)) {
                    val found = listOfNotNull(m.groups[1], m.groups[3]).map { it.value.toInt() }
                    if (found.isNotEmpty()) { nums.addAll(found); words.add(m.groupValues[2]) }
                }
            }
            return nums.toList() to words
        }
        val (sure, sw) = find(SURE)
        val (doubt, dw) = find(DOUBT)
        if (sure.isEmpty() && doubt.isEmpty()) return null
        var ans = "Ответ (по списку вводных слов): ${sure.joinToString("").ifEmpty { "—" }}"
        if (doubt.isNotEmpty()) ans += "\nПроверьте по смыслу: ${doubt.joinToString()} (${dw.joinToString()})"
        return Solver.Result(ans, "Вводные: ${sw.joinToString()}", ans)
    }

    // после этих предлогов нужен дательный падеж; окончания -а/-я/-ого выдают родительный
    private val DATIVE = Regex("(?iu)(?<![а-яё])(благодаря|согласно|вопреки|наперекор)\\s+(?!(?:его|ее|её|их)\\s)([а-яё]+(?:ого|его|а|я))(?![а-яё])")
    private val PO = Regex("(?iu)(?<![а-яё])по\\s+(приезду|прибытию|окончанию|завершению|возвращению|истечению)(?![а-яё])")

    fun grammar(text: String): Solver.Result? {
        val bad = (DATIVE.findAll(text) + PO.findAll(text)).map { it.value }.toList()
        if (bad.isEmpty()) return null
        val ans = "Задание 8, проверьте: неправильная форма существительного с предлогом\n" + bad.joinToString("\n") { "• $it" }
        return Solver.Result(ans, "Остальные типы ошибок приложение не проверяет", ans)
    }

    private val SUB = setOf("что", "чтобы", "если", "когда", "хотя", "потому", "поскольку", "будто", "пока", "так как")

    /** 17, 19, 20: черновые правила по деепричастиям, «который» и союзам. */
    fun commas(n: Int, text: String): Solver.Result? {
        val tok = Regex("\\(\\d+\\)|[А-Яа-яЁё-]+|[.!?]").findAll(text.substring(text.lastIndexOfAny(charArrayOf('.', ':', '!', '?', '\n'), text.indexOf("(1)").coerceAtLeast(0)) + 1)).map { it.value.lowercase() }.toList()
        fun num(i: Int) = tok.getOrNull(i)?.takeIf { it.startsWith("(") }?.trim('(', ')')?.toIntOrNull()
        fun word(s: String) = s[0].isLetter()
        val res = sortedSetOf<Int>()
        // ближайшая пометка слева, между ней и словом не больше gap слов
        fun open(i: Int, gap: Int) {
            var j = i - 1
            var k = 0
            while (j >= 0 && k <= gap && tok[j] !in listOf(".", "!", "?")) {
                num(j)?.let { res.add(it); return }
                k++; j--
            }
        }
        // конец придаточного или оборота: пометка, после которой в двух словах есть глагол
        fun close(i: Int, needVerb: Boolean) {
            var seen = !needVerb
            var j = i + 1
            while (j < tok.size && tok[j] !in listOf(".", "!", "?")) {
                val x = num(j)
                if (x != null && seen && tok.drop(j + 1).filter(::word).take(2).any { 'V' in Dict.pos(it) }) { res.add(x); return }
                if (word(tok[j]) && 'V' in Dict.pos(tok[j])) seen = true
                j++
            }
        }
        tok.forEachIndexed { i, w ->
            if (!word(w)) return@forEachIndexed
            if (n == 17 && Dict.pos(w) == "G") { open(i, 1); close(i, false) }
            if (n == 19 && w.startsWith("котор")) { open(i, 2); close(i, true) }
            if (n == 20 && w == "то" && tok.take(i).any { it == "если" || it == "когда" }) open(i, 0)
            if (n == 20 && w in SUB) {
                val nested = num(i - 1) != null && tok.getOrNull(i - 2) in SUB + "и" &&
                    tok.drop(i).takeWhile { it != "." }.any { it == "то" }
                if (!nested) open(i, 0)
            }
        }
        if (res.isEmpty()) return null
        val ans = "Черновой ответ, проверьте: ${res.joinToString("")}"
        return Solver.Result(ans, "Задание $n: правила учитывают только часть случаев", ans)
    }
}
