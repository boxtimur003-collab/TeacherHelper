package ru.teacher.helper

import java.io.File
import kotlin.random.Random

/** Independently reviewed editorial keys, source/prepared scoring parity and actual printed full variants. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val reviewed=linkedMapOf(
        "station-map" to listOf("135","245","125","24","указатель"),
        "clear-poster" to listOf("134","234","245","14","отзыв"),
        "rain-observation" to listOf("245","135","134","25","блокнотом"),
        "skating-rink" to listOf("134","345","235","24","пометку"),
        "voice-recording" to listOf("124","245","134","24","расшифровку"),
        "seed-exchange" to listOf("235","135","134","34","черенок")
    )
    val numbers=listOf(2,3,10,11,12)
    val groups=ExamOgeLinkedExtendedCorpus.groups
    check(groups.size==6&&ExamOgeLinkedExtendedCorpus.questions.size==30)
    check(ExamBank.questions.size>=3132&&ExamBank.questions.subList(3102,3132)==groups.flatten())
    check(numbers.all{ExamBank.pool(ExamKind.OGE,it).size==34})
    val registered=ExamTextCorpus.groups(ExamKind.OGE).single()
    check(registered.take(30)==ExamTextCorpus.stories(ExamKind.OGE)+ExamOgeLinkedTextCorpus.groups+groups+ExamOgeLinkedV4Corpus.groups)
    val bodies=mutableSetOf<String>(); var masks=0
    fun text(q:ExamQuestion)=q.prompt.substringAfter("\n\n")
    fun wordCount(t:String)=Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*").findAll(t).count()
    val oldExpositions=registered.take(18).map{ExamTextCorpus.writing(ExamKind.OGE,it).first().sourceText!!}.toSet()
    val oldBodies=registered.take(18).flatten().map(::text).toSet()
    for((i,group) in groups.withIndex()){
        val (slug,keys)=reviewed.entries.elementAt(i);val passage="oge-v3-$slug"
        check(group.map{it.id}==numbers.map{"$passage-$it"})
        check(group.map{it.number}==numbers&&group.all{it.exam==ExamKind.OGE&&it.passageId==passage&&ExamBank.find(it.id)==it})
        check(group.map{it.answer}==keys){"$passage keys=${group.map{it.answer}} expected=$keys"}
        val syntax=text(group[0]);val reading=text(group[2])
        check(syntax==text(group[1])&&reading==text(group[3])&&reading==text(group[4]))
        check(syntax.lines().size==5&&reading.lines().size==12&&syntax!=reading&&bodies.add(syntax)&&bodies.add(reading))
        check(syntax !in oldBodies&&reading !in oldBodies)
        check(syntax.lines().map{it.substringBefore(' ')}==(1..5).map{"($it)"})
        check(reading.lines().map{it.substringBefore(' ')}==(1..12).map{"($it)"})
        for((j,q) in group.dropLast(1).withIndex()){
            check(q.multi&&!q.ordered&&q.options.size==5&&q.options.distinct().size==5&&q.note.lines().size==5)
            check(q.note.lines().all{it.length>30})
            for(mask in 0 until 32){val answer=(1..5).filter{mask and (1 shl(it-1))!=0}.joinToString("")
                check(q.isCorrect(answer)==(answer==keys[j])){"${q.id}: $answer"};masks++}
            check(q.isCorrect(q.answer.reversed().toList().joinToString(", "))&&!q.isCorrect(q.answer+q.answer.last()))
        }
        check(group[3].options.all{it in reading.lines()})
        check(group[3].options.map{it.substringBefore(' ')}.distinct().size==5)
        val lex=group[4]
        check(lex.options.isEmpty()&&!lex.multi&&!lex.ordered&&lex.alternatives.isEmpty())
        check(lex.isCorrect(keys.last())&&lex.isCorrect(" ${keys.last().uppercase()} ")&&!lex.isCorrect(keys.last()+"а"))
        val writing=ExamTextCorpus.writing(ExamKind.OGE,group)
        check(writing.map{it.number}==listOf(1,13)&&writing[1].sourceText==reading)
        val exposition=writing[0].sourceText!!
        check(exposition!=syntax&&exposition!=reading&&exposition !in oldExpositions)
        check(exposition.split("\n\n").size==3&&wordCount(exposition)>=100&&bodies.add(exposition))
        check(writing[1].problem!!.isNotBlank()&&"два примера" in writing[1].prompt&&"поясните каждый" in writing[1].prompt&&"Сделайте вывод" in writing[1].prompt&&"70 слов" in writing[1].prompt)
        check("Попросите прочитать отдельный исходный текст дважды" in writing[0].prompt&&"70 слов" in writing[0].prompt)
        val (paper,key)=ExamBank.worksheet(ExamKind.OGE,group,"Учебный текст",true)
        check(group.all{paper.contains(it.display())&&!paper.contains(it.note)})
        group.forEachIndexed{j,q->check(key.contains("${j+1}. ${keys[j]}\n${q.explanation()}"))}
    }
    check(bodies.size==18)
    val variants=ExamBank.variants(ExamKind.OGE,numbers.associateWith{1},30,Random(12))
    check(variants.all{it.map{q->q.number}==numbers&&it.map{q->q.passageId}.distinct().size==1})
    check(variants.flatten().map{it.id}.distinct().size==150&&variants.map{it.first().passageId}.distinct().size==30)
    val prior=(registered.take(18).flatten()+ExamOgeLinkedV4Corpus.questions+ExamOgeLinkedV5Corpus.questions).map{it.id}.toMutableSet()
    val seen=mutableSetOf<String>()
    repeat(6){seed->
        val full=ExamBank.practice(ExamKind.OGE,null,1,prior,Random(seed))
        val linked=full.filter{it.number in numbers}
        check(linked.none{it.id in prior}&&linked.first().passageId!!.startsWith("oge-v3-"))
        check(linked.map{it.passageId}.distinct().size==1&&ExamBank.isFullTest(ExamKind.OGE,full))
        check(seen.add(linked.first().passageId!!));prior+=linked.map{it.id}
        val writing=ExamBank.writingTasks(ExamKind.OGE,full)
        check(writing.size==2&&writing[1].sourceText==text(linked[2])&&writing[0].sourceText!=writing[1].sourceText)
    }
    check(seen.size==6)
    val fullVariants=ExamBank.variants(ExamKind.OGE,ExamBank.topics(ExamKind.OGE).associate{it.number to 1},30,Random(3))
    check(fullVariants.map{v->v.first{it.number==10}.passageId}.distinct().size==30)
    for(full in fullVariants){
        check(ExamBank.isFullTest(ExamKind.OGE,full))
        val writing=ExamBank.writingTasks(ExamKind.OGE,full)
        check(writing.last().sourceText==text(full.first{it.number==10}))
        val (paper,key)=ExamBank.worksheet(ExamKind.OGE,full,"Полный вариант",true)
        check(paper.contains(writing.last().prompt)&&paper.contains(writing.last().sourceText!!))
        check(paper.contains("№13. "+writing.last().title)&&paper.contains("два примера")&&paper.contains("поясните каждый"))
        check(key.contains("№13. Проверяется учителем.")&&key.contains(writing.first().sourceText!!))
        if(full.first{it.number==10}.passageId!!.startsWith("oge-v3-")){
            check(!paper.contains(writing.first().sourceText!!))
            check(writing[0].sourceText!=writing[1].sourceText)
            check(full.all{paper.contains(it.display())})
            check(full.filter{it.number in numbers}.all{!paper.contains(it.note)})
            full.forEach{q->check("${q.number}. ${q.answer}" in key)}
        }
    }
    println("OGE LINKED EXTENDED PASS ($mode): 6 more bundles / 18 original texts, 30 editorial keys, $masks scoring subsets, exact citations and writing sources, all 30 linked sets and full printed variants.")
}
