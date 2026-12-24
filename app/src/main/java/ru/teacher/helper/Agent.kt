package ru.teacher.helper

import android.content.Context

/**
 * Локальный ИИ-агент: словари + встроенная нейросеть.
 *  1) выделяет нужное — убирает из текста шум (ссылки, колонтитулы, «Ответ: ____», номера страниц, «__ из 25»);
 *  2) решает задание словарём, правилами приставок и контекстом (пре-/при- по смыслу);
 *  3) спорные задания дополнительно объясняет встроенной нейросетью, без сетевых запросов.
 * Словарный результат не подменяется вероятностным ответом.
 */
object Agent {
    private val NOISE = listOf(
        Regex("(?i)https?://\\S+"),
        Regex("(?im)^.*\\bt\\.me/.*$"),
        Regex("(?im)^.*навигатор\\s+егэ.*$"),
        Regex("(?m)^\\s*=+\\s*Page\\s*\\d+\\s*=+\\s*$"),
        Regex("(?im)^\\s*Ответ\\s*:\\s*_*\\s*$"),
        Regex("(?im)^\\s*Запишите\\s+номера\\s+ответов\\.?\\s*$"),
        Regex("_{3,}\\s*из\\s*\\d+"),
        Regex("(?m)^\\s*\\d*\\s*Вставь(те)?\\s+пропущенные\\s+буквы.*$"),
    )

    // «и.. гонять» (после точек перенос пробела при распознавании) → «и..гонять»
    private val SPLIT_GAP = Regex("(?<![А-Яа-яЁё])([А-Яа-яЁё]{1,3})(\\.\\.)\\s+(?=[а-яё])")

    fun clean(text: String): String {
        var t = text.replace('\u00A0', ' ').replace("\r", "")
        for (r in NOISE) t = r.replace(t, "")
        t = SPLIT_GAP.replace(t) { it.groupValues[1] + it.groupValues[2] }
        return t.lines().joinToString("\n") { it.trimEnd() }
    }

    /** Правила и словари остаются главным источником; нейросеть объясняет неизвестное локально. */
    fun solve(ctx: Context, text: String, selected: Int = 0,
              progress: ((Int, Int) -> Unit)? = null, part: ((String) -> Unit)? = null,
              status: (String) -> Unit = {}): Solver.Result? {
        val cleaned = clean(text)
        val task = Tasks.handle(text, selected)
        val rules = task ?: Solver.run(cleaned, online = false, progress = progress, part = part)
        val hintOnly = task?.answer?.contains("автоматического ответа нет", ignoreCase = true) == true
        val unclear = rules?.let { it.brief.contains('?') || it.answer.contains("проверь", ignoreCase = true) ||
            it.details.contains("не определен", ignoreCase = true) } == true
        if (rules != null && !hintOnly && !unclear) return rules

        val prompt = buildString {
            append(if (hintOnly) "Реши задание и кратко объясни правило. " else "Объясни или реши задачу. ")
            if (selected > 0) append("Выбрано задание №$selected. ")
            append("\nЗадание:\n")
            append(text.take(2600))
            if (rules != null) append("\nРезультат словарей (не исправляй подтверждённые слова):\n" + rules.answer.take(700))
        }
        val generated = LocalAi.answer(ctx, prompt, status)
        if (generated == null) {
            if (rules != null) return rules
            return Solver.Result("Нейросеть сейчас недоступна на этом устройстве.",
                "Проверь свободное место и оперативную память. Словари и обычные режимы работают без модели.")
        }
        val labeled = "Локальный ИИ (черновик, проверьте):\n$generated"
        // Do not replace verified dictionary answers with probabilistic guesses.
        return if (rules != null && !hintOnly) Solver.Result(rules.answer + "\n\n" + labeled, rules.details, rules.brief)
        else Solver.Result(labeled, rules?.details ?: "Модель Qwen 1.5B работает на устройстве без сети.")
    }
    internal fun essay(ctx:Context, request:AiEssay.Request, operation:LocalAi.Request, status:(String)->Unit):ChatReply {
        if(operation.cancelled)return ChatReply("Остановлено",false,true)
        AiEssay.guard(request)?.let { return ChatReply(it,false,label="Сочинение · предварительная проверка") }
        val prompt=AiEssay.prompt(request)
        if(prompt.length>7200)return ChatReply("Исходник и сочинение не помещаются в локальный контекст. Сократите текст, не убирая нужные примеры.",false,true)
        val reply=LocalAi.reply(ctx,prompt,emptyList(),operation,essayMode=true,status=status)
        if(operation.cancelled)return ChatReply("Остановлено",false,true)
        return if(reply.text!=null)ChatReply(AiEssay.result(request,reply.text),true,label=request.label()+" · черновик ИИ")
        else ChatReply(reply.error?:"Не удалось проверить сочинение.",false,true)
    }

