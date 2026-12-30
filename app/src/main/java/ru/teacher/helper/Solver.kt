package ru.teacher.helper

/**
 * Решает задания с пропущенными буквами: определяет букву по словарю и правилам
 * (з/с, ы/и, ъ/ь, пре-/при- по смыслу) и выдаёт только готовый ответ.
 *
 * Два вида заданий:
 *  1) «Укажите варианты ответов, в которых во всех словах одного ряда пропущена одна и та же буква» — ряды «1) … 2) …»;
 *  2) «Вставьте пропущенные буквы» — слова с пропусками, в ответе те же слова с вставленными буквами.
 */
object Solver {
    data class WordStep(val original: String, val outcome: String, val explanation: String, val lookupWord: String? = null)
    class Result(val answer: String, val details: String, val brief: String = "", val wordSteps: List<WordStep> = emptyList())
    private fun explain(g: Gap): WordStep {
        val selected = g.word?.let { Analyzer.caseLike(g.token, it) }.orEmpty()
        val outcome = if (g.letters == null || selected.isBlank()) "Не определено" else "$selected · ${g.letters}"
        val reason = if (g.letters == null || selected.isBlank()) "Не найдено надёжного варианта в локальной базе. Проверьте форму и контекст."
            else (g.note ?: "Подбор по найденным формам локального словаря; отдельное орфографическое правило не установлено.") + if (g.sure) "" else " Нужна проверка по смыслу."
        return WordStep(g.token, outcome, reason, selected.takeIf{g.letters!=null&&it.isNotBlank()})
    }

    private class Gap(val token: String, val letters: String?, val word: String?, val sure: Boolean, val note: String? = null)

    private const val VOICELESS = "кпстфхцчшщ"

    // иноязычные приставки и «исключения», после которых пишется и, а не ы
    private val KEEP_I = listOf(
        "меж", "сверх", "контр", "транс", "пост", "суб", "дез", "супер", "пан", "анти", "архи",
        "ультра", "гипер", "интер", "экс", "нео", "псевдо", "противо", "де", "дис",
        "двух", "трёх", "четырёх", // числительные-приставки: двухимпульсный, трёхинструментный
    )

    // приставки на согласную, после которых и → ы (кроме KEEP_I)
    private val CONS_PREFIXES = listOf(
        "без", "раз", "из", "воз", "роз", "низ", "пред", "над", "под", "от", "об", "сверх", "меж",
        "контр", "транс", "пост", "суб", "дез", "супер", "пан", "двух", "трёх", "четырёх",
    )
    private val Z_S_STEMS = listOf("бе", "ра", "чере", "чре", "во", "ни")
    private const val NOT_CONS = "аеёиоуыэюяьъй"

    // ---------- пре-/при-: слова, где смысл решает, подсказка берётся из контекста (скобки, соседние слова) ----------
    private class Par(val stems: List<String>, val pre: List<String>, val pri: List<String>)

    private val PARS = listOf(
        Par(
            listOf("ступ"),
            pre = listOf("закон", "правил", "черт", "грани", "границ", "запрет", "норм", "предел", "традиц", "устав"),
            pri = listOf("к делу", "к работ", "к занят", "к выполн", "к обязан", "к решен", "к уч", "к дел", "болезн", "боли", "приступ"),
        ),
        Par(
            listOf("клон"),
            pre = listOf("знам", "колен", "колён", "перед"),
            pri = listOf("ухо", "ветв", "подушк"),
        ),
        Par(
            listOf("дать", "дава", "дан", "дал", "даёт", "дав"),
            pre = listOf("друг", "родин", "товарищ", "идеал", "земл", "забвен", "огн", "суд", "гласн", "анафем", "принцип", "доверi", "семейн", "народн", "старин", "легенд", "преданий"),
            pri = listOf("значени", "форм", "вид", "смысл", "оттенок", "уверенност", "важност", "красот", "блеск", "вес", "характер"),
        ),
        Par(
            listOf("быва", "быть", "был"),
            pre = listOf("настроени", "замешательств", "недоумени", "растерянност", "здравии", "покое", "безвестност", "в тени"),
            pri = listOf("поезд", "вокзал", "город", "порт", "станци", "воды", "вода", "делегаци", "самол", "москв", "на место"),
        ),
        Par(
            listOf("зира", "зре"),
            pre = listOf("враг", "трус", "предател", "опасност", "смерть", "слабост"),
            pri = listOf("бедн", "сирот", "стар", "немощ", "нищи", "убог"),
        ),
        Par(
            listOf("емник", "ёмник"),
            pre = listOf("на посту", "наслед", "руковод", "власти", "престол", "директор"),
            pri = listOf("радио", "телевиз", "сигнал", "устройств", "антенн"),
        ),
    )

