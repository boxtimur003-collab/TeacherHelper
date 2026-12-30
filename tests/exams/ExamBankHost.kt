package ru.teacher.helper

import kotlin.random.Random
import java.io.File

fun main(args:Array<String>) {
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val all = ExamBank.questions
    fun norm(s:String)=s.lowercase().replace('ё','е').trim().replace(Regex("\\s+")," ")
    check(all.groupBy{Triple(it.exam,it.number,norm(it.prompt)+"|"+it.options.map(::norm).sorted().joinToString("|"))}.values.all{it.size==1}) { "Duplicate active questions, including reordered option sets" }
    check(TrainingBank.topics.values.flatten().all{Regex("\\[[^]]+]").findAll(it.encoded).count()==1})
    check(all.size>2502)
    // New independent primary contexts must not be counted by reordering old questions.
    val numericKeys=mapOf(
        "speech-ege-5-098" to "артистической", "speech-ege-5-099" to "жилищный", "speech-ege-5-100" to "дипломантом",
        "speech-ege-6-097" to "глаз", "speech-ege-6-098" to "снег", "speech-ege-6-099" to "небо", "speech-ege-6-100" to "маслу",
        "OGE-9-phrase-95" to "бюст из бронзы", "OGE-9-phrase-96" to "слепок из гипса", "OGE-9-phrase-97" to "книга папы",
        "OGE-9-phrase-98" to "перо сокола", "OGE-9-phrase-99" to "лапа тигра"
    )
    check(all.size>=2802)
    for((exam,number) in listOf(ExamKind.EGE to 5,ExamKind.EGE to 6,ExamKind.OGE to 9))check(ExamBank.pool(exam,number).size>=100)
    check(numericKeys.all{(id,key)->ExamBank.find(id)?.let{it.answer==key && it.isCorrect(key) && it.note.isNotBlank()}==true})
    check(ExamBank.find("OGE-9-phrase-97")!!.isCorrect("книга отца"))

    // Distinct new OGE forms are appended without altering any existing question.
    val oge8Keys=listOf("штор", "гирлянд", "грядок", "спичек", "папок", "эскизов", "скатертей", "колоколов", "браслетов", "контейнеры", "кремы", "бюллетени", "девятисот", "семьюстами", "двухстах", "шестистах", "пятистах", "восьмистах", "опрокинешь", "мёрзнет", "выйдите", "вытри", "шепчешь", "ткут", "зажги", "сотри", "мелют", "пашут")
    check(all.size>=2830 && ExamBank.pool(ExamKind.OGE,8).size==100)
    check(oge8Keys.size==28 && oge8Keys.distinct().size==28)
    for((i,answer) in oge8Keys.withIndex()){
        val q=ExamBank.find("OGE-8-morph-${72+i}")!!
        check(q.exam==ExamKind.OGE && q.number==8 && q.answer==answer && q.isCorrect(answer) && q.note.isNotBlank())
        check(q.id==all[2802+i].id)
    }

    // Twenty original matching tasks: independent option sentences and balanced ordered keys.
    val oge4Keys = "243 314 234 531 415 354 142 132 123 542 214 153 431 521 325 345 512 253 451 425".split(' ')
    check(all.size>=2850 && ExamBank.pool(ExamKind.OGE,4).size>=50)
    val oldOge4 = all.take(2830).filter { it.exam==ExamKind.OGE && it.number==4 }
    check(oldOge4.size==30)
    val oldText = all.take(2830).joinToString("\n") { q ->
        norm(listOf(q.prompt, q.answer, q.note).plus(q.options).plus(q.alternatives).joinToString(" "))
    }
    val addedOge4 = oge4Keys.mapIndexed { i, key ->
        val q = ExamBank.find("grammar-oge-4-extra-${i+1}")!!
        check(q==all[2830+i] && q.exam==ExamKind.OGE && q.number==4)
        check(q.ordered && !q.multi && q.options.size==5 && q.answer==key)
        check(key.toSet().size==3 && q.isCorrect(key) && !q.isCorrect(key.reversed()))
        check(q.note.lines().size==6 && q.options.all { norm(it) !in oldText })
        q
    }
    check(addedOge4.flatMap { it.options }.map(::norm).distinct().size==100)
    for (letter in 0..2) check(oge4Keys.groupingBy { it[letter] }.eachCount().values.toSet()==setOf(4))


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
            val displayed=if(exam==ExamKind.OGE)q.number else index+1
            check("$displayed. [№ ${q.number}]" in testPaper.first)
            check("$displayed. ${q.answer}" in testPaper.second)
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
    // The original exception IDs must remain stable when we append new contexts.
    val exceptionAnswers=listOf("и","и","я","и","и","я","и","и","и","и","я","е","ю",
        "и","и","и","и","и","и","и","о","о","о","а","а","ы","ы","ы","ы","н","н","н","ю")
    for(exam in ExamKind.entries){
        val pool=ExamBank.studyPool("exceptions",exam)
        check(pool.size==100 && pool.map{norm(it.prompt)}.distinct().size==100)
        check(pool[0].prompt.endsWith("стекля…ый") && pool[66].prompt.endsWith("пр…ёмник (радио)"))
        val added=pool.drop(67)
        check(added.map{it.answer}==exceptionAnswers)
        check(added.all{it.note.contains('\n') && it.explanation().substringAfter('\n').length>24 && ExamBank.find(it.id)==it})
        added.forEach{q-> check(q.isCorrect(q.answer)); check(!q.isCorrect("___"));check(!q.isCorrect(if(q.answer=="и")"ы" else if(q.answer=="н")"нн" else "и"))}
        val afterOld=ExamBank.studyPractice("exceptions",33,pool.take(67).map{it.id}.toSet(),Random(8),exam)
        check(afterOld.map{it.id}.toSet()==added.map{it.id}.toSet())
    }
    check(ExamBank.studyTopics("дезинфекция").any{it.id=="exceptions" && it.count==100})
    check(ExamBank.studyTopics("ударения").any{it.id=="stress"})
    check(ExamBank.studyTopics("пре при").any{it.id=="pre-pri"})
    val buffered=java.io.ByteArrayOutputStream();ExamSnapshot.write(all,buffered)
    check(ExamSnapshot.read(java.io.ByteArrayInputStream(buffered.toByteArray()))==all)
    checkWorksheetPrintContract()
    checkResultPresentation()
    checkPracticeProgress()
    println("Total ${all.size}: unique bank, scoring, linked variants, topic cycles, snapshot parity tested.")
}

