package ru.teacher.helper

import java.io.File
import kotlin.random.Random

// Только для хост-теста генератора; Android Dict/Solver не нужны для учительских вариантов.
object Dict { fun stressPositions(word: String): List<Int> = error("Unexpected dictionary lookup for $word") }
object Solver { data class Result(val answer: String, val details: String, val brief: String = "") }

fun main(args: Array<String>) {
    val dictionary = File(args[0]).useLines { it.toSet() }
    val rng = Random(2026)
    var total = 0
    for ((topic, bank) in TrainingBank.topics) {
        check(bank.size >= 50) { "Too few questions: $topic" }
        check(bank.map { it.id }.distinct().size == bank.size) { "Duplicate questions $topic" }
        check(bank.map { it.full.substringBefore(" (") }.distinct().size == bank.size)
        bank.forEach { q ->
            check(q.encoded.count { it == '[' } == 1 && q.encoded.count { it == ']' } == 1)
            check(q.full.substringBefore(" (") in dictionary) { "Absent dictionary word: ${q.full}" }
            val options = TrainingBank.options(topic, q)
            check(options.size >= 2 && options.distinct() == options && q.answer in options) { q.toString() }
            check(q.prompt.count { it == '…' } == 1) { q.toString() }
        }
        var seen = emptySet<String>()
        var recent = emptySet<String>()
        var rounds = 0
        while (seen.size < bank.size) {
            val chosen = TrainingBank.round(topic, seen, 10, recent, rng).map { it.id }
            check(chosen.distinct().size == chosen.size && chosen.none { it in seen })
            seen += chosen
            recent = chosen.toSet()
            rounds++
        }
        check(seen.size == bank.size)
        check(TrainingBank.round(topic, seen, 10, recent, rng).none { it.id in recent })
        val variants = TrainingBank.groups(bank, 30, 8, rng)
        check(variants.size == 30)
        check(variants.all { it.size == 8 && it.distinct().size == 8 })
        check(variants.flatten().take(bank.size).distinct().size == bank.size)
        val generated = Ege.handle("3 вариантов $topic")!!
        check(generated.answer.lines().count { Regex("^\\d+\\)").containsMatchIn(it) } == 24)
        check(generated.answer.lines().filter { Regex("^\\d+\\)").containsMatchIn(it) }.map { it.substringAfter(") ") }.distinct().size == 24)
        check(generated.details.lines().count { it.startsWith("Вариант ") } == 3)
        total += bank.size
        println("$topic: ${bank.size} dictionary-verified words; $rounds unique rounds; 30 generated variants")
    }
    val stress = Ege.handle("3 вариантов")!!
    check(stress.answer.lines().count { Regex("^\\d+\\)").containsMatchIn(it) } == 15)
    println("PASS: $total words across ${TrainingBank.topics.size} topics plus stress variants")
}
