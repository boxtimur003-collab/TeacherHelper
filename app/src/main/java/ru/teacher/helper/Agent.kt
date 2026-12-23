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
        else Solver.Result(labeled, rules?.details ?: "Модель Qwen 0.5B работает на устройстве без сети.")
    }
}
