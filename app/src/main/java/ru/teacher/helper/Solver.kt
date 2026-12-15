package ru.teacher.helper

/**
 * Решает задания с пропущенными буквами офлайн: определяет букву по словарю и правилам
 * (з/с, ы/и после приставок и т.п.) и выдаёт только готовый ответ.
 *
 * Два вида заданий:
 *  1) «Укажите варианты ответов, в которых во всех словах одного ряда пропущена одна и та же буква» — ряды «1) … 2) …»;
 *  2) «Вставьте пропущенные буквы» — слова с пропусками, в ответе те же слова с вставленными буквами.
 */
object Solver {
    class Result(val answer: String, val details: String)

    private class Gap(val token: String, val letters: String?, val word: String?, val sure: Boolean)

    private const val VOICELESS = "кпстфхцчшщ"

    // иноязычные приставки и «исключения», после которых пишется и, а не ы
    private val KEEP_I = listOf(
        "меж", "сверх", "контр", "транс", "пост", "суб", "дез", "супер", "пан", "анти", "архи",
        "ультра", "гипер", "интер", "экс", "нео", "псевдо", "противо", "де", "дис",
    )

    private val cache = HashMap<String, Gap>()

    private fun solveGap(token: String): Gap = cache.getOrPut(token) {
        val (pat, cands) = Analyzer.searchGap(token, 400)
        if (cands.isEmpty()) return@getOrPut byRules(token)
        val qs = pat.indices.filter { pat[it] == '?' }
        val groups = LinkedHashMap<String, MutableList<String>>()
        for (w in cands) groups.getOrPut(qs.map { w[it] }.joinToString("")) { ArrayList() }.add(w)
        val pre = pat.substring(0, qs.first())
        val post = pat.substring(qs.last() + 1)
        val (letters, sure) = decide(groups, pre, post)
        val list = groups[letters]!!
        Gap(token, letters, list.firstOrNull { Dict.isCommon(it) } ?: list.first(), sure)
    }

    // приставки на согласную, после которых и → ы (кроме KEEP_I)
    private val CONS_PREFIXES = listOf(
        "без", "раз", "из", "воз", "роз", "низ", "пред", "над", "под", "от", "об", "сверх", "меж",
        "контр", "транс", "пост", "суб", "дез", "супер", "пан", "двух", "трёх", "четырёх",
    )
    private val Z_S_STEMS = listOf("бе", "ра", "чере", "чре", "во", "ни")
    private const val NOT_CONS = "аеёиоуыэюяьъй"

    /** Запасной путь, когда слова нет в словаре: определяем букву по правилу приставки. */
    private fun byRules(token: String): Gap {
        val unknown = Gap(token, null, null, false)
        val m = Regex("^([А-Яа-яЁё]*)[._…]+([А-Яа-яЁё]+)$").find(token) ?: return unknown
        val pre = m.groupValues[1].lowercase()
        val post = m.groupValues[2].lowercase()
        if (pre.isEmpty() || post.isEmpty()) return unknown
        // з/с в приставках бе(з/с)-, ра(з/с)-, во(з/с)-, и(з/с)-, ни(з/с)-, чере(з/с)-, чре(з/с)-
        if (Z_S_STEMS.any { pre.endsWith(it) } || pre == "и") {
            val l = if (post[0] in VOICELESS) "с" else "з"
            return Gap(token, l, pre + l + post, true)
        }
        // ы/и после приставки на согласную перед корнем на и-: «подытог», но «межинститутский»
        if (post[0] !in NOT_CONS && CONS_PREFIXES.any { pre.endsWith(it) }) {
            val l = if (KEEP_I.any { pre.endsWith(it) }) "и" else "ы"
            return Gap(token, l, pre + l + post, true)
        }
        return unknown
    }

    private fun decide(groups: Map<String, List<String>>, pre: String, post: String): Pair<String, Boolean> {
        if (groups.size == 1) return groups.keys.first() to true
        val common = groups.filter { e -> e.value.any { Dict.isCommon(it) } }
        val pool = if (common.isNotEmpty()) common else groups
        if (pool.size == 1) return pool.keys.first() to true
        val keys = pool.keys
        // з/с: звонкая согласная после приставки — з, глухая — с
        if ("з" in keys && "с" in keys && post.isNotEmpty() && post[0] != '?') {
            return (if (post[0] in VOICELESS) "с" else "з") to true
        }
        // ы/и: после приставок на согласную пишется ы, кроме меж-, сверх- и иноязычных приставок
        if ("ы" in keys && "и" in keys) {
            val p = pre.lowercase()
            return (if (KEEP_I.any { p.endsWith(it) }) "и" else "ы") to true
        }
        // иначе — буква, после которой больше обычных слов; уверенности нет (например, пре-/при-)
        val best = pool.maxByOrNull { e -> e.value.count { Dict.isCommon(it) } }!!
        return best.key to false
    }

