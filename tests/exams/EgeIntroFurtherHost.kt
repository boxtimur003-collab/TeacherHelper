package ru.teacher.helper

import java.io.File
import kotlin.random.Random

/** Independently reviewed printed key order and actual source / prepared snapshot. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val reviewed=linkedMapOf(
        "thermal-touch" to listOf("поскольку","135","134"),
        "corridor-lights" to listOf("при","235","135"),
        "promise-time" to listOf("те","135","124"),
        "stairwell-echo" to listOf("себе","245","235")
    )
    val groups=ExamEgeIntroFurtherCorpus.groups
    check(groups.size==4&&ExamEgeIntroFurtherCorpus.questions.size==12)
    check(ExamBank.questions.size==3250&&ExamBank.questions.takeLast(12)==groups.flatten())
    check((1..3).all{ExamBank.pool(ExamKind.EGE,it).size==38})
    val oldHeads=ExamTextCorpus.headGroups()+ExamEgeIntroTextCorpus.groups+ExamEgeIntroExtendedCorpus.groups+ExamEgeIntroSupplementCorpus.groups
    check(oldHeads.size==34&&ExamTextCorpus.groups(ExamKind.EGE).first()==oldHeads+groups)
    val priorKeys=ExamBank.questions.take(3238).filter{it.exam==ExamKind.EGE&&it.number==1}.map{it.answer}.toSet()
    check(reviewed.values.map{it[0]}.distinct().size==4&&reviewed.values.none{it[0] in priorKeys})
    var masks=0
    for((i,group) in groups.withIndex()){
        val (slug,keys)=reviewed.entries.elementAt(i);val passage="head-v5-$slug"
        check(group.map{it.id}==(1..3).map{"$passage-$it"})
        check(group.map{it.number}==listOf(1,2,3)&&group.all{it.exam==ExamKind.EGE&&it.passageId==passage&&ExamBank.find(it.id)==it})
        check(group.map{it.answer}==keys){"$passage ${group.map{it.answer}} != $keys"}
        val body=group[0].prompt.substringAfter("\n\n");val marked=group[1].prompt.substringAfter("\n\n")
        check(body.length>200&&body.split("<...>").size==2&&group[2].prompt.substringAfter("\n\n")==body)
        check(marked.lowercase()==body.lowercase()&&Regex("[А-ЯЁ]{2,}").findAll(marked).count()==5)
        check(group.all{it.prompt.split("<...>").size==2&&"[[" !in it.prompt&&"]]" !in it.prompt})
        val q1=group[0];check(q1.options.isEmpty()&&!q1.multi&&!q1.ordered&&q1.alternatives.isEmpty())
        check(q1.isCorrect(keys[0])&&q1.isCorrect(" ${keys[0].uppercase()} ")&&!q1.isCorrect(keys[0]+"а"))
        for(q in group.drop(1)){
            check(q.multi&&!q.ordered&&q.options.size==5&&q.options.distinct().size==5&&q.note.lines().size==5)
            for(mask in 0 until 32){val answer=(1..5).filter{mask and (1 shl(it-1))!=0}.joinToString("")
                check(q.isCorrect(answer)==(answer==keys[q.number-1])){"${q.id}: $answer"};masks++}
            check(q.isCorrect(q.answer.reversed().toList().joinToString(", "))&&!q.isCorrect(q.answer+q.answer.last()))
        }
        val (paper,key)=ExamBank.worksheet(ExamKind.EGE,group,"Учебный текст",true)
        check(group.all{paper.contains(it.display())&&!paper.contains(it.note)})
        group.forEachIndexed{j,q->check(key.contains("${j+1}. ${keys[j]}\n${q.explanation()}"))}
    }
    val seen=oldHeads.flatten().map{it.id}.toMutableSet();val selected=mutableSetOf<String>()
    repeat(4){seed->
        val full=ExamBank.practice(ExamKind.EGE,null,1,seen,Random(seed+110))
        val head=full.filter{it.number in 1..3};check(head.none{it.id in seen}&&head.map{it.passageId}.distinct().size==1)
        check(head.first().passageId!!.startsWith("head-v5-"));selected+=head.first().passageId!!;seen+=head.map{it.id}
        check(ExamBank.isFullTest(ExamKind.EGE,full))
        check(ExamBank.writingTasks(ExamKind.EGE,full).single().sourceText==full.first{it.number==23}.prompt.substringAfter("\n\n"))
    }
    check(selected.size==4)
    val variants=ExamBank.variants(ExamKind.EGE,mapOf(1 to 1,2 to 1,3 to 1),30,Random(12))
    check(variants.size==30&&variants.all{it.map{q->q.number}==listOf(1,2,3)&&it.map{q->q.passageId}.distinct().size==1}&&variants.flatten().map{it.id}.distinct().size==90)
    println("EGE INTRO V5 PASS ($mode): 4 linked original passages, 12 reviewed keys, $masks scoring subsets, 4 new groups reachable, 30 unique variants, prior writing mapping preserved.")
}
