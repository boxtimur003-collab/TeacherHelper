package ru.teacher.helper

/** Verified exercise generation for common chat intents. No model-created answer keys. */
internal object AiPracticeDraft {
    data class Result(val text: String, val label: String)
    private fun has(text: String, pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(text)

    fun build(question: String): Result? {
        val q = question.lowercase().replace('ё', 'е')
        if (!has(q, "\\b(состав[а-я]*|придум[а-я]*|созда[а-я]*|сгенер[а-я]*|дай|подбери)\\b")) return null
        if (!has(q, "(задани|упражнени|вариант|вопрос|тест|слов[ао]?\\b|пример)")) return null
        // Don't interpret requests for several test variants as one variant unless the user asked for a single one.
        if (has(q, "\\b(?:[2-9]|[1-9]\\d)\\s+вариант")) return null
        val asked = Regex("(\\d{1,3})\\s*(?:задани|вопрос|пример|упражнен|слов[ао]?\\b)").find(q)?.groupValues?.get(1)?.toIntOrNull()
        val want = (asked ?: 5).coerceIn(1, 30)
        if (has(q, "безударн") && has(q, "проверяем|проверк|проверочн") && !has(q, "непроверяем")) {
            val words = listOf(
                "г..ра (высокая)|о — горы", "в..да (питьевая)|о — воды", "тр..ва (зелёная)|а — травы",
                "л..сной (воздух)|е — лес", "м..ряк (опытный)|о — море", "д..жди (частые)|о — дождь",
                "с..ды (цветущие)|а — сад", "гр..за (сильная)|о — грозы", "к..за (домашняя)|о — козы",
                "б..льной (человек)|о — боль", "гр..бы (съедобные)|и — гриб", "ст..лы (письменные)|о — стол",
                "л..сток (бумаги)|и — лист", "дв..ры (школьные)|о — двор", "р..ка (глубокая)|е — реки",
                "сл..ды (на снегу)|е — след", "х..лмы (зелёные)|о — холм", "к..рмить (птиц)|о — корм",
                "пл..сать (вместе)|я — пляска", "гр..чи (перелётные)|а — грач"
            ).shuffled().take(want)
            val result = buildString {
                appendLine("Проверяемая безударная гласная · ${words.size} заданий")
                appendLine("Вставьте букву, подберите проверочное слово.")
                if (asked != null && words.size < asked) appendLine("Показано ${words.size} из запрошенных $asked.")
                appendLine()
                words.forEachIndexed { i, item -> appendLine("${i+1}. ${item.substringBefore('|')}") }
                if (!has(q, "без (ключ|ответ)")) {
                    appendLine("\nКлюч:")
                    words.forEachIndexed { i, item -> appendLine("${i+1}. ${item.substringAfter('|')}") }
                }
            }.trim()
            return Result(result, "Проверенные авторские задания")
        }
        val letterTopic = when {
            has(q, "пре\\s*[/–—-]\\s*при|пре\\s+и\\s+при|пре\\s+или\\s+при") -> "пре/при"
            has(q, "\\bз\\s*(?:/|и|или)\\s*с\\b") -> "з/с"
            has(q, "\\bы\\s*(?:/|и|или)\\s*и\\b") -> "ы/и"
            has(q, "\\bъ\\s*(?:/|и|или)\\s*ь\\b") -> "ъ/ь"
            has(q, "\\bн\\s*(?:/|и|или)\\s*нн\\b|\\bнн\\s*(?:/|и|или)\\s*н\\b") -> "н/нн"
            has(q, "словарн[а-я]+\\s+слов") -> "словарные"
            else -> null
        }
        if (letterTopic != null) {
            val words = TrainingBank.questions(letterTopic).shuffled().take(want)
            if (words.isEmpty()) return null
            val result = buildString {
                appendLine("Тренировка · ${letterTopic.uppercase()} · ${words.size} заданий")
                appendLine("Вставьте пропущенные буквы.")
                if (asked != null && words.size < asked) appendLine("В этом ответе показано ${words.size} из запрошенных $asked.")
                appendLine()
                words.forEachIndexed { i, item -> appendLine("${i+1}. ${item.prompt}") }
                if (!has(q, "без (ключ|ответ)")) {
                    appendLine("\nКлюч:")
                    words.forEachIndexed { i, item -> appendLine("${i+1}. ${item.answer} — ${item.full}") }
                }
            }.trim()
            return Result(result, "Проверенный банк слов")
        }

        val exam = if ("огэ" in q) ExamKind.OGE else ExamKind.EGE
        val topics = ExamBank.topics(exam)
        val number = Regex("(?:№\\s*|номер\\s+|задани[еяйю]\\s+)(\\d{1,2})(?!\\d)").find(q)?.groupValues?.get(1)?.toIntOrNull()
        val numbers: List<Int> = if (number != null) listOf(number) else when {
            has(q, "запят") -> if (exam == ExamKind.OGE) listOf(5) else (16..20).toList()
            has(q, "пунктуаци|знаки препинан") -> if (exam == ExamKind.OGE) listOf(4,5) else (16..21).toList()
            has(q, "ударени|орфоэпи") -> if (exam == ExamKind.EGE) listOf(4) else emptyList()
            has(q, "безударн|корн") -> if (exam == ExamKind.EGE) listOf(9) else listOf(7)
            has(q, "пристав") -> if (exam == ExamKind.EGE) listOf(10) else listOf(7)
            has(q, "суффикс") -> if (exam == ExamKind.EGE) listOf(11) else listOf(7)
            has(q, "окончани|спряжен") -> if (exam == ExamKind.EGE) listOf(12) else listOf(7)
            has(q, "пароним") -> if (exam == ExamKind.EGE) listOf(5) else emptyList()
            has(q, "орфограф|правопис") -> if (exam == ExamKind.OGE) listOf(6,7) else (9..15).toList()
            has(q, "форм[а-я]*\\s+слов") -> if (exam == ExamKind.OGE) listOf(8) else listOf(7)
            has(q, "грамматическ[а-я]*\\s+основ") -> if (exam == ExamKind.OGE) listOf(2) else emptyList()
            has(q, "лексик|значени[а-я]*\\s+слов") -> if (exam == ExamKind.OGE) listOf(12) else listOf(2,25)
            has(q, "выразительн") -> if (exam == ExamKind.OGE) listOf(11) else listOf(22)
            else -> emptyList()
        }
        val selection = if (numbers.isNotEmpty()) {
            numbers.flatMap { ExamBank.pool(exam, it) }.distinctBy { it.id }.shuffled().take(want)
        } else if (number == null && has(q, "огэ|егэ") && has(q, "вариант|тест")) {
            if (asked == null) topics.mapNotNull { ExamBank.pool(exam, it.number).randomOrNull() }
            else ExamBank.questions.filter { it.exam == exam }.shuffled().take(want)
        } else return null
        if (selection.isEmpty()) return null
        val title = if (numbers.size == 1) "Тренировка № ${numbers.single()}" else "Тренировка"
        val (paper, keys) = ExamBank.worksheet(exam, selection, title, includeNotes = true)
        val result = buildString {
            append(paper)
            if (asked != null && selection.size < asked) append("\n\nПоказано ${selection.size} из запрошенных $asked заданий.")
            if (!has(q, "без (ключ|ответ)")) append("\n\n").append(keys)
            append("\n\nЭто авторские тренировочные задания, не официальный КИМ ФИПИ.")
        }
        return Result(result, "Проверенный банк заданий")
    }
}
