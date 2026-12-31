package ru.teacher.helper

fun main() {
    val r = LanguageReference
    check(r.entries.size == 51)
    check(r.entries.map { it.key }.distinct().size == r.entries.size)
    check(r.entries.all { it.title.isNotBlank() && it.rule.isNotBlank() && it.example.isNotBlank() })
    check(r.search(LanguageReference.Section.SPELLING, "").size == 33)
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
    check(r.search(LanguageReference.Section.SPELLING, "ударения").any{it.key=="stress"})
    // Both ordinary typing and a copied stress-marked word find the exact same rule.
    listOf("каталог" to "катало́г", "лесной" to "лесно́й", "корень" to "ко́рень").forEach { (plain, accented) ->
        val unmarked = r.search(LanguageReference.Section.SPELLING, plain)
        val marked = r.search(LanguageReference.Section.SPELLING, accented)
        check(unmarked.isNotEmpty() && unmarked.map { it.key } == marked.map { it.key })
    }
    check(r.search(LanguageReference.Section.SPELLING, "каталог").any { it.key == "stress" })
    check(r.search(LanguageReference.Section.SPELLING, "лесной").any { it.key == "roots" })
    check(r.punctuationHints("Катало́г, по-моему, готов.").single().phrase == "по-моему")

    check(r.search(LanguageReference.Section.SPELLING, "нн").any{it.key=="nnverb"})
    check(r.search(LanguageReference.Section.SPELLING, "цыган").any{it.key=="yafterc"})
    check(r.search(LanguageReference.Section.SPELLING, "исключения").any{it.key=="verbs"})
    check(ReferenceLookup.word(" ЗВОНИ́Т ")=="звонит")
    check(ReferenceLookup.word("привет-мир")=="привет-мир")
    check(ReferenceLookup.word("два слова")==null && ReferenceLookup.word("https://evil.com")==null)
    check(ReferenceLookup.word("слово&query=secret")==null)
    check(ReferenceLookup.word("а".repeat(65))==null)
    check(ReferenceLookup.url(ReferenceLookup.Source.GRAMOTA,"договор")!!.startsWith("https://gramota.ru/poisk?mode=slovari&query="))
    check(ReferenceLookup.url(ReferenceLookup.Source.AKADEMOS,"договор")!!.startsWith("https://orfo.ruslang.ru/search/word?query="))
    check(ReferenceLookup.url(ReferenceLookup.Source.GOOGLE_GRAMOTA,"договор")!!.contains("site%3Agramota.ru+"))
    check(ReferenceLookup.url(ReferenceLookup.Source.GRAMOTA,"договор паспорт")==null)
    check(ReferenceLookup.stressed("звонит",listOf(5,5,9,1))==listOf("звони́т"))
    check(ReferenceLookup.stressed("свёкла",listOf(3))==listOf("свёкла"))
    val cache=BoundedLookupCache<String,List<String>>(2)
    var computed=0
    check(cache.getOrCompute("x"){computed++;listOf("a")}==listOf("a"))
    cache.getOrCompute("x"){computed++;listOf("b")}
    check(computed==1)
    cache.getOrCompute("y"){listOf("y")};cache.getOrCompute("z"){listOf("z")}
    check(cache.size()==2)
    cache.getOrCompute("x"){computed++;listOf("c")}
    check(computed==2)
    check(wallpaperSample(1200,900,1500)==1)
    check(wallpaperSample(8000,4000,1500)==8)
    check(wallpaperSample(Int.MAX_VALUE,100,1500)>0)
    check(saneFontScale(Float.NaN)==1f && saneFontScale(10f)==1.3f && saneFontScale(.2f)==.85f)
    println("Language reference: ${r.entries.size} entries; search, exact-word links, bounded LRU, stress and appearance limits passed")
}