private fun checkWorksheetPrintContract(){
    val exam=ExamKind.OGE
    val papers=ExamBank.variants(exam,ExamBank.topics(exam).associate{it.number to 1},30,Random(9))
    val v=papers.first{it.first{q->q.number==10}.passageId!!.startsWith("oge-v4-")}
    val writing=ExamBank.writingTasks(exam,v)
    check(writing.map{it.number}==listOf(1,13))
    val exposition=writing.first().sourceText!!
    val paperTitle="Учебный комплект — вариант 2"
    val plain=ExamBank.worksheet(exam,v,paperTitle,false)
    val detailed=ExamBank.worksheet(exam,v,paperTitle,true)
    fun headings(s:String)=s.lines().mapNotNull{line->
        Regex("^(?:№)?(\\d+)\\. ").find(line)?.groupValues?.get(1)?.toInt()
    }
    fun studentHeadings(s:String)=s.lines().mapNotNull{line->
        Regex("^(?:(\\d+)\\. \\[№ \\d+]|№(\\d+)\\.) ").find(line)?.groupValues
            ?.let{it[1].ifBlank{it[2]}.toInt()}
    }
    check(studentHeadings(plain.first)==(1..13).toList()){studentHeadings(plain.first)}
    check(headings(plain.second)==(1..13).toList()){headings(plain.second)}
    check(plain.first==detailed.first)
    check(exposition !in plain.first&&exposition in plain.second&&exposition in detailed.second)
    check("Ключи:" !in plain.first&&v.all{it.note !in plain.first&&plain.first.contains("${it.number}. [№ ${it.number}] ${it.display()}")})
    v.forEach{q->check(plain.second.lines().any{it=="${q.number}. ${q.answer}"+if(q.alternatives.isEmpty())"" else " (также: ${q.alternatives.joinToString(" / ")})"})}
    check(plain.first.contains("№1. Сжатое изложение")&&plain.first.contains("№13. "+writing.last().title))
    check(plain.second.indexOf("№1. Проверяется учителем.")<plain.second.indexOf("2. ${v.first().answer}"))
    check(plain.second.trimEnd().endsWith("№13. Проверяется учителем."))
    // Even if a caller presents a full OGE in another order, its printed exam numbering is official.
    check(ExamBank.worksheet(exam,v.reversed(),paperTitle,false)==plain)
    val preview=ExamWorksheetPreview(exam,1,true,detailed)
    val tasks=preview.documentFor("Учебный комплект",exam,1,true,false)!!
    val keys=preview.documentFor("Учебный комплект",exam,1,true,true)!!
    check(tasks.title=="Учебный комплект — ОГЭ — вариант 2 — задания"&&tasks.text==detailed.first)
    check(keys.title=="Учебный комплект — ОГЭ — вариант 2 — ключи"&&keys.text==detailed.second)
    check(preview.documentFor("Учебный комплект",exam,0,true,true)==null)
    check(preview.documentFor("Учебный комплект",exam,1,false,true)==null)
    check(preview.documentFor("Учебный комплект",ExamKind.EGE,1,true,true)==null)
    check(ExamWorksheetPreview(ExamKind.EGE,0,false,"Документ" to "Ключ").documentFor("Проба",ExamKind.EGE,0,false,false)!!.title=="Проба — ЕГЭ — вариант 1 — задания")
    val partial=ExamBank.variants(exam,mapOf(2 to 2,8 to 1),1,Random(42)).single()
    val part=ExamBank.worksheet(exam,partial,"Тема",false)
    check(studentHeadings(part.first)==(1..3).toList()&&headings(part.second)==(1..3).toList())
    check(partial.indices.all{part.first.contains("${it+1}. [№ ${partial[it].number}]")})
    check("№1. Сжатое изложение" !in part.first&&"№13." !in part.second)
    println("PRINT CONTRACT PASS: actual full OGE 1–13 ordering, exact official answer numbers 2–12, teacher-only exposition; partial numbering stable; print selection identity and distinct role/variant/exam titles")
}

