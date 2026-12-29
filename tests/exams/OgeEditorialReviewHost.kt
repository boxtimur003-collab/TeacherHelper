package ru.teacher.helper

import java.io.File

/** Exact review corrections must be present in both source and prepared modes. */
fun main(args:Array<String>){
    require(args.size<=1)
    if(args.isNotEmpty())check(ExamBank.installPrepared(File(args[0]).inputStream().use(ExamSnapshot::read)))
    val mode=if(args.isEmpty())"source" else "prepared"
    val station2=ExamBank.find("oge-v3-station-map-2")!!
    val station3=ExamBank.find("oge-v3-station-map-3")!!
    check(station2.answer=="135"&&station3.answer=="245")
    check(station2.prompt.substringAfter("\n\n")==station3.prompt.substringAfter("\n\n"))
    check(station2.prompt.contains("(5) О новых маршрутах сообщили по радио."))
    check(!station2.prompt.contains("К вечеру работу закончили."))
    check(station2.options[4]=="сообщили (предложение 5)"&&station2.note.contains("Деятель не назван; главный член — сообщили."))
    check(station3.options[4]=="Предложение 5 односоставное неопределённо-личное.")
    val quiet=ExamBank.find("oge-v2-quiet-support-2")!!
    check(quiet.answer=="234"&&quiet.note.contains("безличного глагола «хотелось» и инфинитива «дождаться»")&&!quiet.note.contains("модальное слово"))
    val classmate=ExamBank.find("oge-v2-new-classmate-10")!!
    check(classmate.answer=="245"&&classmate.options[1]=="Артём рассказал, что раньше посещал художественный кружок.")
    val poster=ExamBank.find("oge-v3-clear-poster-10")!!
    check(poster.answer=="245"&&poster.options[1]=="Девочка из младшего класса не смогла прочитать издали мелкие надписи.")
    val rain=ExamBank.find("oge-v3-rain-observation-10")!!
    check(rain.answer=="134"&&rain.options[0]=="Рассказчик заметил, что одна лужа исчезала быстрее других.")
    val skating=ExamBank.find("oge-v3-skating-rink-10")!!
    check(skating.answer=="235"&&skating.note.contains("В тексте не говорится о совместных тренировках летом"))
    println("OGE EDITORIAL REVIEW PASS ($mode): all seven exact corrections, shared syntax body, old keys unchanged.")
}
