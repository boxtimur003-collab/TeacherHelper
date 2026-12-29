package ru.teacher.helper

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLDecoder

/** Synthetic fixtures for the official parse API contract; no real article or network is required. */
fun main(args:Array<String>){
    var checks=0
    fun expect(condition:Boolean,reason:String){check(condition){reason};checks++}
    fun chosen(text:String,fragment:String):String? {
        val start=text.indexOf(fragment);check(start>=0)
        return Wiktionary.selectedWord(text,start,start+fragment.length)
    }
    expect(chosen("Выбрали подоконник.", "окон") == null,"partial token selection denied")
    expect(chosen("Выбрали подоконник.", "подоконник") == "подоконник","whole token selection")
    expect(chosen("дом сад", "дом сад") == null,"multiple words do not become a one-word request")
    expect(chosen("дом сад", " дом".trim()) == "дом","word before whitespace")
    expect(chosen("  дом  ", " дом ") == "дом","selected edge whitespace")
    expect(Wiktionary.selectedWord("дом сад",3,0)=="дом","reversed selection")
    expect(Wiktionary.selectedWord("дом сад",0,0)==null,"collapsed selection")
    expect(Wiktionary.selectedWord("дом сад",-1,3)==null,"out-of-bounds selection")
    expect(chosen("по‑русски", "по‑русски")=="по-русски","nonbreaking hyphen normalized for lookup")
    expect(chosen("по‑русски", "русски")==null,"compound fragment denied")
    expect(chosen("бва_длорпирп", "длорпирп")==null,"worksheet gap fragment denied")
    expect(chosen("пр..ехать", "ехать")==null,"leading worksheet omission denied")
    expect(chosen("дом. сад!", "дом")=="дом","ordinary punctuation allowed")
    expect(chosen("катало́г", "катало")==null,"combining accent fragment denied")
    expect(chosen("катало́г", "катало́г")=="каталог","whole accent word accepted")
    expect(chosen("Москва", "Москва")=="Москва","proper noun case retained")
    expect(chosen("букваX", "буква")==null,"mixed script token rejected")
    expect(chosen("бвадлорпирп", "бвадлорпирп")=="бвадлорпирп","whole unknown form available for lookup")
    fun section(name:String,level:Any)=JSONObject().put("line",name).put("level",level)
    val rus=section("Русский","1")
    val morphology=section("Морфологические и синтаксические свойства",3)
    fun json(title:String,raw:String, sections:List<JSONObject> = listOf(rus,morphology),revision:Long=42)=
        JSONObject().put("parse",JSONObject().put("title",title).put("revid",revision).put("sections",JSONArray(sections)).put("wikitext",raw)).toString()
    fun lookup(word:String,title:String=word,raw:String,sections:List<JSONObject> = listOf(rus,morphology))=
        Wiktionary.lookupWith(word){url->
            expect(url.host=="ru.wiktionary.org" && url.protocol=="https" && url.path=="/w/api.php","fixed host")
            val sent=URLDecoder.decode(url.query.substringAfter("&page="),"UTF-8")
            expect(sent==Wiktionary.normalizeWord(word),"only the selected normalized word is transmitted")
            json(title,raw,sections)
        }
    fun source(template:String)="= {{-ru-}} =\n=== Морфологические и синтаксические свойства ===\n$template\n"
    val word="придорожный"
    val found=lookup("  придоро́жный  ",word,source("{{прил ru}}\n{{морфо-ru|при-|дорож|-н|+ый|и=т}}"))
    expect(found.status==Wiktionary.Status.FOUND,"Russian entry found")
    expect(found.analyses.single().segments==listOf(Wiktionary.Segment("Приставка","при"),Wiktionary.Segment("Корень","дорож"),Wiktionary.Segment("Суффикс","н"),Wiktionary.Segment("Окончание","ый")),"documented marker interpretation")
    expect(found.analyses.single().sourceNote?.contains("Тихонов") == true,"source attribution")
    expect(found.revisionUrl=="https://ru.wiktionary.org/w/index.php?oldid=42" && found.articleUrl!!.startsWith("https://ru.wiktionary.org/wiki/"),"fixed source and revision links")
    expect(found.morphology==listOf("Прилагательное"),"explicit morphology template")
    val multi=lookup("недоумение",raw=source("{{морфо-ru|недо-|ум|-ениj|+е|и=к}}\n== II ==\n=== Морфологические и синтаксические свойства ===\n{{морфо-ru|недоум|-ениj|+е|и=т}}"))
    expect(multi.analyses.size==2 && multi.analyses[0].segments.first().kind=="Приставка"&& multi.analyses[1].segments.first().kind=="Корень","independent variants")
    expect(multi.analyses.all{it.segments.any{s->s.text.endsWith('j')} && it.sourceNote!!.contains("йот")},"source notation remains explicit")
    val foreign=lookup("лук",raw=source("{{морфо-ru|лук|+0}}")+"= {{-uk-}} =\n=== Морфологические и синтаксические свойства ===\n{{морфо-ru|лу|-к}}\n")
    expect(foreign.analyses.size==1&&foreign.analyses[0].segments.last().text=="∅","foreign language excluded and zero explicit")
    val noRussian=lookup("лук",raw="= {{-uk-}} =\n=== Морфологические и синтаксические свойства ===\n{{морфо-ru|лук|+0}}",sections=listOf(section("Украинский",1),section("Русский",4)))
    expect(noRussian.status==Wiktionary.Status.NO_RUSSIAN_ENTRY && noRussian.analyses.isEmpty(),"nested heading is not language entry")
    val inconsistent=lookup("лук",raw=source("{{морфо-ru|лук|+0}}"),sections=listOf(section("Украинский",1)))
    expect(inconsistent.status==Wiktionary.Status.NETWORK_ERROR,"inconsistent language metadata is not definite absence")
    val noBreakdown=lookup("лук",raw=source("{{морфо-ru|лу}}\n<!-- {{морфо-ru|лук}} -->\n{{пример|{{морфо-ru|лук}}}}\n<ref>\n{{морфо-ru|лук}}\n</ref>\n=== Этимология ===\n{{морфо-ru|лук}}"))
    expect(noBreakdown.status==Wiktionary.Status.FOUND&&noBreakdown.analyses.isEmpty(),"partial, nested, hidden or off-section data not used")
    // Host regressions for bounded processing of malformed/untrusted wikitext. High counts stay under the response cap.
    val spam=lookup("лук",raw=source("{{пример}}".repeat(18000)+"\n{{морфо-ru|лук|+0}}"))
    expect(spam.status==Wiktionary.Status.FOUND&&spam.analyses.isEmpty(),"same-line rejected candidates still exhaust scan budget; do not emit partial data")
    val tooManyFields=lookup("лук",raw=source("{{пример|"+"x|".repeat(20000)+"x}}\n{{морфо-ru|лук}}"))
    expect(tooManyFields.status==Wiktionary.Status.FOUND&&tooManyFields.analyses.isEmpty(),"field count bounded while scanning")
    val unclosedRefs=lookup("лук",raw=source("<ref>".repeat(18000)+"\n{{морфо-ru|лук}}"))
    expect(unclosedRefs.status==Wiktionary.Status.FOUND&&unclosedRefs.analyses.isEmpty(),"malformed repeated unclosed hidden tags fail closed without losing article presence")
    val unclosedComments=lookup("лук",raw=source("<!--".repeat(18000)+"\n{{морфо-ru|лук}}"))
    expect(unclosedComments.status==Wiktionary.Status.FOUND&&unclosedComments.analyses.isEmpty(),"malformed repeated comments fail closed")
    val hiddenQuota=lookup("лук",raw=source("<ref name='x'/>".repeat(257)+"\n{{морфо-ru|лук}}"))
    expect(hiddenQuota.status==Wiktionary.Status.FOUND&&hiddenQuota.analyses.isEmpty(),"hidden-marker quota independent of results")
    val properRef=lookup("лук",raw=source("<ref name='x>y' />\n<!-- {{морфо-ru|лу|-к}} -->\n<NoWiKi>\n{{морфо-ru|лу|-к}}\n</NoWiKi>\n{{морфо-ru|лук|+0}}"))
    expect(properRef.analyses.size==1&&properRef.analyses.single().segments.first().text=="лук","well-formed hidden regions and quoted > skip correctly")
    val longAttribute=lookup("лук",raw=source("<ref name='"+"x".repeat(3000)+"'/>\n{{морфо-ru|лук}}"))
    expect(longAttribute.status==Wiktionary.Status.FOUND&&longAttribute.analyses.isEmpty(),"hidden tag attribute length bounded")

    val redirected=lookup("кошки","кошка",source("{{сущ-ru|кош́ка|ж 3a}}\n{{морфо-ru|кош|-к|+а}}"))
    expect(redirected.status==Wiktionary.Status.FOUND&&redirected.analyses.isEmpty()&&redirected.morphology.isEmpty()&&redirected.diagnostic.contains("перенаправил"),"never borrow lemma analysis on redirect")
    val forms=lookup("столы",raw="= Русский =\n{{Форма-сущ\n|база=стол\n|падеж=ив\n|число=мн\n|слоги={{по-слогам|сто|лы́}}\n}} {{пример|}}\n{{Форма-сущ|стол|в|мн|язык=ru}}\n{{Форма-сущ|стол|р|ед|язык=uk}}")
    expect(forms.morphology.size==2&&forms.morphology[0].contains("Лемма: стол")&&forms.morphology[0].contains("именительный или винительный")&&forms.morphology[0].contains("множественное число"),"source-backed noun forms, alternatives and nested template")
    expect(forms.morphology.none{it.contains("родительный")},"foreign form template excluded")
    val conflict=lookup("столы",raw="= Русский =\n{{Форма-сущ|стол|р|ед||||uk|язык=ru}}\n{{Форма-сущ|стол|д|мн||||ru|язык=uk}}\n{{Форма-сущ|стол|в|мн|lang=uk|язык=ru}}")
    expect(conflict.status==Wiktionary.Status.FOUND && conflict.morphology.isEmpty(),"explicit conflicting/foreign language flags never default to Russian")
    val explicitNumericConflict=lookup("столы",raw="= Русский =\n{{Форма-сущ|1=стол|2=р|3=ед|7=uk|язык=ru}}")
    expect(explicitNumericConflict.morphology.isEmpty(),"explicit numbered foreign flag rejected even alongside named ru")

    val noun=lookup("стол",raw=source("{{сущ-ru|слово=стол|индекс=м 1a|слоги={{по-слогам|стол}}}}\n{{морфо-ru|стол|+∅}}"))
    expect(noun.morphology.single().contains("мужской род, неодушевлённое") && noun.morphology.single().contains("Лемма: стол"),"documented noun index facts")
    val adjective=lookup("красива",raw="= Русский =\n{{Форма-прил|база=красивый|род=ж|кр=1}}")
    expect(adjective.morphology.single().contains("женский род")&&adjective.morphology.single().contains("краткая форма"),"documented adjective flags")
    val old=lookup("подводный",raw=source("{{морфо|под|вод|н|ый}}\n{{состав|ru|под-|вод|-н|+ый}}"))
    expect(old.analyses.size==1&&old.analyses.single().segments.size==4,"legacy positional forms deduplicated")
    val postfix=lookup("разводиться",raw=source("{{морфо-ru|раз-|вод|-и|+ть|-ся}}"))
    expect(postfix.analyses.single().segments.last()==Wiktionary.Segment("Постфикс","ся"),"explicit ending then reflexive suffix")
    val verb=lookup("читали",raw="= Русский =\n{{Форма-гл|читать|пр|||мн|язык=ru}}")
    expect(verb.morphology.single().contains("Лемма: читать")&&verb.morphology.single().contains("прошедшее время")&&verb.morphology.single().contains("множественное число"),"documented verb form facts")
    val verbPresent=lookup("читаешь",raw="= Русский =\n{{Форма-гл|база=читать|время=наст|лицо=2|число=ед|накл=и|язык=ru}}")
    expect(verbPresent.morphology.single().contains("2-е лицо")&&verbPresent.morphology.single().contains("изъявительное наклонение"),"documented explicit person and mood")
    val particle=lookup("откуда-либо",raw=source("{{морфо-ru|от-|куда|-либо}}"))
    expect(particle.analyses.single().segments.last().kind=="Постфикс","documented particle postfix without ending")
    val invalids=listOf("", "два слова", "слово?", "https://ru.wiktionary.org", "русcкий", "а".repeat(65), "тест\nслово", "-тест", "слово--слово", "тест|другой")
    for(w in invalids)expect(Wiktionary.lookupWith(w){error("must not request")}.status==Wiktionary.Status.INVALID_INPUT,"invalid single word: $w")
    expect(Wiktionary.normalizeWord(" Ёлка ")=="Ёлка","preserves proper case and ё")
    expect(Wiktionary.normalizeWord("какой-нибудь")=="какой-нибудь","single hyphenated word")
    expect(Wiktionary.normalizeWord("какой‑нибудь")=="какой-нибудь","existing ReferenceLookup nonbreaking hyphen normalization")
    expect(runCatching{Wiktionary.readBounded(ByteArrayInputStream(byteArrayOf(0xc3.toByte(),0x28)))}.isFailure,"malformed UTF-8 rejected")
    expect(Wiktionary.lookupWith("лук"){"{\"error\":{\"code\":\"missingtitle\"}}"}.status==Wiktionary.Status.NOT_FOUND,"missingtitle only definite article absence")
    expect(Wiktionary.lookupWith("лук"){"{\"error\":{\"code\":\"maxlag\"}}"}.status==Wiktionary.Status.NETWORK_ERROR,"API error isn't absence")
    expect(Wiktionary.lookupWith("лук"){"not-json"}.status==Wiktionary.Status.NETWORK_ERROR,"malformed JSON")
    expect(Wiktionary.lookupWith("лук"){throw java.net.SocketTimeoutException()}.status==Wiktionary.Status.NETWORK_ERROR,"network timeout")
    expect(Wiktionary.lookupWith("лук"){json("лук",source("{{морфо-ru|лук}}"),revision=-1)}.status==Wiktionary.Status.NETWORK_ERROR,"missing revision")
    expect(Wiktionary.readBounded(ByteArrayInputStream(ByteArray(Wiktionary.MAX_BYTES){'x'.code.toByte()})).length==Wiktionary.MAX_BYTES,"bounded read at limit")
    expect(runCatching{Wiktionary.readBounded(ByteArrayInputStream(ByteArray(Wiktionary.MAX_BYTES+1)))}.isFailure,"oversize rejected")
    expect(runCatching{Wiktionary.readBounded(ByteArrayInputStream(byteArrayOf(1)),System.nanoTime()-1)}.isFailure,"deadline rejected")
    println("Wiktionary explicit lookup: $checks checks PASS (synthetic fixtures, actual JSON parser; no network).")
    if(args.isNotEmpty()){
        require(args.size==1)
        // Optional locally captured public API response for this fixed non-user test word.
        val file=java.io.File(args.single());require(file.length()<=Wiktionary.MAX_BYTES)
        val live=Wiktionary.lookupWith("заголовок"){file.readText()}
        check(live.status==Wiktionary.Status.FOUND && live.analyses.any{it.segments==listOf(
            Wiktionary.Segment("Приставка","за"),Wiktionary.Segment("Корень","голов"),Wiktionary.Segment("Суффикс","ок"),Wiktionary.Segment("Окончание","∅"))})
        check(live.morphology.any{it.contains("мужской род, неодушевлённое")})
        check(live.revisionUrl!=null)
        println("Captured actual public API payload PASS: ${live.revisionUrl}")
    }
}
