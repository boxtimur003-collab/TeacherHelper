package ru.teacher.helper

/** ЕГЭ: задание 4 (ударения) и тренажёр с несколькими вариантами. Полностью офлайн. */
object Ege {
    private const val V = "аеёиоуыэюя"

    // заглавная буква = ударный гласный. Сверяйте с орфоэпическим словником ФИПИ текущего года.
    private val NORM = ("аэропОрты бАнты бОроду бухгАлтеров вероисповЕдание водопровОд газопровОд граждАнство " +
        "дефИс дешевИзна диспансЕр договорЁнность докумЕнт досУг еретИк жалюзИ знАчимость Иксы каталОг квартАл " +
        "киломЕтр кОнусы корЫсть крАны лЕкторов локтЯ мусоропровОд намЕрение нарОст нЕдруг недУг некролОг " +
        "нЕнависть нефтепровОд новостЕй нОгтя Отрочество партЕр портфЕль пОручни придАное призЫв свЁкла " +
        "сИроты созЫв сосредотОчение срЕдства стАтуя столЯр тамОжня тОрты тУфля цемЕнт цепОчка шАрфы шофЁр экспЕрт " +
        "вернА знАчимый красИвее красИвейший кУхонный ловкА мозаИчный оптОвый прозорлИвый слИвовый " +
        "бралА бралАсь взялА взялАсь влилАсь ворвалАсь воспринялА воссоздалА вручИт гналА гналАсь добралА добралАсь " +
        "дождалАсь дозвонИтся дозИровать ждалА жилОсь закУпорить зАнял занялА зАперли запломбировАть защемИт " +
        "звалА звонИт кАшлянуть клАла клЕить крАлась кровоточИть лгалА лилА лилАсь навралА наделИт надорвалАсь " +
        "назвалАсь накренИтся налилА нарвалА начАть нАчал началА нАчали обзвонИт облегчИт облилАсь обнялАсь " +
        "обогналА ободралА ободрИть ободрИться ободрИтся обострИть одолжИт озлОбить оклЕить окружИт опОшлить " +
        "освЕдомиться освЕдомится отбылА отдалА откУпорить отозвалА отозвалАсь перезвонИт перелилА плодоносИть " +
        "пОняли понялА послАла прибЫть прИбыл прибылА прИбыли принудИть принялА рвалА сверлИт снялА создалА " +
        "сорвалА убралА углубИть укрепИт чЕрпать щемИт щЁлкать " +
        "довезЁнный зАгнутый зАнятый занятА зАпертый заселЁнный заселенА кормЯщий кровоточАщий нажИвший налИвший " +
        "нанЯвшийся начАвший нАчатый низведЁнный облегчЁнный ободрЁнный обострЁнный отключЁнный повторЁнный " +
        "поделЁнный понЯвший прИнятый принятА приручЁнный прожИвший снятА сОгнутый " +
        "балУясь закУпорив начАв начАвшись отдАв поднЯв понЯв прибЫв создАв " +
        "вОвремя дОверху донЕльзя дОнизу дОсуха зАсветло зАтемно красИвее надОлго ненадОлго")
        .split(' ').distinct()

    val words: List<String> get() = NORM

    private val BY_WORD = NORM.associateBy { key(it) }

    private fun key(w: String) = w.lowercase().replace('ё', 'е')
    private fun stressed(w: String) = w.indices.firstOrNull { w[it].isUpperCase() } ?: -1
    private fun mark(w: String, i: Int) = w.lowercase().let { it.substring(0, i) + it[i].uppercaseChar() + it.substring(i + 1) }

    /** Верный вариант слова и надёжность (true — из списка норм или единственный в словаре). */
    private fun correct(word: String,positions:List<Int>): Pair<String, Boolean>? {
        BY_WORD[key(word)]?.let { return it to true }
        val l = word.lowercase()
        if(positions.isEmpty()||ReferenceLookup.hasInvalidStressPosition(l,positions))return null
        return mark(l, positions[0]-1) to (positions.size == 1)
    }

    private val WORD = Regex("[А-Яа-яЁё]+")

