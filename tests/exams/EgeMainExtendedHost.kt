package ru.teacher.helper

import java.io.File
import kotlin.random.Random

/** Independently resolved final paper keys and the matching writing problems. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val reviewed=linkedMapOf(
        "news-check" to listOf("145","135","правдоподобными","11"),
        "help-with-choice" to listOf("234","235","набор","12"),
        "tram-history" to listOf("124","134","смене","11"),
        "quiet-rehearsal" to listOf("245","145","ансамбль","12"),
        "shared-water" to listOf("135","235","отметок","12"),
        "lost-route" to listOf("124","125","авторитета","11"),
        "festival-poster" to listOf("235","134","пробном","12"),
        "unseen-shift" to listOf("135","235","записавшихся","12")
    )
    val problems=listOf(
        "Почему необходимо проверять достоверность сведений перед их распространением?",
        "Чем уважительная помощь отличается от навязывания человеку своих решений?",
        "Как внимание к повседневному труду людей помогает понять историю места?",
        "Как внимание к другим участникам помогает совместному творчеству?",
        "Почему при совместном использовании ресурсов важно согласовывать действия?",
        "Почему человеку иногда необходимо признавать, что он не знает правильного решения?",
        "Почему в творчестве полезно учитывать назначение создаваемой вещи?",
        "Почему при оценке общего труда важно замечать подготовительную работу?"
    )
    val numbers=(23..26).toList()
    val groups=ExamEgeMainExtendedCorpus.groups
    check(groups.size==8&&ExamEgeMainExtendedCorpus.questions.size==32)
    check(ExamBank.questions.size>=3102&&ExamBank.questions.subList(3070,3102)==groups.flatten())
    check(numbers.all{ExamBank.pool(ExamKind.EGE,it).size==34})
    val legacy=ExamTextCorpus.stories(ExamKind.EGE)
    check(legacy.size==12&&ExamTextCorpus.groups(ExamKind.EGE)[1].take(26)==legacy+ExamEgeMainTextCorpus.groups+groups)
    val bodies=mutableSetOf<String>();var masks=0
    fun text(q:ExamQuestion)=q.prompt.substringAfter("\n\n")
    for((i,group) in groups.withIndex()){
        val (slug,keys)=reviewed.entries.elementAt(i);val passage="ege-main-v3-$slug"
        check(group.map{it.id}==numbers.map{"$passage-$it"})
        check(group.map{it.number}==numbers&&group.all{it.exam==ExamKind.EGE&&it.passageId==passage&&ExamBank.find(it.id)==it})
        check(group.map{it.answer}==keys){"$passage ${group.map{it.answer}} != $keys"}
        val body=text(group[0]);check(group.all{text(it)==body}&&bodies.add(body))
        check(body.lines().size==15&&body.lines().map{it.substringBefore(' ')}==(1..15).map{"($it)"})
        check(Regex("[А-Яа-яЁё]+").findAll(body).count()>=180)
        for((j,q) in group.take(2).withIndex()){
            check(q.multi&&!q.ordered&&q.options.size==5&&q.options.distinct().size==5&&q.note.lines().size==5)
            check(q.note.lines().all{it.length>30})
            for(mask in 0 until 32){
                val answer=(1..5).filter{mask and (1 shl(it-1))!=0}.joinToString("")
                check(q.isCorrect(answer)==(answer==keys[j])){"${q.id}: $answer"};masks++
            }
            check(q.isCorrect(q.answer.reversed().toList().joinToString(", "))&&!q.isCorrect(q.answer+q.answer.last()))
        }
        val lex=group[2];val link=group[3]
        check(listOf(lex,link).all{it.options.isEmpty()&&!it.multi&&!it.ordered&&it.alternatives.isEmpty()})
        check(lex.isCorrect(keys[2])&&lex.isCorrect(" ${keys[2].uppercase()} ")&&!lex.isCorrect(keys[2]+"а"))
        val lexSentence=Regex("Из предложения (\\d+)").find(lex.prompt)!!.groupValues[1].toInt()
        check(Regex("[А-Яа-яЁё]+").findAll(body.lines()[lexSentence-1]).map{it.value.lowercase()}.count{it==lex.answer}==1)
        for(n in 1..15)check(link.isCorrect(n.toString())==(n.toString()==keys[3]))
        check(!link.isCorrect("0")&&!link.isCorrect("16")&&!link.isCorrect(keys[3]+", 2"))
        val range=Regex("Среди предложений (\\d+)–(\\d+)").find(link.prompt)!!.groupValues
        check(link.answer.toInt() in (range[1].toInt()+1)..range[2].toInt())
        // FIPI №26: exact repeated forms, differing word forms, and distinct
        // grammatical/lexical linking means, all in immediately adjacent sentences.
        when(slug){
            "news-check" -> check("формулировка" in body.lines()[9]&&"Но формулировка" in body.lines()[10])
            "tram-history" -> {
                check("запись" in body.lines()[9]&&"этой записи" in body.lines()[10])
                check(group[0].options[0].contains("не интересуясь его назначением"))
                check(group[0].options[1]=="Рассказчик задержался у стенда и увидел снимок рабочих возле знакомого кирпичного здания.")
                check(group[0].options[3]=="В библиотеке рассказчику помогли найти опубликованные воспоминания бывшего сотрудника трамвайного парка.")
            }
            "shared-water" -> {
                check("график" in body.lines()[10]&&"графиком" in body.lines()[11])
                // Sentence 9 also uses «поливом», following «поливе» in 8.
                // Keep it outside the explicit search range, without changing the source text.
                check(range[1]=="11"&&range[2]=="13")
                check("поливе" in body.lines()[7]&&"поливом" in body.lines()[8])
            }
            "lost-route" -> check("Работник" in body.lines()[9]&&"И он" in body.lines()[10])
            "festival-poster" -> {
                check("рисунки" in body.lines()[10]&&"Например, рисунки" in body.lines()[11])
                check(group[0].options[4]=="Во время встречи люди легко находили вход.")
            }
            "unseen-shift" -> check("учётом" in body.lines()[10]&&"Учётная" in body.lines()[11])
        }
        val writing=ExamTextCorpus.writing(ExamKind.EGE,group).single()
        check(writing.number==27&&writing.sourceText==body&&writing.problem==problems[i])
        check("позицию автора" in writing.prompt&&"двумя примерами" in writing.prompt&&"смысловую связь" in writing.prompt&&"150 слов" in writing.prompt)
        val (paper,key)=ExamBank.worksheet(ExamKind.EGE,group,"Связанный текст",true)
        check(group.all{paper.contains(it.display())&&!paper.contains(it.note)})
        group.forEachIndexed{j,q->check(key.contains("${j+1}. ${keys[j]}\n${q.explanation()}"))}
    }
    check(ExamEgeMainExtendedCorpus.writing("story-ege-0")==null&&ExamEgeMainExtendedCorpus.writing("ege-main-v2-clock-repair")==null&&ExamEgeMainExtendedCorpus.writing("oge-v2-workshop-honesty")==null)
    // Legacy writing source and task wording are strictly unchanged.
    legacy.forEachIndexed{i,group->
        val w=ExamTextCorpus.writing(ExamKind.EGE,group).single()
        check(group.all{it.passageId=="story-ege-$i"}&&w.number==27&&w.sourceText==text(group.first()))
        check(w.prompt=="Напишите сочинение-рассуждение о проблеме: ${w.problem}\n"+
            "Сформулируйте позицию автора, прокомментируйте её двумя примерами из текста, поясните каждый и смысловую связь. "+
            "Выразите и обоснуйте своё отношение с опорой на читательский, историко-культурный или жизненный опыт. "+
            "Объём — не менее 150 слов. Сочинение проверяет учитель.")
    }
    val bundlePapers=ExamBank.variants(ExamKind.EGE,numbers.associateWith{1},26,Random(12))
    check(bundlePapers.all{it.map{q->q.number}==numbers&&it.map{q->q.passageId}.distinct().size==1})
    check(bundlePapers.flatten().map{it.id}.distinct().size==104)
    check(bundlePapers.map{it.first().passageId}.distinct().size==26)
    val seen=(legacy.flatten()+ExamEgeMainTextCorpus.groups.flatten()+ExamEgeMainSupplementCorpus.questions+ExamEgeMainFurtherCorpus.questions).map{it.id}.toMutableSet();val selected=mutableSetOf<String>()
    repeat(8){seed->
        val full=ExamBank.practice(ExamKind.EGE,null,1,seen,Random(seed))
        val group=full.filter{it.number in numbers}
        check(group.none{it.id in seen}&&group.map{it.passageId}.distinct().size==1&&group.first().passageId!!.startsWith("ege-main-v3-"))
        selected+=group.first().passageId!!;seen+=group.map{it.id}
        check(ExamBank.isFullTest(ExamKind.EGE,full));val w=ExamBank.writingTasks(ExamKind.EGE,full).single()
        check(w.number==27&&w.sourceText==text(group.first())&&w.problem==problems[groups.indexOf(group)])
        val (paper,key)=ExamBank.worksheet(ExamKind.EGE,full,"Полный вариант",true)
        check(paper.contains(w.prompt)&&paper.contains(w.sourceText!!)&&paper.contains("№27. "+w.title)&&!paper.contains(group[0].note))
        check(key.contains("№27. Проверяется учителем."))
    }
    check(selected.size==8)
    val fullVariants=ExamBank.variants(ExamKind.EGE,ExamBank.topics(ExamKind.EGE).associate{it.number to 1},26,Random(3))
    check(fullVariants.map{v->v.first{it.number==23}.passageId}.distinct().size==26)
    for(full in fullVariants){check(ExamBank.isFullTest(ExamKind.EGE,full));check(ExamBank.writingTasks(ExamKind.EGE,full).single().sourceText==text(full.first{it.number==23}))}
    val oge=ExamBank.practice(ExamKind.OGE,null,1,emptySet(),Random(3))
    check(ExamBank.isFullTest(ExamKind.OGE,oge)&&ExamBank.writingTasks(ExamKind.OGE,oge).size==2)
    check(ExamBank.writingTasks(ExamKind.OGE,oge).last().sourceText==text(oge.first{it.number==10}))
    println("EGE MAIN V3 PASS ($mode): 8 linked original 15-sentence passages, 32 independent keys, $masks scoring subsets, 26 non-repeating linked sets, 8 new exact essay mappings and full paper checks; legacy EGE/OGE preserved.")
}
