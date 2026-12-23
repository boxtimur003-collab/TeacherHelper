package ru.teacher.helper

import kotlin.random.Random

fun main() {
    val all = ExamBank.questions
    check(all.size == all.map { it.id }.distinct().size) { "Duplicate IDs" }
    check(all.all { it.prompt.isNotBlank() && it.explanation().isNotBlank() })
    check(all.all { it.isCorrect(it.answer) })
    check(all.none { it.isCorrect("") || it.isCorrect("___") })
    check(all.all { q -> q.alternatives.all(q::isCorrect) })
    all.filter { it.options.isNotEmpty() }.forEach { q ->
        check(q.answer.toInt() in 1..q.options.size)
        check(q.options.size == q.options.distinct().size)
        for (i in q.options.indices) check(q.isCorrect((i + 1).toString()) == (i + 1 == q.answer.toInt()))
    }
    all.filter { it.multi }.forEach {
        val positions = Regex("\\((\\d+)\\)").findAll(it.prompt).map { m -> m.groupValues[1] }.toList()
        check(it.answer.toList().distinct().size == it.answer.length)
        check(it.answer.all { digit -> digit.toString() in positions })
        check(it.isCorrect(it.answer.reversed().map(Char::toString).joinToString(", ")))
        check(!it.isCorrect(it.answer + "a"))
        check(!it.isCorrect(it.answer + it.answer.last()))
    }
    val yo = all.first { it.answer == "ё" }
    check(!yo.isCorrect("е"))
    for (exam in ExamKind.entries) {
        val topics = ExamBank.topics(exam)
        check(topics.map { it.number } == if (exam == ExamKind.OGE) (2..12).toList() else (1..26).toList())
        val each = ExamBank.practice(exam, null, 1, emptySet(), Random(3))
        check(each.map { it.number } == topics.map { it.number })
        val testPaper = ExamBank.worksheet(exam, each, "Variant", true)
        each.forEachIndexed { index, q ->
            check("${index + 1}. [№ ${q.number}]" in testPaper.first)
            check("${index + 1}. ${q.answer}" in testPaper.second)
        }
        check("Ответ: _____________________" in testPaper.first)
        topics.forEach { topic ->
            val pool = ExamBank.pool(exam, topic.number)
            check(pool.size >= 4) { "${exam.name} ${topic.number}: ${pool.size}" }
            val seen = mutableSetOf<String>()
            while (seen.size < pool.size) {
                val newRound = ExamBank.practice(exam, topic.number, 5, seen, Random(seen.size))
                check(newRound.isNotEmpty())
                check(newRound.none { it.id in seen })
                seen.addAll(newRound.map { it.id })
            }
            check(ExamBank.practice(exam, topic.number, 5, seen, Random(0)).isNotEmpty())
            val generated = ExamBank.variants(exam, mapOf(topic.number to 2), 30, Random(1))
            check(generated.size == 30)
            generated.forEach { variant -> check(variant.size == 2 && variant.map { it.id }.distinct().size == 2) }
            val early = generated.flatten().take(pool.size)
            check(early.map { it.id }.distinct().size == early.size)
        }
        val papers = ExamBank.variants(exam, topics.associate { it.number to 1 }, 3, Random(9))
        check(papers.size == 3 && papers.all { it.size == topics.size })
        check(papers.flatten().map { it.id }.distinct().size == 3 * topics.size)
        println("${exam.label}: ${all.count { it.exam == exam }} exercises in ${topics.size} topics, variant/no-repeat/key tests OK")
    }
    check(runCatching { ExamBank.variants(ExamKind.EGE, mapOf(1 to 100), 1) }.isFailure)
    check(runCatching { ExamBank.variants(ExamKind.EGE, mapOf(1 to 1), 0) }.isFailure)
    println("Total ${all.size}: bank, scoring, all topic variants tested.")
}
