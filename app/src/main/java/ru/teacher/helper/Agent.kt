package ru.teacher.helper

/**
 * Локальный ИИ-агент (без ключей и внешних моделей):
 *  1) выделяет нужное — убирает из текста шум (ссылки, колонтитулы, «Ответ: ____», номера страниц, «__ из 25»);
 *  2) решает задание словарём, правилами приставок и контекстом (пре-/при- по смыслу);
 *  3) спорные слова проверяет по интернету (если он есть) и возвращает только готовый ответ.
 * Если в тексте нет задания с пропусками, возвращает null — тогда приложение просто разбирает текст.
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

    /** Возвращает готовый ответ или null, если задания с пропусками в тексте не нашлось. */
    fun solve(text: String, progress: ((Int, Int) -> Unit)? = null, part: ((String) -> Unit)? = null): Solver.Result? {
        Web.reset(40)
        return Solver.run(clean(text), online = true, progress = progress, part = part)
    }
}
