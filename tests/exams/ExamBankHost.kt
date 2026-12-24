package ru.teacher.helper

import kotlin.random.Random

fun main() {
    val all = ExamBank.questions
    fun norm(s:String)=s.lowercase().replace('ё','е').trim().replace(Regex("\\s+")," ")
    check(all.groupBy{Triple(it.exam,it.number,norm(it.prompt)+"|"+it.options.map(::norm).sorted().joinToString("|"))}.values.all{it.size==1}) { "Duplicate active questions, including reordered option sets" }
    check(TrainingBank.topics.values.flatten().all{Regex("\\[[^]]+]").findAll(it.encoded).count()==1})
    check(all.size>2502)
    all.filter{it.ordered}.forEach{q->
       check(q.isCorrect(q.answer));check(q.isCorrect(q.answer.toList().joinToString(", ")))
       check(!q.isCorrect(q.answer.reversed())) 
    }
    check(all.size == all.map { it.id }.distinct().size) { "Duplicate IDs" }
    check(all.all { it.prompt.isNotBlank() && it.explanation().isNotBlank() })
    check(all.all { it.isCorrect(it.answer) })
    check(all.none { it.isCorrect("") || it.isCorrect("___") })
    check(all.all { q -> q.alternatives.all(q::isCorrect) })
    all.filter { it.options.isNotEmpty() && !it.multi && !it.ordered }.forEach { q ->
        check(q.answer.toInt() in 1..q.options.size)
        check(q.options.size == q.options.distinct().size)
        for (i in q.options.indices) check(q.isCorrect((i + 1).toString()) == (i + 1 == q.answer.toInt()))
    }
    all.filter { it.multi }.forEach {
        val positions = if(it.options.isNotEmpty()) it.options.indices.map{(it+1).toString()} else Regex("\\((\\d+)\\)").findAll(it.prompt).map { m -> m.groupValues[1] }.toList()
        check(it.answer.toList().distinct().size == it.answer.length); check(it.options.distinct().size==it.options.size)
        check(it.answer.all { digit -> digit.toString() in positions })
        check(it.isCorrect(it.answer.reversed().map(Char::toString).joinToString(", ")))
        check(!it.isCorrect(it.answer + "a"))
        check(!it.isCorrect(it.answer + it.answer.last()))
    }
    val yo = TrainingBank.questions("словарные").firstOrNull{it.answer=="ё"}?.let{q->ExamQuestion("yo",ExamKind.EGE,9,q.prompt,emptyList(),q.answer,"ok")} ?: ExamQuestion("yo",ExamKind.EGE,9,"ш…пот",emptyList(),"ё","ok")
    check(!yo.isCorrect("е"))
    for (exam in ExamKind.entries) {
        val topics = ExamBank.topics(exam)
        check(topics.map { it.number } == if (exam == ExamKind.OGE) (2..12).toList() else (1..26).toList())
        val fullSeen=mutableSetOf<String>()
        repeat(12){i->
            val v=ExamBank.practice(exam,null,1,fullSeen,Random(i))
            check(ExamBank.isFullTest(exam,v))
            check(v.none{it.id in fullSeen})
            fullSeen.addAll(v.map{it.id})
            check(ExamBank.writingTasks(exam,v).size == if(exam==ExamKind.EGE)1 else 2)
        }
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
            check(pool.size >= 4) { "${exam.name} ${topic.number}: ${pool.size}" }; println("  №${topic.number}: ${pool.size}")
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
    for(t in ExamBank.studyTopics()){
         val pool=ExamBank.studyPool(t.id)
         check(pool.size==t.count && pool.all{ExamBank.find(it.id)==it&&it.isCorrect(it.answer)})
         val seen=mutableSetOf<String>()
         while(seen.size<pool.size){val part=ExamBank.studyPractice(t.id,10,seen);check(part.none{it.id in seen});seen+=part.map{it.id}}
         println("Study ${t.id}: ${pool.size}")
    }
    check(ExamBank.studyTopics("ударения").any{it.id=="stress"})
    check(ExamBank.studyTopics("пре при").any{it.id=="pre-pri"})
    val buffered=java.io.ByteArrayOutputStream();ExamSnapshot.write(all,buffered)
    check(ExamSnapshot.read(java.io.ByteArrayInputStream(buffered.toByteArray()))==all)
    println("Total ${all.size}: unique bank, scoring, linked variants, topic cycles, snapshot parity tested.")
}