private fun checkResultPresentation(){
    for(exam in ExamKind.entries){
        val variant=ExamBank.practice(exam,null,1,emptySet(),Random(73))
        val expected=if(exam==ExamKind.OGE)(2..12).toList() else (1..26).toList()
        val writing=if(exam==ExamKind.OGE)listOf(1,13) else listOf(27)
        val shown=ExamResultPresentation(variant,true)
        check(shown.full&&variant.indices.map(shown::number)==expected)
        check(variant.indices.map(shown::detailLabel)==expected.map{"№ $it"})
        check(shown.writing.map{it.number}==writing)
        val reversed=ExamResultPresentation(variant.reversed(),true)
        check(reversed.full&&variant.indices.map(reversed::number)==expected.reversed())
        val raw=writing.map{"Ответ к №$it"}
        val review=shown.writtenReview(raw)
        check(!review.malformed&&review.unmatched.isEmpty())
        check(review.rows.map{it.number}==writing&&review.rows.map{it.answer}==raw)
        check(review.rows.map{it.displayedAnswer()}==raw)
        check(review.rows.map{it.title}==shown.writing.map{it.title})
        val blank=shown.writtenReview(writing.map{""})
        check(!blank.malformed&&blank.rows.all{it.answer==""&&it.displayedAnswer()=="Нет ответа"})
        val missing=shown.writtenReview(emptyList())
        check(missing.malformed&&missing.unmatched.isEmpty())
        check(missing.rows.map{it.number}==writing&&missing.rows.all{it.answer==null&&it.displayedAnswer()=="Ответ не передан"})
        val extra=shown.writtenReview(raw+"Лишний ответ")
        check(extra.malformed&&extra.unmatched==raw+"Лишний ответ")
        check(extra.rows.all{it.answer==null&&it.displayedAnswer()=="Ответ не сопоставлен"})
        if(writing.size==2){
            val short=shown.writtenReview(raw.take(1))
            check(short.malformed&&short.unmatched==raw.take(1)&&short.rows.all{it.answer==null})
            val mixed=shown.writtenReview(listOf("",raw[1]))
            check(!mixed.malformed&&mixed.rows[0].displayedAnswer()=="Нет ответа"&&mixed.rows[1].answer==raw[1])
        }
        val partial=ExamBank.practice(exam,expected[1],3,emptySet(),Random(73))
        val thematic=ExamResultPresentation(partial,true)
        check(!thematic.full&&partial.indices.map(thematic::number)==listOf(1,2,3))
        check(partial.indices.all{thematic.detailLabel(it)=="${it+1}. № ${partial[it].number}"})
        check(thematic.writtenReview(emptyList())==WrittenReview(emptyList(),emptyList(),false))
        check(thematic.writtenReview(listOf("Неожиданный")).let{it.malformed&&it.rows.isEmpty()&&it.unmatched==listOf("Неожиданный")})
        check(!ExamResultPresentation(variant,false).full)
        // The old objective count is still exact correct answers only; written data never contributes.
        val drafts=variant.mapIndexed{i,q->if(i%2==0)q.answer else ""}
        val before=variant.indices.count{variant[it].isCorrect(drafts[it])}
        check(before==(variant.size+1)/2 && shown.writtenReview(raw).rows.size==writing.size)
        println("RESULT PRESENTATION ${exam.label}: old positions ${(1..variant.size).first()}..${variant.size}; official ${expected.first()}..${expected.last()}; written old positions ${1..writing.size}; official $writing; objective count $before/${variant.size}; no auto-scored written answers")
    }
    println("RESULT PRESENTATION PASS: full variants, reversed order, thematic stable, blank/missing/extra written payloads never silently misassociated")
}