    private val HEAD = Regex("(?m)^\\s*(\\d{1,3})\\.\\s+(?=Укажите)")
    private val ROW = Regex("(?m)^\\s*(\\d+)\\)\\s*(.+)$")
    private val NUM_LINE = Regex("^\\s*\\d+\\.?\\s*$")

    fun run(text: String): Result? {
        cache.clear()
        if (Analyzer.gapTokens(text).isEmpty()) return null
        rows(text)?.let { return it }
        return fill(text)
    }

    // ---------- ряды «1) …, …, …» ----------

    private fun rows(text: String): Result? {
        val heads = HEAD.findAll(text).toList()
        val sections: List<Pair<String?, String>> = if (heads.isEmpty()) {
            listOf(null to text)
        } else {
            heads.mapIndexed { i, h ->
                val end = if (i + 1 < heads.size) heads[i + 1].range.first else text.length
                h.groupValues[1] to text.substring(h.range.last + 1, end)
            }
        }
        val ans = ArrayList<String>()
        val det = StringBuilder()
        val doubt = ArrayList<String>()
        var any = false
        for ((num, sec) in sections) {
            val rows = ROW.findAll(sec).toList()
            if (rows.size < 2) continue
            val differ = Regex("(?i)разн(ые|ая)\\s+букв").containsMatchIn(sec)
            val good = ArrayList<String>()
            for (r in rows) {
                val toks = Analyzer.gapTokens(r.groupValues[2])
                if (toks.size < 2) continue
                any = true
                val gaps = toks.map { solveGap(it.third) }
                val known = gaps.filter { it.letters != null }
                val set = known.map { it.letters!! }.toSet()
                val unknown = gaps.size - known.size
                val unsure = gaps.filter { it.letters == null || !it.sure }.map { it.token }
                val same = set.size <= 1
                val ok = if (differ) !same else same && unknown == 0
                if (ok) good.add(r.groupValues[1])
                if (unsure.isNotEmpty() && (set.size <= 1 || unknown > 0)) {
                    doubt.add("${num?.let { "$it: " } ?: ""}${r.groupValues[1]}) ${unsure.joinToString(", ")}")
                }
                det.append(num?.let { "$it." + " " } ?: "").append(r.groupValues[1]).append(") ")
                    .append(gaps.joinToString(", ") { g -> if (g.letters == null) "${g.token} → ?" else "${g.word} (${g.letters})" })
                    .append('\n')
            }
            ans.add(if (num == null) "Ответ: " + (good.joinToString(", ").ifEmpty { "—" }) else "$num. " + (good.joinToString(", ").ifEmpty { "—" }))
        }
        if (!any) return null
        val out = StringBuilder(ans.joinToString("\n"))
        if (doubt.isNotEmpty()) out.append("\n\nСпорные слова (проверьте или включите ИИ-агента): ").append(doubt.joinToString("; "))
        return Result(out.toString(), det.toString().trim())
    }

    // ---------- «Вставьте пропущенные буквы» ----------

    private fun fill(text: String): Result? {
        val lines = ArrayList<String>()
        val det = LinkedHashMap<String, String>()
        val unresolved = LinkedHashSet<String>()
        var resolved = 0
        for (line in text.lines()) {
            val toks = Analyzer.gapTokens(line)
            if (toks.isEmpty()) {
                if (NUM_LINE.matches(line)) lines.add(line.trim())
                continue
            }
            val sb = StringBuilder()
            var last = 0
            for ((s, e, t) in toks) {
                sb.append(line, last, s)
                val g = solveGap(t)
                if (g.word != null) {
                    sb.append(Analyzer.caseLike(t, g.word))
                    det[t] = "${g.word} (${g.letters})${if (g.sure) "" else " — не уверен"}"
                    resolved++
                    if (!g.sure) unresolved.add(t)
                } else {
                    sb.append(t)
                    unresolved.add(t)
                }
                last = e
            }
            sb.append(line, last, line.length)
            lines.add(sb.toString().trim())
        }
        if (resolved == 0) return null
        val out = StringBuilder(lines.joinToString("\n"))
        if (unresolved.isNotEmpty()) out.append("\n\nНе удалось определить уверенно: ").append(unresolved.joinToString(", ")).append(" — включите ИИ-агента.")
        return Result(out.toString(), det.entries.joinToString("\n") { "${it.key} → ${it.value}" })
    }
}
