package ru.teacher.helper

fun main() {
    val zeros=AiPracticeDraft.build("Составь 2 коротких задания на проверку безударной гласной с ключом.")
    check(zeros!=null&&zeros.text.contains("Подобрано 2")&&zeros.text.contains("Ключи:"))
    val commas=AiPracticeDraft.build("Составь 5 заданий по запятым с ключом ответов.")
    check(commas?.text?.contains("Подобрано 5")==true&&commas.text.contains("Ключи:"))
    val ege=AiPracticeDraft.build("Составь вариант ЕГЭ")
    check(ege?.text?.contains("ЕГЭ")==true&&ege.text.contains("[№ 26]"))
    val oge=AiPracticeDraft.build("Составь 3 задания ОГЭ № 5 без ответов")
    check(oge?.text?.contains("[№ 5]")==true&&!oge.text.contains("Ключи:"))
    val letters=AiPracticeDraft.build("Составь 5 слов на ПРЕ и ПРИ")
    check(letters?.label=="Проверенный банк приложения"&&letters.text.contains("ПРЕ"))
    val mixed=AiPracticeDraft.build("Составь 100 заданий на ударения, Н и НН, И/Ы после Ц и запятые")
    check(mixed?.text?.contains("Подобрано 100") == true && mixed.text.contains("Ударения") && mixed.text.contains("И / Ы после Ц") && mixed.text.contains("Н / НН"))
    check(AiPracticeDraft.build("Объясни, когда пишется Н и НН")==null)
    check(AiPracticeDraft.build("Составь сочинение №27")==null)
    check(AiPracticeDraft.isCollectionRequest("Составь 10 задач ЕГЭ, неизвестная тема"))
    println("Verified chat generation intents passed.")
}
