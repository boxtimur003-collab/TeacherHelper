package ru.teacher.helper

fun main() {
    val r = LanguageReference
    check(r.entries.size >= 24)
    check(r.entries.map { it.key }.distinct().size == r.entries.size)
    check(r.entries.all { it.title.isNotBlank() && it.rule.isNotBlank() && it.example.isNotBlank() })
    check(r.search(LanguageReference.Section.SPELLING, "").size == 11)
    check(r.search(LanguageReference.Section.PUNCTUATION, "деепричастный").any { it.key == "gerund" })
    check(r.search(LanguageReference.Section.SPELLING, "твердый знак").any { it.key == "hardsoft" })
    check(r.search(LanguageReference.Section.PUNCTUATION, "не существующее ни в каком правиле").isEmpty())
    check(r.punctuationHints("Нечто несложное случилось.").isEmpty())
    check(r.punctuationHints("Он, ПО-МОЕМУ, прав.").any { it.phrase == "ПО-МОЕМУ" && it.key == "intro" })
    val nonIntro = r.punctuationHints("Он пишет, как будто торопится.")
    check(nonIntro.map { it.phrase } == listOf("как будто"))
    check(nonIntro.single().key == "nonintro")
    val subordinate = r.punctuationHints("Я ушёл, потому что стемнело.")
    check(subordinate.map { it.phrase } == listOf("потому что"))
    val ambiguous = r.punctuationHints("Он наконец пришёл. Наконец, обсудим проект.")
    check(ambiguous.size == 2 && ambiguous.all { it.key == "finally" })
    check(r.punctuationHints("İ Я думаю: может\nбыть.").single().phrase == "может\nбыть")
    check(r.punctuationHints("Мы ведь всё-таки договорились.").map { it.key } == listOf("nonintro", "nonintro"))
    println("Language reference: ${r.entries.size} entries, 16 checks passed")
}
