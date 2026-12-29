package ru.teacher.helper

fun main(args:Array<String>) {
    if(args.isNotEmpty()){
        val prepared=java.io.File(args.single()).inputStream().use{ExamSnapshot.read(it)}
        check(ExamBank.installPrepared(prepared))
        println("Prepared bank: ${prepared.size} entries")
    }
    val cases = listOf(
        "unknown-topic" to ("Составь 10 задач ЕГЭ, неизвестная тема" to { r: AiPracticeDraft.Result? -> r == null || !r.text.contains("Подобрано") }),
        "unknown-explicit" to ("Составь 6 заданий ОГЭ по теме космонавтики" to { r: AiPracticeDraft.Result? -> r == null || !r.text.contains("Подобрано") }),
        "two-exam-types" to ("Составь 5 заданий ЕГЭ и ОГЭ на ударения" to { r: AiPracticeDraft.Result? -> r == null || !r.text.contains("Подобрано") }),
        "zero-count" to ("Составь 0 заданий ОГЭ на запятые" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") }),
        "large-count" to ("Составь 1000 заданий ЕГЭ на ударения" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 120") && r.text.contains("запрошенных 1000") }),
        "generic-count" to ("Составь 12 заданий ОГЭ без ответов" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 12") && !r.text.contains("Ключи:") }),
        "generic-variant" to ("Составь тренировочный вариант ЕГЭ по русскому языку с ответами и пояснениями" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("[№ 26]") && r.text.contains("Ключи:") }),
        "known-theme" to ("Подбери 8 заданий ОГЭ по теме пунктуации" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 8") && !r.text.contains("[№ 6]") }),
        "known-task-number" to ("Составь 4 задания ОГЭ № 8 без ответов" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 4") && r.text.contains("[№ 8]") && !r.text.contains("Ключи:") }),
        "invalid-task-number" to ("Составь 4 задания ОГЭ № 100" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") }),
        "multiple-task-numbers" to ("Составь 4 задания ОГЭ № 4 и № 5" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 4") && r.text.contains("[№ 4]") && r.text.contains("[№ 5]") }),
        "overflow-count" to ("Составь 999999999999999999999 задания ЕГЭ на ударения" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") }),
        "generic-short" to ("Составь 10 коротких заданий ОГЭ" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 10") }),
        "generic-practice" to ("Составь пробный тест ЕГЭ на 10 заданий" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 10") }),
        "generic-exam" to ("Составь 10 заданий ОГЭ для подготовки к экзамену" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 10") }),
        "generic-one" to ("Составь один вариант ЕГЭ" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("[№ 26]") }),
        "generic-explanation" to ("Составь 10 заданий ОГЭ с ответами и кратким объяснением" to { r: AiPracticeDraft.Result? -> r != null && r.text.contains("Подобрано 10") && r.text.contains("Ключи:") }),
        "negative-count" to ("Составь -5 заданий ЕГЭ на ударения" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") }),
        "decimal-count" to ("Составь 1,5 задания ЕГЭ на ударения" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") }),
        "range-number" to ("Составь 5 заданий ОГЭ №4–6" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") }),
        "list-number" to ("Составь 5 заданий ОГЭ №4, 5 и 6" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") }),
        "explicit-neg-number" to ("Составь 5 заданий ОГЭ № -4" to { r: AiPracticeDraft.Result? -> r != null && !r.text.contains("Подобрано") })
    )
    val failures = cases.filter { (name, pair) ->
        val (question, predicate) = pair
        val okay = predicate(AiPracticeDraft.build(question))
        println("${if(okay) "PASS" else "FAIL"} $name")
        !okay
    }
    check(failures.isEmpty()){ "Failed ${failures.size}/${cases.size}" }
}