    internal data class ChatReply(val text: String, val model: Boolean, val error: Boolean = false, val label: String = "")

    /**
     * Independent chat. Ordinary conversation and requests to create exercises go to the
     * model; confidently solved existing exercises remain deterministic.
     */
    internal fun chat(ctx: Context, question: String, history: List<LocalAi.Message>, request: LocalAi.Request,
                      status: (String) -> Unit = {}): ChatReply {
        if (request.cancelled) return ChatReply("Остановлено", false, true)
        if(AiEssay.looksLikeRequest(question))return ChatReply("Для сочинения откройте «Сочинение №27» и вставьте исходный текст, проблему и при проверке свой ответ.",false,label="Сочинение ЕГЭ")
        if(AiPracticeDraft.isCollectionRequest(question)) {
            val draft=AiPracticeDraft.build(question)
            return ChatReply(draft?.text?:"Не удалось подобрать задания из базы. Уточните тему или номер задания.",false,label=draft?.label?:"Проверенный банк приложения")
        }
        val generation = Regex("(?iu)\\b(состав[а-яё]*|придум[а-яё]*|созда[а-яё]*|сгенер[а-яё]*)\\b").containsMatchIn(question)
        val evidence = if (!generation && Dict.ready) {
            val cleaned = clean(question)
            val detected = Tasks.detect(question)
            // Do not mistake normal conversational punctuation or references to a previous
            // exercise for a complete dictionary-based exercise.
            if (detected != 0 || Analyzer.gapTokens(cleaned).isNotEmpty())
                runCatching { Tasks.handle(question, detected) ?: Solver.run(cleaned, online = false) }.getOrNull()
            else null
        } else null
        val note = evidence?.let { it.answer + "\n" + it.details }
        val uncertain = note?.let {
            Regex("(?iu)проверь|спорн|не определ|не найден|нет в словаре|не увер|автоматического ответа нет|\\?").containsMatchIn(it)
        } ?: true
        // Many syntax/grammar handlers are heuristics, not authoritative. Label them accordingly.
        val type = Tasks.detect(question)
        val dictionary = type == 4 || type in 9..12 || type == 15 || (type == 0 && Analyzer.gapTokens(question).isNotEmpty())
        if (evidence != null && note != null && dictionary && !uncertain) {
            return ChatReply(evidence.answer + if (evidence.details != evidence.answer) "\n\n" + evidence.details else "",
                model = false, label = "Словари и правила")
        }
        val prompt = if (note != null) {
            // Keep the user's text and evidence bounded independently so an exercise does not
            // disappear behind an overly long dictionary result.
            question.take(3000) + "\n\nПодсказки локальных правил (могут быть неполными):\n" + note.take(1100) +
                "\nОбъясни ответ, не заменяя подтверждённые слова догадками."
        } else question
        val generated = LocalAi.reply(ctx, prompt, history, request, status = status)
        if (request.cancelled) return ChatReply("Остановлено", false, true)
        if (generated.text != null) return ChatReply(generated.text, model = true, label = "Локальный ИИ · проверьте ответ")
        if (note != null) return ChatReply(note + "\n\n" + generated.error.orEmpty(), false, label = "Подсказки словарей и правил")
        return ChatReply(generated.error ?: "Модель недоступна.", false, true)
    }

}
