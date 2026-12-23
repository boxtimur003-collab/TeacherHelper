package ru.teacher.helper

fun main() {
    val zeros = AiPracticeDraft.build("Составь 2 коротких задания на проверку безударной гласной с ключом.")
    check(zeros != null && zeros.text.contains("Проверяемая") && zeros.text.contains("Ключ:"))
    val commas = AiPracticeDraft.build("Составь 5 заданий по запятым с ключом ответов.")
    check(commas?.text?.contains("Запишите номера позиций") == true)
    check(commas!!.text.contains("Ключи:"))
    val ege = AiPracticeDraft.build("Составь вариант ЕГЭ")
    check(ege?.text?.contains("ЕГЭ") == true && ege.text.contains("[№ 26]"))
    val oge = AiPracticeDraft.build("Составь 3 задания ОГЭ № 5 без ответов")
    check(oge?.text?.contains("[№ 5]") == true && !oge.text.contains("Ключи:"))
    val letters = AiPracticeDraft.build("Составь 5 слов на ПРЕ и ПРИ")
    check(letters?.label == "Проверенный банк слов")
    check(AiPracticeDraft.build("Объясни, когда пишется Н и НН") == null)
    println("Verified chat generation intents passed.")
}
