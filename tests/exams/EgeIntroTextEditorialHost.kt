package ru.teacher.helper

import java.io.File

/** Exact wording and keys checked through actual ExamBank in both modes. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val map=ExamBank.find("head-v2-map-scale-1")!!
    val club=ExamBank.find("head-v2-library-club-1")!!
    val exhibition=ExamBank.find("head-v2-exhibition-registration-3")!!
    val station=ExamBank.find("head-v2-station-morning-3")!!
    check(map.answer=="а"&&map.prompt.startsWith("Подберите однобуквенный противительный союз")&&map.isCorrect("а")&&!map.isCorrect("но"))
    check(club.answer=="же"&&club.prompt.startsWith("Подберите усилительную частицу из двух букв, оканчивающуюся на е")&&club.isCorrect("же")&&!club.isCorrect("всё-таки")&&!club.isCorrect("это"))
    check(exhibition.answer=="235"&&exhibition.options[4]=="Точное указание календарного срока устанавливает единую границу подачи заявок для всех групп.")
    check(station.answer=="235"&&station.options[1]=="Выражение «вокзал казался ещё сонным» придаёт неодушевлённому объекту черты живого, а «поползли длинные полосы света» образно передаёт перемещение света.")
    check(station.note.contains("Олицетворение вокзала и образное описание движения света создают художественную образность.")&&!station.note.contains("Эти олицетворения"))
    val qs=listOf(map,club,exhibition,station)
    val (paper,key)=ExamBank.worksheet(ExamKind.EGE,qs,"Редакционная проверка",true)
    qs.forEachIndexed{i,q->
        check(paper.contains("${i+1}. [№ ${q.number}] ${q.display()}")&&!paper.contains(q.note))
        check(key.contains("${i+1}. ${q.answer}\n${q.explanation()}"))
        if(q.multi)for(mask in 0 until 32){
            val a=(1..5).filter{mask and (1 shl(it-1))!=0}.joinToString("")
            check(q.isCorrect(a)==(a==q.answer))
        }
    }
    println("EGE INTRO TEXT EDITORIAL PASS ($mode): four exact corrections, all keys unchanged, 64 scoring subsets and independent worksheet.")
}