    /** Выбор е/и по подсказкам из контекста; null — подсказок нет или они равны. */
    private fun paronym(groups: Map<String, List<String>>, gapIdx: Int, ctx: String): String? {
        val e = groups["е"]?.firstOrNull() ?: return null
        if (groups["и"] == null) return null
        if (gapIdx + 1 > e.length) return null
        val stem = e.substring(gapIdx + 1)
        val par = PARS.firstOrNull { p -> p.stems.any { stem.startsWith(it) } } ?: return null
        val c = ctx.lowercase()
        val a = par.pre.count { c.contains(it) }
        val b = par.pri.count { c.contains(it) }
        return when {
            a > b -> "е"
            b > a -> "и"
            else -> null
        }
    }

    // ---------- состояние запуска ----------
    private var online = false
    private var done = 0
    private var total = 0
    private var progress: ((Int, Int) -> Unit)? = null
    private var part: ((String) -> Unit)? = null
    private val cache = HashMap<String, Gap>()

    private fun solveGap(token: String, ctx: String): Gap {
        val key = "$token|$ctx"
        cache[key]?.let { return it }
        val g = compute(token, ctx)
        cache[key] = g
        done++
        progress?.invoke(done, total)
        return g
    }

    // устойчивые выражения, где слово нельзя определить по словарю: (контекст, шаблон, слово)
    private val IDIOMS = listOf(Triple("видно ни", "ги", "зги"))

    private fun compute(token: String, ctx: String): Gap {
        for ((c, tail, w) in IDIOMS) {
            if (ctx.lowercase().contains(c) && token.lowercase().endsWith(tail) && token.length <= tail.length + 3) {
                return Gap(token, w.substring(0, w.length - tail.length), w, true, "устойчивое выражение")
            }
        }
        val (pat, cands) = Analyzer.searchGap(token, 400)
        if (cands.isEmpty()) {
            val r = byRules(token)
            if (r.letters != null) return r
            viaStem(token)?.let { return it }
            return viaWeb(token) ?: r
        }
        val qs = pat.indices.filter { pat[it] == '?' }
        val groups = LinkedHashMap<String, MutableList<String>>()
        for (w in cands) groups.getOrPut(qs.map { w[it] }.joinToString("")) { ArrayList() }.add(w)
        val pre = pat.substring(0, qs.first())
        val post = pat.substring(qs.last() + 1)
        val (letters, sure, reason) = decide(groups, pre, post)
        fun gap(l: String, s: Boolean, note: String? = null): Gap {
            val list = groups[l]!!
            return Gap(token, l, list.firstOrNull { Dict.isCommon(it) } ?: list.first(), s, note)
        }
        if (sure) return gap(letters, true, reason)
        // 1) по смыслу (приступить к делу / преступить закон)
        paronym(groups, qs.first(), ctx)?.let { return gap(it, true, "Возможная смысловая пара ПРЕ/ПРИ; выбран вариант по совпадениям контекстных подсказок. Сравните значение слова с контекстом.") }
        // 2) по интернету: какой из вариантов есть в словаре
        if (online) {
            val pool = groups.filter { e -> e.value.any { Dict.isCommon(it) } }.ifEmpty { groups }
            val ok = pool.keys.filter { l ->
                val list = groups[l]!!
                Web.exists(list.firstOrNull { Dict.isCommon(it) } ?: list.first()) == true
            }
            if (ok.size == 1) return gap(ok[0], true, "проверено по интернету")
        }
        return gap(letters, false, reason)
    }