    private fun solveStress(text: String): Solver.Result? {
        if (!text.contains("ударени", ignoreCase = true) && !text.contains("ударный", ignoreCase = true)) return null
        // варианты ответа: слова ровно с одной заглавной гласной
        val opts = WORD.findAll(text).map { it.value }.filter { w ->
            val up = w.filter { it.isUpperCase() }
            up.length == 1 && up.lowercase() in V && w.length > 2 &&
                (stressed(w) > 0 || key(w) in BY_WORD)
        }.toList()
        if (opts.size < 2) return null
        val findError = Regex("(?iu)допущена\\s+ошибка").containsMatchIn(text)
        val right = ArrayList<Int>()
        val wrong = ArrayList<String>()
        val unsure = ArrayList<String>()
        val det = StringBuilder()
        val wordSteps=ArrayList<Solver.WordStep>()
        opts.forEachIndexed { n, w ->
            val knownNorm=BY_WORD[key(w)]
            // The curated teaching word list remains independent of the fallback dictionary.
            val positions=if(knownNorm==null)Dict.stressPositions(w)else emptyList()
            val invalidReference=knownNorm==null&&ReferenceLookup.hasInvalidStressPosition(w.lowercase(),positions)
            val c = correct(w,positions)
            val ok = c != null && stressed(c.first) == stressed(w)
            val alternatives=if(knownNorm==null&&!invalidReference) ReferenceLookup.stressed(w.lowercase(),positions) else emptyList()
            val outcome=when {
                c==null -> "Не определено"
                !c.second -> "Варианты: ${alternatives.joinToString(" / ").ifBlank { c.first }}"
                ok -> "Ударение совпадает: ${c.first}"
                else -> "Нужно: ${c.first}"
            }
            val reason=when {
                invalidReference -> "Позиция в локальном словаре непригодна для проверки ударения. Сверьте по другому словарю."
                c==null -> "В локальном словнике нет данных об ударении."
                knownNorm!=null -> "Ударение сверено со встроенным учебным словником."
                !c.second -> "В локальном словаре несколько ударений. Выбор зависит от значения и формы; проверьте контекст."
                else -> "В локальном словаре найдено одно ударение для этой формы."
            }
            wordSteps.add(Solver.WordStep(w,outcome,reason,w.lowercase()))
            if (c == null || !c.second) unsure.add("${n + 1}) $w")
            if (ok) right.add(n + 1) else if (c != null) wrong.add(c.first)
            det.appendLine("${n + 1}) $w — " + if(invalidReference) "данные об ударении непригодны; нужна проверка" else if (c == null) "нет в словаре" else if (ok) "верно" else "неверно, надо: ${c.first}")
        }
        var answer = if (findError) "Ответ: ${wrong.joinToString().ifEmpty { "не найдено" }}"
            else "Ответ: ${right.joinToString("").ifEmpty { "не найдено" }}"
        if (unsure.isNotEmpty()) answer += "\nПроверьте вручную: ${unsure.joinToString()}"
        return Solver.Result(answer, det.toString().trim(), answer, wordSteps)
    }

    // ---------- тренажёр: несколько вариантов с ключами ----------

    val TOPICS: Map<String, String> = TrainingBank.topics.mapValues { (_, questions) ->
        questions.joinToString(" ") { it.encoded }
    }

    private fun trainer(text: String): Solver.Result? {
        val t = text.lowercase().replace('ё', 'е').trim()
        if (t.length > 80 || !(t.startsWith("тренажер") || t.startsWith("вариант") || Regex("^\\d+\\s+вариант").containsMatchIn(t))) return null
        val count = (Regex("\\d+(?=\\s*вариант)").find(t)?.value?.toIntOrNull() ?: 1).coerceIn(1, 30)
        val topic = TOPICS.keys.firstOrNull { it.replace('ё', 'е') in t }
        val tasks = StringBuilder()
        val keys = StringBuilder()
        val stressSets = if (topic == null) TrainingBank.groups(
            NORM.filter { w -> w.count { it.lowercaseChar() in V } > 1 }, count, 5
        ) else emptyList()
        val topicSets = if (topic != null) TrainingBank.groups(TrainingBank.questions(topic), count, 8)
            else emptyList()
        for (v in 1..count) {
            tasks.appendLine("Вариант $v")
            keys.append("Вариант $v: ")
            if (topic == null) {
                // задание 4: пять слов, в части ударение нарочно переставлено
                val good = (2..4).random()
                val pool = stressSets[v - 1]
                tasks.appendLine("Укажите варианты, где верно выделен ударный гласный:")
                val ans = StringBuilder()
                val items = pool.mapIndexed { i, w ->
                    val bad = w.indices.filter { w[it].lowercaseChar() in V && it != stressed(w) }.random()
                    (if (i < good) w else mark(w, bad)) to (i < good)
                }.shuffled()
                items.forEachIndexed { i, (w, ok) -> tasks.appendLine("${i + 1}) ${w.replace('ё', 'е').replace('Ё', 'Е')}"); if (ok) ans.append(i + 1) }
                keys.appendLine(ans)
            } else {
                val words = topicSets[v - 1]
                tasks.appendLine("Вставьте пропущенные буквы ($topic):")
                words.forEachIndexed { i, w -> tasks.appendLine("${i + 1}) ${w.prompt}") }
                keys.appendLine(words.mapIndexed { i, w -> "${i + 1}-${w.answer}" }.joinToString())
            }
            tasks.appendLine()
        }
        return Solver.Result(tasks.toString().trim(), "Ключи:\n$keys", keys.toString().trim())
    }

    fun handle(text: String): Solver.Result? = trainer(text) ?: solveStress(text)
}
