package ru.teacher.helper

import java.io.File

/** Exact editorial corrections in actual source and prepared snapshots. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val q52=ExamBank.find("grammar-ege-21-practice-52")!!
    val q54=ExamBank.find("grammar-ege-21-practice-54")!!
    val q57=ExamBank.find("grammar-ege-21-practice-57")!!
    check(q52.answer=="245"&&q52.options[3]=="Солнце поднялось над лесом, и на снегу заискрились мелкие кристаллы.")
    check(q54.answer=="135"&&q54.options[4]=="Растения, нежные и ещё слабые, нуждались в бережном уходе."&&q54.note.contains("Однородные согласованные определения после слова «растения» обособлены.")&&!q54.note.contains("Однородные распространённые"))
    check(q57.answer=="13"&&q57.options[2]=="Днём, ровно в двенадцать часов, началась демонстрация.")
    val questions=listOf(q52,q54,q57)
    val (paper,key)=ExamBank.worksheet(ExamKind.EGE,questions,"Пунктуационный анализ",true)
    questions.forEachIndexed{i,q->
        check(paper.contains("${i+1}. [№ 21] ${q.display()}"))
        check(key.contains("${i+1}. ${q.answer}\n${q.explanation()}"))
        check(!paper.contains(q.note))
        for(mask in 0 until (1 shl q.options.size)){
            val answer=(1..q.options.size).filter{mask and (1 shl(it-1))!=0}.joinToString("")
            check(q.isCorrect(answer)==(answer==q.answer))
        }
    }
    println("EGE21 EDITORIAL REVIEW PASS ($mode): 3 exact corrections, 128 answer subsets, worksheet and keys unchanged.")
}