    private fun decide(groups: Map<String, List<String>>, pre: String, post: String): Triple<String, Boolean, String> {
        if (groups.size == 1) return Triple(groups.keys.first(), true, "Среди найденных локальных словарных форм буквы в пропуске совпадают; отдельное правило не установлено.")
        val common = groups.filter { e -> e.value.any { Dict.isCommon(it) } }
        val pool = if (common.isNotEmpty()) common else groups
        if (pool.size == 1) return Triple(pool.keys.first(), true, "Выбран вариант из словаря ударений; другие словарные формы существуют, проверьте контекст.")
        val keys = pool.keys
        if ("з" in keys && "с" in keys && post.isNotEmpty() && post[0] != '?') {
            val l=if (post[0] in VOICELESS) "с" else "з"
            return Triple(l,true,"Если пропуск на конце приставки З/С, перед глухой согласной пишется С, перед звонкой или гласной — З. Следующая буква: ${post[0]}; проверьте границу приставки.")
        }
        if ("ы" in keys && "и" in keys) {
            val p = pre.lowercase()
            val keep=KEEP_I.any { p.endsWith(it) }
            return Triple(if(keep)"и" else "ы",true,"Если корень начинается с И, после русской приставки на согласную обычно пишется Ы; после меж-, сверх- и ряда иноязычных приставок — И. Проверьте морфемы и исключения.")
        }
        val best = pool.maxByOrNull { e -> e.value.maxOf { Dict.freq(it) } * 1000L + e.value.count { Dict.isCommon(it) } }!!
        return Triple(best.key,false,"Выбран частотный словарный вариант; среди найденных вариантов букв есть ${keys.joinToString(" / ")}. По одному шаблону решение неоднозначно.")
    }

    /** Запасной путь, когда слова нет в словаре: определяем букву по правилу приставки. */
    private fun byRules(token: String): Gap {
        val unknown = Gap(token, null, null, false)
        val m = Regex("^([А-Яа-яЁё]*)[._…]+([А-Яа-яЁё-]+)$").find(token) ?: return unknown
        val pre = m.groupValues[1].lowercase()
        val post = m.groupValues[2].lowercase()
        if (pre.isEmpty() || post.isEmpty()) return unknown
        // з/с в приставках бе(з/с)-, ра(з/с)-, во(з/с)-, и(з/с)-, ни(з/с)-, чере(з/с)-, чре(з/с)-
        if (Z_S_STEMS.any { pre.endsWith(it) } || pre == "и") {
            val l = if (post[0] in VOICELESS) "с" else "з"
            return Gap(token, l, pre + l + post, true, "Предполагаемая приставка З/С: перед глухой согласной пишется С, иначе З; следующая буква ${post[0]}. Форма не подтверждена словарём, проверьте морфемы.")
        }
        // ы/и после приставки на согласную перед корнем на и-: «подытог», но «межинститутский»
        if (post[0] !in NOT_CONS && CONS_PREFIXES.any { pre.endsWith(it) }) {
            val l = if (KEEP_I.any { pre.endsWith(it) }) "и" else "ы"
            return Gap(token, l, pre + l + post, true, "Предполагаемая приставка перед корнем на И: после русской приставки на согласную обычно Ы, после меж-, сверх- и ряда иноязычных приставок — И. Форма не подтверждена словарём, сверяйте контекст и исключения.")
        }
        return unknown
    }

    private const val GAP_LETTERS = "аеиоуыэюяъьзс"

