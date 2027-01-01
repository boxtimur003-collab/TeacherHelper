package ru.teacher.helper
import android.content.Context
import java.io.File

// Host Android asset stub + the exact production dictionary, not a stand-in word list.
fun main(args:Array<String>){
    require(args.size >= 2)
    Dict.init(Context(File(args[1]),File(args[0])))
    check(Dict.ready)
    val cases = listOf(
        "4а) Проверьте запятые." to "4а) Проверьте запятые.",
        "3а) Найдите основу." to "3а) Найдите основу.",
        "6а. Запишите ответ." to "6а. Запишите ответ.",
        "4А) Проверьте текст." to "4А) Проверьте текст.",
        "   3а. Тема\n\t4а) Ответ" to "3а. Тема\n\t4а) Ответ",
        "1) Ответ\n4а)" to "1) Ответ\n4а)",
        "1) пр..бежать  з_мля  10" to "1) пр..бежать  з_мля  10",
        "4ай — напиток." to "чай — напиток.",
        "Слово: сл0во, в0да." to "Слово: слово, вода.",
        "слoво" to "слово",
        "русско-\nанглийский" to "русско-\nанглийский",
        "ABC 123 12а)\n12б) Ответ." to "ABC 123 12а)\n12б) Ответ."
    )
    var failed=0
    for ((input, expected) in cases) {
        val actual=OcrFix.clean(input)
        if(actual!=expected){failed++; println("FAIL: $input => $actual; expected $expected")}
        else println("PASS: $input => $actual")
    }
    for (name in args.drop(2)) {
        val text=File(name).readText()
        val rawLabelLines=text.lines().filter{it.trimStart().matches(Regex("[0-9]+[А-Яа-яЁё][.)](?:[ \\t].*)?"))}
        check(rawLabelLines.isNotEmpty()) { "No real model-recognized labels in $name" }
        val clean=OcrFix.clean(text)
        val labels=Regex("(?m)^[ \\t]*([0-9]+[А-Яа-яЁё][.)])(?=[ \\t]|$)")
        val expectedLabels=labels.findAll(text).map{it.groups[1]!!.value}.toList()
        val actualLabels=labels.findAll(clean).map{it.groups[1]!!.value}.toList()
        if(expectedLabels!=actualLabels){failed++;println("FAIL: real OCR $name: $expectedLabels => $actualLabels\n$clean")}
        else println("PASS: real OCR $name: $expectedLabels => $actualLabels")
    }
    println("Total checks=${cases.size+args.size-2}; failures=$failed")
    check(failed==0)
}