private fun checkPracticeProgress(){
    for(exam in ExamKind.entries){
        val topic=ExamBank.topics(exam).first().number
        val pool=ExamBank.pool(exam,topic)
        var stored=setOf("unrelated-existing")
        var saves=0
        fun save(items:List<ExamQuestion>){
            ExamProgress.recordCompleted(exam,"",items,{stored},{next->stored=next;saves++})
        }
        val first=ExamBank.practice(exam,topic,2,stored,Random(63))
        save(first)
        check(first.all{it.id in stored}&&saves==1)
        val second=ExamBank.practice(exam,topic,2,stored,Random(63))
        check(second.none{q->first.any{it.id==q.id}})
        save(second)
        check(saves==2&&stored==setOf("unrelated-existing")+(first+second).map{it.id})
        val before=stored
        save(emptyList())
        check(stored==before&&saves==2)
        stored=pool.map{it.id}.toSet()+"unrelated-existing"
        save(emptyList())
        check(stored.size==pool.size+1&&saves==2)
        save(listOf(pool.first()))
        check(stored==setOf("unrelated-existing",pool.first().id)&&saves==3)
        val other=ExamBank.topics(exam)[1].number
        val full=ExamBank.practice(exam,null,1,emptySet(),Random(3))
        val selected=full.filter{it.number in listOf(topic,other)}
        save(selected)
        check(selected.all{it.id in stored}&&"unrelated-existing" in stored&&saves==4)
    }
    val study="n-nn";val pool=ExamBank.studyPool(study)
    var stored=setOf("unrelated-existing")
    var saves=0
    fun save(items:List<ExamQuestion>){
        ExamProgress.recordCompleted(ExamKind.EGE,study,items,{stored},{next->stored=next;saves++})
    }
    val first=ExamBank.studyPractice(study,2,stored,Random(3));save(first)
    val second=ExamBank.studyPractice(study,2,stored,Random(3))
    check(second.none{q->first.any{it.id==q.id}});save(second)
    check(stored==setOf("unrelated-existing")+(first+second).map{it.id}&&saves==2)
    stored=pool.map{it.id}.toSet()+"unrelated-existing";save(emptyList())
    check(stored.size==pool.size+1&&saves==2)
    save(listOf(pool.first()));check(stored==setOf("unrelated-existing",pool.first().id)&&saves==3)
    println("PRACTICE PROGRESS PASS: EGE/OGE/study immediate next selection, two consecutive saves retain both disjoint batches and unrelated records, no-op blank finish, completed cycle reset, mixed numbered answers")
}