    /**
     * Нужной формы слова нет в словаре, например «чере..полосицей»: подставляем каждую букву и проверяем, есть ли слово
     * целиком или хотя бы его основа (без 1–3 последних букв). Если подходят два варианта, а это з/с, решает правило
     * (перед глухой — с), иначе оба варианта показываются в списке спорных слов.
     */
    private fun viaStem(token: String): Gap? {
        val m = Regex("^([А-Яа-яЁё]*)[._…]+([А-Яа-яЁё-]*)$").find(token) ?: return null
        val pre = m.groupValues[1].lowercase()
        val post = m.groupValues[2].lowercase()
        if (pre.length + post.length < 3) return null
        val hits = ArrayList<Char>()
        for (l in GAP_LETTERS) {
            val w = pre + l + post
            var ok = Dict.known(w)
            if (!ok) {
                for (cut in 1..3) {
                    val stemLen = w.length - cut
                    // в основе после пропуска должно остаться минимум две буквы, иначе совпадений слишком много
                    if (stemLen < pre.length + 3) break
                    if (Dict.hasPrefix(w.substring(0, stemLen))) { ok = true; break }
                }
            }
            if (ok) hits.add(l)
        }
        if (hits.isEmpty()) return null
        if (hits.size == 1) {
            val l = hits[0].toString()
            return Gap(token, l, pre + l + post, true, "Подобрано по совпадениям полной формы или начала словарных слов; нужная форма не обязательно подтверждена. Проверьте контекст.")
        }
        if (hits.size == 2 && 'з' in hits && 'с' in hits && post.isNotEmpty()) {
            val l = if (post[0] in VOICELESS) "с" else "з"
            return Gap(token, l, pre + l + post, true, "Найдены совпадения для двух вариантов по форме или основе; если это приставка З/С, перед глухой согласной пишется С, иначе З. Проверьте морфемы.")
        }
        val top = hits.maxByOrNull { Dict.freq(pre + it + post) } ?: hits[0]
        val l = top.toString()
        return Gap(token, l, pre + l + post, false, "возможны: " + hits.joinToString(" / "))
    }

    /** Слова нет в локальном словаре и правило не сработало: перебираем буквы и спрашиваем интернет, какое слово существует. */
    private fun viaWeb(token: String): Gap? {
        if (!online) return null
        val m = Regex("^([А-Яа-яЁё]*)[._…]+([А-Яа-яЁё-]*)$").find(token) ?: return null
        val pre = m.groupValues[1].lowercase()
        val post = m.groupValues[2].lowercase()
        val hits = ArrayList<String>()
        for (l in "аеиоуыъьзс") {
            if (Web.exists(pre + l + post) == true) hits.add(l.toString())
        }
        if (hits.size != 1) return null
        return Gap(token, hits[0], pre + hits[0] + post, true, "проверено по интернету")
    }

    private val HEAD = Regex("(?m)^\\s*(\\d{1,3})\\.\\s+(?=Укажите)")
    private val ROW = Regex("(?m)^\\s*(\\d+)\\)\\s*(.+)$")
    private val NUM_LINE = Regex("^\\s*\\d+\\.?\\s*$")

    /** part вызывается по мере решения: в нём ответ, найденный на данный момент. */
    @Synchronized
    fun run(text: String, online: Boolean = false, progress: ((Int, Int) -> Unit)? = null, part: ((String) -> Unit)? = null): Result? {
        cache.clear()
        this.online = online
        this.progress = progress
        this.part = part
        done = 0
        total = Analyzer.gapTokens(text).size
        if (total == 0) return null
        return try {
            rows(text) ?: fill(text)
        } finally {
            this.progress = null
            this.part = null
        }
    }

    // ---------- ряды «1) …, …, …» ----------

