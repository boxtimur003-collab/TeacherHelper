package ru.teacher.helper

import java.io.File
import kotlin.random.Random

/** Independently resolved final paper keys and the matching writing problems. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val reviewed=linkedMapOf(
        "clock-repair" to listOf("135","134","приспособили","11"),
        "tactile-exhibition" to listOf("235","245","демонстрацию","13"),
        "river-observations" to listOf("124","135","гладь","12"),
        "debate-listening" to listOf("245","125","довод","11"),
        "credit-for-idea" to listOf("145","134","машинально","12"),
        "learning-pottery" to listOf("134","135","отмахнуться","11")
    )
    val problems=listOf(
        "Почему важно прислушиваться к опыту других людей?",
        "Почему важно учитывать опыт людей, которые воспринимают мир иначе?",
        "Что помогает человеку глубже понимать окружающую природу?",
        "Как умение слышать собеседника помогает разрешать разногласия?",
        "Почему в совместной работе важно признавать вклад другого человека?",
        "Почему овладение мастерством требует терпеливой работы над основами?"
    )
    val numbers=(23..26).toList()
    val groups=ExamEgeMainTextCorpus.groups
    check(groups.size==6&&ExamEgeMainTextCorpus.questions.size==24)
    check(ExamBank.questions.size>=3070&&ExamBank.questions.subList(3046,3070)==groups.flatten())
    check(numbers.all{ExamBank.pool(ExamKind.EGE,it).size>=18})
    val legacy=ExamTextCorpus.stories(ExamKind.EGE)
    check(legacy.size==12&&ExamTextCorpus.groups(ExamKind.EGE)[1].take(18)==legacy+groups)
    val bodies=mutableSetOf<String>();var masks=0
    fun text(q:ExamQuestion)=q.prompt.substringAfter("\n\n")
    for((i,group) in groups.withIndex()){
        val (slug,keys)=reviewed.entries.elementAt(i);val passage="ege-main-v2-$slug"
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
        // Explicit FIPI №26 form distinction: #3 different forms; #6 exact repeated form.
        if(slug=="river-observations")check("книжку" in body.lines()[10]&&"книжка" in body.lines()[11]&&"форм одного" in link.prompt)
        if(slug=="learning-pottery")check("миска" in body.lines()[9]&&"миска" in body.lines()[10]&&"лексического повтора" in link.prompt)
        val writing=ExamTextCorpus.writing(ExamKind.EGE,group).single()
        check(writing.number==27&&writing.sourceText==body&&writing.problem==problems[i])
        check("позицию автора" in writing.prompt&&"двумя примерами" in writing.prompt&&"смысловую связь" in writing.prompt&&"150 слов" in writing.prompt)
        val (paper,key)=ExamBank.worksheet(ExamKind.EGE,group,"Связанный текст",true)
        check(group.all{paper.contains(it.display())&&!paper.contains(it.note)})
        group.forEachIndexed{j,q->check(key.contains("${j+1}. ${keys[j]}\n${q.explanation()}"))}
    }
    check(ExamEgeMainTextCorpus.writing("story-ege-0")==null&&ExamEgeMainTextCorpus.writing("oge-v2-workshop-honesty")==null)
    // Legacy writing source and task wording are strictly unchanged.
    legacy.forEachIndexed{i,group->
        val w=ExamTextCorpus.writing(ExamKind.EGE,group).single()
        check(group.all{it.passageId=="story-ege-$i"}&&w.number==27&&w.sourceText==text(group.first()))
        check(w.prompt=="Напишите сочинение-рассуждение о проблеме: ${w.problem}\n"+
            "Сформулируйте позицию автора, прокомментируйте её двумя примерами из текста, поясните каждый и смысловую связь. "+
            "Выразите и обоснуйте своё отношение с опорой на читательский, историко-культурный или жизненный опыт. "+
            "Объём — не менее 150 слов. Сочинение проверяет учитель.")
    }
    val bundlePapers=ExamBank.variants(ExamKind.EGE,numbers.associateWith{1},18,Random(12))
    check(bundlePapers.all{it.map{q->q.number}==numbers&&it.map{q->q.passageId}.distinct().size==1})
    check(bundlePapers.flatten().map{it.id}.distinct().size==72)
    check(bundlePapers.map{it.first().passageId}.distinct().size==18)
    val seen=(legacy.flatten()+ExamEgeMainExtendedCorpus.groups.flatten()+ExamEgeMainSupplementCorpus.questions+ExamEgeMainFurtherCorpus.questions).map{it.id}.toMutableSet();val selected=mutableSetOf<String>()
    repeat(6){seed->
        val full=ExamBank.practice(ExamKind.EGE,null,1,seen,Random(seed))
        val group=full.filter{it.number in numbers}
        check(group.none{it.id in seen}&&group.map{it.passageId}.distinct().size==1&&group.first().passageId!!.startsWith("ege-main-v2-"))
        selected+=group.first().passageId!!;seen+=group.map{it.id}
        check(ExamBank.isFullTest(ExamKind.EGE,full));val w=ExamBank.writingTasks(ExamKind.EGE,full).single()
        check(w.number==27&&w.sourceText==text(group.first())&&w.problem==problems[groups.indexOf(group)])
        val (paper,key)=ExamBank.worksheet(ExamKind.EGE,full,"Полный вариант",true)
        check(paper.contains(w.prompt)&&paper.contains(w.sourceText!!)&&paper.contains("№27. "+w.title)&&!paper.contains(group[0].note))
        check(key.contains("№27. Проверяется учителем."))
    }
    check(selected.size==6)
    val fullVariants=ExamBank.variants(ExamKind.EGE,ExamBank.topics(ExamKind.EGE).associate{it.number to 1},18,Random(3))
    check(fullVariants.map{v->v.first{it.number==23}.passageId}.distinct().size==18)
    for(full in fullVariants){check(ExamBank.isFullTest(ExamKind.EGE,full));check(ExamBank.writingTasks(ExamKind.EGE,full).single().sourceText==text(full.first{it.number==23}))}
    val oge=ExamBank.practice(ExamKind.OGE,null,1,emptySet(),Random(3))
    check(ExamBank.isFullTest(ExamKind.OGE,oge)&&ExamBank.writingTasks(ExamKind.OGE,oge).size==2)
    check(ExamBank.writingTasks(ExamKind.OGE,oge).last().sourceText==text(oge.first{it.number==10}))
    println("EGE MAIN PASS ($mode): 6 linked original 15-sentence passages, 24 independent keys, $masks scoring subsets, 18 non-repeating linked sets, 6 new exact essay mappings and full paper checks; legacy EGE/OGE preserved.")
}
