package ru.teacher.helper

import java.io.File
import kotlin.random.Random

/** Separate editorial key from the unkeyed printed questions. Not computed from
 * corpus flags. Tests both source construction and the prepared bank. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val reviewed=linkedMapOf(
        "workshop-honesty" to listOf("135","24","135","25","признался"),
        "new-classmate" to listOf("145","13","245","14","альбом"),
        "family-photographs" to listOf("135","45","125","14","краеведческий"),
        "fair-relay" to listOf("13","245","234","25","пересчёта"),
        "quiet-support" to listOf("234","34","235","14","запиналась"),
        "lighthouse-model" to listOf("134","235","145","24","контакт")
    )
    val numbers=listOf(2,3,10,11,12)
    val groups=ExamOgeLinkedTextCorpus.groups
    check(groups.size==6&&ExamOgeLinkedTextCorpus.questions.size==30)
    check(ExamBank.questions.size>=3046&&ExamBank.questions.subList(3016,3046)==groups.flatten())
    check(numbers.all{ExamBank.pool(ExamKind.OGE,it).size==34})
    check(ExamTextCorpus.groups(ExamKind.OGE).single().size==34)
    check(ExamTextCorpus.groups(ExamKind.OGE).single().take(12)==ExamTextCorpus.stories(ExamKind.OGE))
    check(ExamTextCorpus.groups(ExamKind.OGE).single().subList(12,18)==groups)
    val bodies=mutableSetOf<String>();var masks=0
    fun text(q:ExamQuestion)=q.prompt.substringAfter("\n\n")
    fun wordCount(t:String)=Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*").findAll(t).count()
    for((i,group) in groups.withIndex()){
        val (slug,keys)=reviewed.entries.elementAt(i);val passage="oge-v2-$slug"
        check(group.map{it.id}==numbers.map{"$passage-$it"})
        check(group.map{it.number}==numbers&&group.all{it.exam==ExamKind.OGE&&it.passageId==passage&&ExamBank.find(it.id)==it})
        check(group.map{it.answer}==keys){"$passage ${group.map{it.answer}} != $keys"}
        val syntax=text(group[0]);val reading=text(group[2]);check(syntax==text(group[1])&&reading==text(group[3])&&reading==text(group[4]))
        check(syntax.lines().size==5&&reading.lines().size==12&&syntax!=reading&&bodies.add(syntax)&&bodies.add(reading))
        check(syntax.lines().map{it.substringBefore(' ')}==(1..5).map{"($it)"})
        check(reading.lines().map{it.substringBefore(' ')}==(1..12).map{"($it)"})
        for((j,q) in group.dropLast(1).withIndex()){
            check(q.multi&&!q.ordered&&q.options.size==5&&q.options.distinct().size==5&&q.note.lines().size==5)
            check(q.note.lines().all{it.length>30})
            // Exactly one of the 32 subsets is accepted by the actual scorer.
            for(mask in 0 until 32){val answer=(1..5).filter{mask and (1 shl(it-1))!=0}.joinToString("")
                check(q.isCorrect(answer)==(answer==keys[j])){"${q.id}: $answer"};masks++}
            check(q.isCorrect(q.answer.reversed().toList().joinToString(", "))&&!q.isCorrect(q.answer+q.answer.last()))
        }
        // Quoted literary options must be exact source sentences, never generated independently.
        check(group[3].options.all{it in reading.lines()})
        check(group[3].options.map{it.substringBefore(' ')}.distinct().size==5)
        val lex=group[4];check(lex.options.isEmpty()&&!lex.multi&&!lex.ordered&&lex.alternatives.isEmpty())
        check(lex.isCorrect(keys.last())&&lex.isCorrect(" ${keys.last().uppercase()} ")&&!lex.isCorrect(keys.last()+"а"))
        val writing=ExamTextCorpus.writing(ExamKind.OGE,group)
        check(writing.map{it.number}==listOf(1,13)&&writing[1].sourceText==reading)
        val exposition=writing[0].sourceText!!
        check(exposition!=syntax&&exposition!=reading&&exposition.split("\n\n").size==3&&wordCount(exposition)>=100&&bodies.add(exposition))
        check(writing[1].problem!!.isNotBlank()&&"два примера" in writing[1].prompt&&"поясните каждый" in writing[1].prompt&&"Сделайте вывод" in writing[1].prompt&&"70 слов" in writing[1].prompt)
        val (paper,key)=ExamBank.worksheet(ExamKind.OGE,group,"Учебный текст",true)
        check(group.all{paper.contains(it.display())&&!paper.contains(it.note)})
        group.forEachIndexed{j,q->check(key.contains("${j+1}. ${keys[j]}\n${q.explanation()}"))}
    }
    // Legacy OGE 13 source/problem and wording stay exact; task 1 now uses
    // twelve dedicated independent exposition sources, pinned by old passage ID.
    val legacy=ExamTextCorpus.stories(ExamKind.OGE)
    check(legacy.size==12)
    val legacyProblems=listOf(
        "Почему необходимо беречь память о труде предшественников?",
        "Должно ли соперничество мешать взаимопомощи?",
        "Как вдумчивое чтение помогает человеку?",
        "Почему важны терпение и внимательность в работе?",
        "Почему важно замечать незаметный труд других людей?",
        "Чем отличается осторожность от трусости?",
        "С чего начинается забота о людях?",
        "Почему при изучении прошлого необходима честность?",
        "Почему полезно признавать собственные ошибки?",
        "Как творчество помогает пережить разочарование?",
        "Зачем знать историю своей семьи?",
        "Как личная ответственность влияет на общий результат?"
    )
    val reviewedExpoDigests=listOf(
        "473314cd2ed2e97efc809e45151e2d915d29ef4c435ada9ad4911ceb3f4661aa",
        "4c91aabb9b3fe635db15ac3308fd97d3dc5203dc906e70a705fb02b669bfa403",
        "17d1680b1a802b91bec58d6da4e23e5e2a97087aaa5cd07f7c9cc1fb61e9afe5",
        "f13ab3174e8e3a18ae182a74997d11f9c80eb43b82dbedaa8a23a5af67398810",
        "695666659c7cfe1a3530c0948c6ef2803b7f5fe110ca8ce340cfaabac342de6e",
        "28051ce8e58034445007542507fb47cfe5370fa7593df980cbc73084cf3e11fd",
        "c30e20c744cec7ebfdc3ccc0876a3ebc095da489525b3905032f795c8c6aed50",
        "9fc3fa27153172c18badb2d8b3d0fcea69437250e82209b62a86874aa600f33f",
        "9bca47b60f0cecdfa7bd716b0cdb06d5005a6cf502d58249d99f332f150a548e",
        "3c54253fdeb0597413b57d7e97cdd595b9d587fd5efa732187ccddf03939c083",
        "a3a73f5cb77082f69c30778baed89ef15be2ee85e3f630f447bd3b11d2942a7c",
        "e33d1d876189722ae73503af180ae15d3c1309b180cfa9bbcd99e5956096b688"
    )
    val legacyExpositions=mutableSetOf<String>()
    val allRegistered=ExamTextCorpus.groups(ExamKind.OGE).single()
    val otherExpositions=allRegistered.drop(12).map{ExamTextCorpus.writing(ExamKind.OGE,it).first().sourceText!!}.toSet()
    val allReadingAndSyntax=allRegistered.flatten().map(::text).toSet()
    legacy.forEachIndexed{i,group->
        val reading=text(group.first{it.number==10});val formerExposition=reading.lines().joinToString(" "){it.substringAfter(") ")}
        val writing=ExamTextCorpus.writing(ExamKind.OGE,group);check(writing.map{it.number}==listOf(1,13))
        val exposition=checkNotNull(writing[0].sourceText)
        check(writing[0].title=="Сжатое изложение"&&exposition==ExamOgeLegacyExpositionCorpus.text("story-oge-$i"))
        val actualDigest=java.security.MessageDigest.getInstance("SHA-256").digest(exposition.toByteArray()).joinToString(""){"%02x".format(it)}
        check(actualDigest==reviewedExpoDigests[i]){"story-oge-$i exposition mapping changed"}
        check(exposition!=formerExposition&&exposition !in allReadingAndSyntax&&exposition !in otherExpositions&&legacyExpositions.add(exposition))
        check(exposition.split("\n\n").size==3&&wordCount(exposition) in 104..130)
        check(writing[0].prompt=="Прослушайте или попросите прочитать текст дважды. Напишите сжатое изложение не менее 70 слов.")

        check(writing[1].title=="Сочинение-рассуждение"&&writing[1].sourceText==reading&&writing[1].problem==legacyProblems[i])
        check(group.all{it.passageId=="story-oge-$i"})
        check(writing[1].prompt=="Ответьте на вопрос: ${writing[1].problem} Приведите два примера из прочитанного текста и поясните каждый пример, показав, как он подтверждает ваше рассуждение. Сделайте вывод. Объём — не менее 70 слов. Проверяет учитель.")
    }
    check(legacyExpositions.size==12&&ExamOgeLegacyExpositionCorpus.text("story-oge-12")==null&&ExamOgeLegacyExpositionCorpus.text("story-ege-0")==null)
    // EGE writing problem and source of every old main story remain identical.
    ExamTextCorpus.stories(ExamKind.EGE).forEachIndexed{i,group->
        val writing=ExamTextCorpus.writing(ExamKind.EGE,group).single()
        check(writing.number==27&&writing.problem==legacyProblems[i]&&writing.sourceText==text(group.first{it.number==23}))
    }
    // All 30 linked bundles, including both separate texts in new ones, are reachable.
    val bundlePapers=ExamBank.variants(ExamKind.OGE,numbers.associateWith{1},30,Random(12))
    check(bundlePapers.all{it.map{q->q.number}==numbers&&it.map{q->q.passageId}.distinct().size==1})
    check(bundlePapers.flatten().map{it.id}.distinct().size==150)
    check(bundlePapers.map{it.first().passageId}.distinct().size==30)
    val seen=(legacy.flatten()+ExamOgeLinkedExtendedCorpus.questions+ExamOgeLinkedV4Corpus.questions+ExamOgeLinkedV5Corpus.questions).map{it.id}.toMutableSet();val selected=mutableSetOf<String>()
    repeat(6){seed->
        val full=ExamBank.practice(ExamKind.OGE,null,1,seen,Random(seed));val group=full.filter{it.number in numbers}
        check(group.none{it.id in seen}&&group.map{it.passageId}.distinct().size==1&&group.first().passageId!!.startsWith("oge-v2-"))
        selected+=group.first().passageId!!;seen+=group.map{it.id}
        check(ExamBank.isFullTest(ExamKind.OGE,full));val w=ExamBank.writingTasks(ExamKind.OGE,full)
        check(w.size==2&&w[1].sourceText==text(group[2])&&w[0].sourceText!=w[1].sourceText)
    }
    check(selected.size==6)
    val fullVariants=ExamBank.variants(ExamKind.OGE,ExamBank.topics(ExamKind.OGE).associate{it.number to 1},30,Random(3))
    for(full in fullVariants){
        check(ExamBank.isFullTest(ExamKind.OGE,full))
        val writing=ExamBank.writingTasks(ExamKind.OGE,full)
        check(writing.last().sourceText==text(full.first{it.number==10}))
        val (paper,key)=ExamBank.worksheet(ExamKind.OGE,full,"Полный вариант",true)
        check(paper.contains(writing.last().prompt)&&paper.contains(writing.last().sourceText!!))
        check(paper.contains("№13. "+writing.last().title)&&paper.contains("два примера")&&paper.contains("поясните каждый"))
        val exposition=writing.first().sourceText!!
        check(key.contains("№1. Проверяется учителем.\n"+exposition)&&key.contains("№13. Проверяется учителем."))
        check(exposition !in paper&&exposition.split("\n\n").none{it in paper})
        check(paper.indexOf("№1. ") in 0 until paper.indexOf("2. [№ 2]")&&
            paper.indexOf("12. [№ 12]") in 0 until paper.indexOf("№13. "))
        full.forEach{q->check("${q.number}. [№ ${q.number}]" in paper&&
            key.lines().any{line->line.startsWith("${q.number}. ${q.answer}")})}
    }
    val ege=ExamBank.practice(ExamKind.EGE,null,1,emptySet(),Random(3));check(ExamBank.isFullTest(ExamKind.EGE,ege)&&ExamBank.writingTasks(ExamKind.EGE,ege).single().sourceText==text(ege.first{it.number==23}))
    println("OGE LINKED PASS ($mode): 6 bundles / 18 original texts, 30 editorial keys, $masks scoring subsets, exact citations and writing sources, 30 non-repeating linked sets, 12 original independent exposition mappings and unchanged legacy task 13 source/problem.")
}