    /** Границы слов в ряду: запятые на верхнем уровне (не внутри скобок) разделяют слова, скобки с пояснением остаются при слове. */
    private fun items(row: String): List<IntRange> {
        val res = ArrayList<IntRange>()
        var depth = 0
        var start = 0
        for (i in row.indices) {
            when (row[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ',' -> if (depth == 0) { res.add(start until i); start = i + 1 }
            }
        }
        res.add(start until row.length)
        return res
    }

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
        val brief = ArrayList<String>()
        val wordSteps=ArrayList<WordStep>()
        var any = false
        for ((num, sec) in sections) {
            val rows = ROW.findAll(sec).toList()
            if (rows.size < 2) continue
            val differ = Regex("(?i)разн(ые|ая)\\s+букв").containsMatchIn(sec)
            val good = ArrayList<String>()
            for (r in rows) {
                val rowText = r.groupValues[2]
                val toks = Analyzer.gapTokens(rowText)
                if (toks.size < 2) continue
                any = true
                val parts = items(rowText)
                val gaps = toks.map { (s, _, t) ->
                    val ctx = parts.firstOrNull { s in it }?.let { rowText.substring(it.first, it.last + 1) } ?: rowText
                    solveGap(t, ctx)
                }
                wordSteps.addAll(gaps.map(::explain))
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
                brief.add(
                    (num?.let { "$it. " } ?: "") + r.groupValues[1] + ") " +
                        gaps.joinToString("  ") { g -> if (g.letters == null) "-" else g.letters + (if (g.sure) "" else "?") },
                )
                det.append(num?.let { "$it. " } ?: "").append(r.groupValues[1]).append(") ")
                    .append(
                        gaps.joinToString(", ") { g ->
                            if (g.letters == null) "${g.token} → ?" else "${g.word} (${g.letters})${g.note?.let { " — $it" } ?: ""}"
                        },
                    )
                    .append('\n')
                part?.let { cb ->
                    val cur = (if (num == null) "Ответ: " else "$num. ") + good.joinToString(", ")
                    cb((ans + cur).joinToString("\n"))
                }
            }
            ans.add(if (num == null) "Ответ: " + (good.joinToString(", ").ifEmpty { "—" }) else "$num. " + (good.joinToString(", ").ifEmpty { "—" }))
        }
        if (!any) return null
        val out = StringBuilder(ans.joinToString("\n"))
        if (doubt.isNotEmpty()) {
            out.append("\n\nСпорные слова (проверьте на gramota.ru): ").append(doubt.joinToString("; "))
        }
        return Result(out.toString(), det.toString().trim(), briefText(brief),wordSteps)
    }

    /** «-» — не распознано, «?» — буква подобрана, но уверенности нет. */
    private fun briefText(lines: List<String>): String {
        val miss = Regex("(^|\\s)-(\\s|$)")
        val sb = StringBuilder(lines.joinToString("\n") { l -> if (miss.containsMatchIn(l)) "$l (не распознано)" else l })
        if (lines.any { it.contains("?") }) sb.append("\n\n? — не уверен, проверьте")
        return sb.toString()
    }

    // ---------- «Вставьте пропущенные буквы» ----------

    private fun fill(text: String): Result? {
        val lines = ArrayList<String>()
        val det = ArrayList<String>()
        val unresolved = LinkedHashSet<String>()
        val brief = ArrayList<String>()
        val wordSteps=ArrayList<WordStep>()
        var resolved = 0
        var n = 0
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
                val g = solveGap(t, line)
                val step=explain(g); wordSteps.add(step); det.add("${step.original} → ${step.outcome} — ${step.explanation}")
                n++
                brief.add(
                    when {
                        g.word == null || g.letters == null -> "$n -"
                        g.sure -> "$n ${g.letters}"
                        else -> "$n ${g.letters}?"
                    },
                )
                if (g.word != null) {
                    sb.append(Analyzer.caseLike(t, g.word))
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
            part?.invoke(lines.joinToString("\n"))
        }
        if (resolved == 0) return null
        val out = StringBuilder(lines.joinToString("\n"))
        if (unresolved.isNotEmpty()) {
            out.append("\n\nНе удалось определить уверенно (проверьте на gramota.ru): ").append(unresolved.joinToString(", "))
        }
        return Result(out.toString(), det.joinToString("\n"), briefText(brief),wordSteps)
    }
}
