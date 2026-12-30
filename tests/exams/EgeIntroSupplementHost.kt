package ru.teacher.helper

import java.io.File
import kotlin.random.Random

/** Editorial keys from independently re-solving each printed passage (not derived
 * from the yes/no flags in the corpus); exercises the actual source and prepared bank. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val reviewed=linkedMapOf(
        "data-compression" to listOf("либо","145","135"),
        "lost-property" to listOf("то","235","245"),
        "bus-quiet" to listOf("хотя","345","124"),
        "cat-at-window" to listOf("своему","134","145"),
        "friends-workshop" to listOf("чьей","135","235"),
        "service-letter" to listOf("ли","245","134"),
        "equipment-return" to listOf("согласно","2345","235"),
        "paper-drying" to listOf("чем","135","134")
    )
    val groups=ExamEgeIntroSupplementCorpus.groups
    check(groups.size==8&&ExamEgeIntroSupplementCorpus.questions.size==24)
    val appended=groups.flatten()
    check(ExamBank.questions.size>=3156&&ExamBank.questions.subList(3132,3156)==appended)
    check((1..3).all{ExamBank.pool(ExamKind.EGE,it).size==38})
    val oldHeads=ExamTextCorpus.headGroups().flatten().map{it.id}.toSet()
    check(oldHeads.size==36&&oldHeads.all{ExamBank.find(it)!=null})
    check(ExamTextCorpus.groups(ExamKind.EGE).first().take(34)==ExamTextCorpus.headGroups()+ExamEgeIntroTextCorpus.groups+ExamEgeIntroExtendedCorpus.groups+groups)
    check(ExamTextCorpus.groups(ExamKind.EGE)[1]==ExamTextCorpus.stories(ExamKind.EGE)+ExamEgeMainTextCorpus.groups+ExamEgeMainExtendedCorpus.groups+ExamEgeMainSupplementCorpus.groups+ExamEgeMainFurtherCorpus.groups&&ExamTextCorpus.stories(ExamKind.OGE).size==12&&ExamTextCorpus.groups(ExamKind.OGE).single().take(12)==ExamTextCorpus.stories(ExamKind.OGE))
    val previousKeys=ExamBank.questions.take(3132).filter{it.exam==ExamKind.EGE&&it.number==1}.map{it.answer}.toSet()
    check(reviewed.values.map{it[0]}.distinct().size==8&&reviewed.values.none{it[0] in previousKeys})
    val bodies=mutableSetOf<String>()
    var masks=0
    for((i,group) in groups.withIndex()){
        val (slug,keys)=reviewed.entries.elementAt(i)
        val passage="head-v4-$slug"
        check(group.map{it.id}==(1..3).map{"$passage-$it"})
        check(group.map{it.number}==listOf(1,2,3)&&group.all{it.exam==ExamKind.EGE&&it.passageId==passage&&ExamBank.find(it.id)==it})
        check(group.map{it.answer}==keys){"$passage ${group.map{it.answer}} != $keys"}
        val body=group[0].prompt.substringAfter("\n\n")
        check(body.length>200&&body.split("<...>").size==2&&bodies.add(body.lowercase()))
        check(group[2].prompt.substringAfter("\n\n")==body)
        val marked=group[1].prompt.substringAfter("\n\n")
        check(marked.lowercase()==body.lowercase())
        check(Regex("[А-ЯЁ]{2,}").findAll(marked).count()==5)
        check(group.all{it.prompt.split("<...>").size==2&&"[[" !in it.prompt&&"]]" !in it.prompt})
        val first=group[0];check(first.options.isEmpty()&&!first.multi&&!first.ordered&&first.alternatives.isEmpty())
        check(first.isCorrect(keys[0])&&first.isCorrect(" ${keys[0].uppercase()} ")&&!first.isCorrect(keys[0]+"а"))
        for(q in group.drop(1)){
            check(q.multi&&!q.ordered&&q.options.size==5&&q.options.distinct().size==5&&q.note.lines().size==5)
            check(q.note.lines().all{it.length>30})
            // Exactly one subset accepted, with all other subsets rejected by real solver.
            for(mask in 0 until 32){val answer=(1..5).filter{mask and (1 shl(it-1))!=0}.joinToString("")
                check(q.isCorrect(answer)==(answer==keys[q.number-1])){"${q.id}: $answer"};masks++}
            check(q.isCorrect(q.answer.reversed().toList().joinToString(", "))&&!q.isCorrect(q.answer+q.answer.last()))
        }
        val (paper,key)=ExamBank.worksheet(ExamKind.EGE,group,"Учебный текст",true)
        check(group.all{paper.contains(it.display())&&!paper.contains(it.note)})
        group.forEachIndexed{j,q->check(key.contains("${j+1}. ${keys[j]}\n${q.explanation()}"))}
    }
    // New linked groups appear in actual non-repeating selection, rather than only single-topic pool.
    val headPapers=ExamBank.variants(ExamKind.EGE,mapOf(1 to 1,2 to 1,3 to 1),30,Random(12))
    check(headPapers.all{it.map{q->q.number}==listOf(1,2,3)&&it.map{q->q.passageId}.distinct().size==1})
    check(headPapers.flatMap{it}.map{it.id}.distinct().size==90)
    check(headPapers.flatMap{it}.map{it.passageId}.toSet().size==30)
    // The product deliberately caps batch export at 30; prove the complete 38-group pool through repeated full practice.
    val allSeen=mutableSetOf<String>();val allGroups=mutableSetOf<String>()
    repeat(38){seed->
        val v=ExamBank.practice(ExamKind.EGE,null,1,allSeen,Random(100+seed))
        val h=v.filter{it.number in 1..3}
        check(h.none{it.id in allSeen}&&h.map{it.passageId}.distinct().size==1)
        allSeen+=h.map{it.id};allGroups+=h.first().passageId!!
    }
    check(allGroups.size==38&&allSeen.size==114)
    val seen=(oldHeads+ExamEgeIntroTextCorpus.groups.flatten().map{it.id}+ExamEgeIntroExtendedCorpus.groups.flatten().map{it.id}+ExamEgeIntroFurtherCorpus.groups.flatten().map{it.id}).toMutableSet();val selected=mutableSetOf<String>()
    repeat(8){seed->
        val full=ExamBank.practice(ExamKind.EGE,null,1,seen,Random(seed))
        val head=full.filter{it.number in 1..3};check(head.none{it.id in seen})
        check(head.map{it.passageId}.distinct().size==1&&head.first().passageId!!.startsWith("head-v4-"))
        selected+=head.first().passageId!!;seen+=head.map{it.id}
        check(ExamBank.isFullTest(ExamKind.EGE,full))
        val story=full.first{it.number==23};check(ExamBank.writingTasks(ExamKind.EGE,full).single().sourceText==story.prompt.substringAfter("\n\n"))
    }
    check(selected.size==8)
    val fullVariants=ExamBank.variants(ExamKind.EGE,ExamBank.topics(ExamKind.EGE).associate{it.number to 1},30,Random(3))
    for(full in fullVariants){check(ExamBank.isFullTest(ExamKind.EGE,full));check(ExamBank.writingTasks(ExamKind.EGE,full).single().sourceText==full.first{it.number==23}.prompt.substringAfter("\n\n"))}
    val oge=ExamBank.practice(ExamKind.OGE,null,1,emptySet(),Random(3))
    check(ExamBank.isFullTest(ExamKind.OGE,oge)&&ExamBank.writingTasks(ExamKind.OGE,oge).size==2)
    check(ExamBank.writingTasks(ExamKind.OGE,oge).last().sourceText==oge.first{it.number==10}.prompt.substringAfter("\n\n"))
    println("EGE INTRO V4 PASS ($mode): 8 distinct linked passages, 24 editorial keys, $masks scoring subsets, 30 unique batch variants (product cap), all 38 full-practice groups reachable, original EGE/OGE writing mapping preserved.")
}
