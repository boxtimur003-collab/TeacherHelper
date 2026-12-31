package ru.teacher.helper
import android.content.Context
import java.io.File

fun main(args:Array<String>){
    Dict.init(Context(File(args[1]).apply{mkdirs()},File(args[0])))
    check(Dict.ready)
    val input="дом, дом! бвадлорпирп"
    val dictionary=Analyzer.run(input,true,true,explainWords=true)
    check(dictionary.wordSteps.map{it.original}==listOf("дом","дом","бвадлорпирп")) { dictionary.wordSteps }
    check(dictionary.text.text.replace("\u0301","")==input)
    check(dictionary.wordSteps[0].explanation.contains("словаре"))
    check(dictionary.wordSteps[2].explanation.contains("не найдена"))
    check(Analyzer.run(input,true,true).wordSteps.isEmpty())
    val fill=checkNotNull(Solver.run("пр..бывать в покое\nпр..бывать на станцию\nбе..шумный, бва_длорпирп",online=false))
    check(fill.wordSteps.map{it.original}==listOf("пр..бывать","пр..бывать","бе..шумный","бва_длорпирп")){fill.wordSteps}
    check(fill.wordSteps.all{it.explanation.isNotBlank()})
    check(fill.wordSteps.last().outcome=="Не определено"){fill.wordSteps.last()}
    check(fill.wordSteps.map{it.lookupWord}==listOf("пребывать","прибывать","бесшумный",null)){fill.wordSteps}
    check(fill.answer.contains(", бва_длорпирп"))
    val row=checkNotNull(Solver.run("1) бе..шумный, бе..звучный\n2) бе..шумный, бва_длорпирп",online=false))
    check(row.wordSteps.size==4 && row.wordSteps.count{it.original=="бе..шумный"}==2)
    val accent=checkNotNull(Ege.handle("Укажите ударение: каталОг, звонИт, звонИт, зззАжж"))
    check(accent.wordSteps.map{it.original}==listOf("каталОг","звонИт","звонИт","зззАжж")){accent.wordSteps}
    check(accent.wordSteps.last().outcome=="Не определено")
    check(accent.wordSteps.map{it.lookupWord}==listOf("каталог","звонит","звонит","зззажж"))
    val nn=checkNotNull(Tasks.handle("деревя(1)ый, жаре(2)ая, бвад(3)лорпирп. Где пишется НН?",15))
    check(nn.wordSteps.map{it.original}==listOf("деревя(1)ый","жаре(2)ая","бвад(3)лорпирп")){nn.wordSteps}
    check(nn.wordSteps.last().outcome=="Не определено")
    check(nn.wordSteps[0].lookupWord=="деревянный")
    check(nn.wordSteps.last().lookupWord==null)
    val unknown=checkNotNull(Tasks.handle("Объясните значение текста.",2));check(unknown.wordSteps.isEmpty())
    println("Multitool: repeated/unknown words, preserved text, gap/row/stress/NN targets and unsupported task PASS (real embedded dictionary; host UI stubs; network disabled)")
    checkMarkedWords()
    val hyphenated="по‑русски, кое‑как; дом — сад; бвад‑лорпирп"
    val checked=Analyzer.run(hyphenated,false,true,explainWords=true)
    check(checked.text.text==hyphenated)
    check(checked.wordSteps.map{it.original}==listOf("по‑русски","кое‑как","дом","сад","бвад‑лорпирп")){checked.wordSteps}
    check(checked.wordSteps.last().explanation.contains("не найдена"))
    check(checked.errors.any{it.first=="бвад‑лорпирп"})
    check(Analyzer.replaceToken(hyphenated,"русски","слово")==hyphenated)
    check(Analyzer.replaceToken(hyphenated,"по‑русски","по-русски")==hyphenated.replace("по‑русски","по-русски"))
    val mixed="по‑ру́сски и по-ру́сски"
    val both=Analyzer.run(mixed,true,true,explainWords=true)
    check(both.text.text==mixed || both.text.text.replace("\u0301","")==mixed.replace("\u0301",""))
    check(both.wordSteps.map{it.original}==listOf("по‑ру́сски","и","по-ру́сски")){both.wordSteps}
    check(both.wordSteps[0].explanation.replace('‑','-')==both.wordSteps[2].explanation)
    println("PASS nonbreaking hyphen: compound word, exact spelling lookup, unknown compound, source preservation, whole-token replacement")
    checkGapReplacement()
    checkMixedScriptReview()
    checkInvalidStressReference()

}

/** Regression for entered combining acute accents; called by the existing host entrypoint. */
private fun checkMarkedWords(){
    check(Dict.ready)
    check(Dict.stressPositions("каталог")==listOf(6)){Dict.stressPositions("каталог")}
    check(Dict.stressPositions("замок").toSet()==setOf(2,4)){Dict.stressPositions("замок")}
    val input="катало́г, замо́к, ка́талог"
    val result=Analyzer.run(input,true,true,explainWords=true)
    check(result.wordSteps.map{it.original}==listOf("катало́г","замо́к","ка́талог")){result.wordSteps}
    check(result.text.text==input){result.text.text}
    check(result.errors.isEmpty()){result.errors}
    check(result.stressIssues==listOf("ка́талог" to "катало́г")){result.stressIssues}
    check(result.wordSteps[0].explanation.contains("совпадает с локальным словарём"))
    check(result.wordSteps[1].explanation.contains("несколько ударений"))
    check(result.wordSteps[2].explanation.contains("не совпадает с единственным вариантом"))
    check(result.wordSteps[2].outcome=="катало́г")
    println("PASS marked words stay whole, correct entered stress preserved, wrong unique stress shown separately")
    for(word in listOf("за́мок","замо́к","з́амок")){
        val ambiguous=Analyzer.run(word,true,true,explainWords=true)
        check(ambiguous.text.text==word && ambiguous.errors.isEmpty() && ambiguous.stressIssues.isEmpty())
        check(ambiguous.wordSteps.single().original==word)
        check(ambiguous.ambiguous.single().second.contains(" / "))
        check(ambiguous.wordSteps.single().explanation.contains("Нужен контекст"))
    }
    println("PASS ambiguous stress never falsely declared wrong; both variants remain available")
    // One of the actual dictionary records contains an unusable consonant index.
    check(Dict.stressPositions("мутанта")==listOf(3))
    val invalidReference=Analyzer.run("мута́нта",true,true,explainWords=true)
    check(invalidReference.text.text=="мута́нта"&&invalidReference.stressIssues.isEmpty())
    check(invalidReference.wordSteps.single().outcome.isEmpty())
    check(invalidReference.wordSteps.single().explanation.contains("непригодна для проверки"))
    println("PASS unusable dictionary position never treated as an authoritative wrong accent")
    val disabled=Analyzer.run("катало́г",false,true,explainWords=true)
    check(disabled.wordSteps.single().original=="катало́г"&&disabled.errors.isEmpty())
    check(disabled.text.text=="катало́г"&&disabled.stressIssues.isEmpty()&&disabled.ambiguous.isEmpty())
    val ordinary=Analyzer.run("каталог",true,true,explainWords=true)
    check(ordinary.text.text=="катало́г"&&ordinary.wordSteps.single().original=="каталог"&&ordinary.stressIssues.isEmpty())
    val duplicate=Analyzer.run("катало́́г",true,true,explainWords=true)
    check(duplicate.wordSteps.single().original=="катало́́г"&&duplicate.text.text=="катало́́г")
    check(duplicate.stressIssues==listOf("катало́́г" to "катало́г"))
    val unknown=Analyzer.run("бвадло́рпирп",true,true,explainWords=true)
    check(unknown.wordSteps.single().original=="бвадло́рпирп"&&unknown.errors.single().first=="бвадло́рпирп")
    check(unknown.stressIssues.isEmpty()&&unknown.text.text=="бвадло́рпирп")
    val punctuation=Analyzer.run("Катало́г.ЗА́МОК!",true,true,explainWords=true)
    check(punctuation.wordSteps.map{it.original}==listOf("Катало́г","ЗА́МОК"))
    check(punctuation.text.text=="Катало́г.ЗА́МОК!")
    println("PASS disabled stress check, unmarked auto-stress, duplicate marks, unknown words, case/punctuation")
    check(Analyzer.replaceToken("катало́г и каталог", "катало", "каталог")=="катало́г и каталог")
    check(Analyzer.replaceToken("катало́г и каталог", "катало́г", "каталог")=="каталог и каталог")
    check(Analyzer.replaceToken("катало́г и каталог", "каталог", "словарь")=="катало́г и словарь")
    check(Analyzer.replaceToken("катало́г.замо́к", "катало", "каталог")=="катало́г.замо́к")
    val pattern=Analyzer.run("бе..шу́мный",true,true,explainWords=true)
    check(pattern.patterns.single().second.any{it.word=="бесшумный"})
    check(pattern.text.text=="бе..шу́мный")
    check(pattern.wordSteps.single().explanation.contains("знак ударения не учитывался"))
    println("PASS whole-token explicit replacement and marked gap's dictionary suggestions preserve original text")
    val gap=Analyzer.gapTokens("бе..шумный, пр..бывать в покое")
    check(gap.map{it.third}==listOf("бе..шумный","пр..бывать"))
    val solved=checkNotNull(Solver.run("бе..шумный, пр..бывать в покое",online=false))
    check(solved.wordSteps.map{it.lookupWord}==listOf("бесшумный","пребывать"))
    println("PASS ordinary gap solver preserved")
}

/** A correction chip must never rewrite a fragment of a different unfinished worksheet token. */
private fun checkGapReplacement(){
    val raw="Проверь слово: шумнй.\nВставь букву: бе..шумнй\nЕщё шумнй."
    val analysis=Analyzer.run(raw,false,true,explainWords=true)
    val error=analysis.errors.single{it.first=="шумнй"}
    val choice=error.second.single{it.word=="шумный"}
    check(analysis.patterns.any{it.first=="бе..шумнй"})
    check(analysis.wordSteps.any{it.original=="бе..шумнй"})
    val updated=Analyzer.replaceToken(raw,error.first,choice.word)
    check(updated=="Проверь слово: шумный.\nВставь букву: бе..шумнй\nЕщё шумный."){updated}
    val restarted=Analyzer.run(updated,false,true,explainWords=true)
    check(restarted.text.text==updated && restarted.errors.none{it.first=="шумнй"})
    check(restarted.patterns.any{it.first=="бе..шумнй"}&&restarted.patterns.none{it.first=="бе..шумный"})
    check(restarted.wordSteps.count{it.original=="шумный"}==2)
    // The full pattern can still be intentionally replaced from its actual suggestion.
    val known="шумный, бе..шумный.\nбе..шумный; по‑русски"
    val checked=Analyzer.run(known,false,true,explainWords=true)
    val gap=checked.patterns.single{it.first=="бе..шумный"}
    val answer=gap.second.single{it.word=="бесшумный"}
    check(Analyzer.replaceToken(known,"шумный","громкий")=="громкий, бе..шумный.\nбе..шумный; по‑русски")
    val filled=Analyzer.replaceToken(known,gap.first,answer.word)
    check(filled=="шумный, бесшумный.\nбесшумный; по‑русски"){filled}
    check(Analyzer.run(filled,false,true,explainWords=true).patterns.none{it.first==gap.first})
    // Single-dot weak pattern found in the dictionary remains one protected token.
    val weak="рта, к.рта.\nрта"
    val weakReport=Analyzer.run(weak,false,true,explainWords=true)
    check(weakReport.patterns.single{it.first=="к.рта"}.second.any{it.word=="карта"})
    check(Analyzer.replaceToken(weak,"рта","рот")=="рот, к.рта.\nрот")
    check(Analyzer.replaceToken(weak,"к.рта","карта")=="рта, карта.\nрта")
    // A weak single-dot token without matches is actually displayed as two independent words.
    val punctuation="шумнй.шумнй\nбе..шумнй, шумнй!"
    val punctuationReport=Analyzer.run(punctuation,false,true,explainWords=true)
    check(punctuationReport.patterns.none{it.first=="шумнй.шумнй"})
    check(punctuationReport.wordSteps.count{it.original=="шумнй"}==3){punctuationReport.wordSteps}
    check(Analyzer.replaceToken(punctuation,"шумнй","шумный")=="шумный.шумный\nбе..шумнй, шумный!")
    println("PASS actual correction/recheck protects strong and matched weak gaps, preserves intentional full gap and independent weak-word replacement, exact multiline offsets")
}

private fun checkInvalidStressReference(){
    val corrupt=listOf("таксиста" to listOf(4),"мутантов" to listOf(3),"головоломок" to listOf(9),
        "умышленно" to listOf(2,3),"таксист" to listOf(4,5),"мутанта" to listOf(3),
        "безукоризненно" to listOf(8,9),"лоскутах" to listOf(2,8))
    for((word,positions) in corrupt){
        check(Dict.stressPositions(word)==positions){word}
        check(ReferenceLookup.hasInvalidStressPosition(word,positions))
        for(input in listOf(word,word.uppercase(),word.substring(0,2)+"\u0301"+word.substring(2))){
            val result=Analyzer.run(input,true,true,explainWords=true)
            check(result.text.text==input&&result.errors.isEmpty()){result}
            check(result.ambiguous.isEmpty()&&result.stressIssues.isEmpty()){result}
            check(result.wordSteps.single().outcome.isEmpty()&&result.wordSteps.single().explanation.contains("непригодна для проверки")){result.wordSteps}
        }
        check(Analyzer.run(word,true,true).text.text==word)
        check(Analyzer.run(word,false,true,explainWords=true).wordSteps.single().explanation.contains("Ударение не проверялось"))
    }
    check(ReferenceLookup.hasInvalidStressPosition("таксиста",listOf(4)))
    check(ReferenceLookup.hasInvalidStressPosition("умышленно",listOf(2,3)))
    check(!ReferenceLookup.hasInvalidStressPosition("каталог",listOf(6)))
    check(!ReferenceLookup.hasInvalidStressPosition("замок",listOf(2,4)))
    check(!ReferenceLookup.hasInvalidStressPosition("неизвестно",emptyList()))
    check(ReferenceLookup.hasInvalidStressPosition("слово",listOf(0,10)))
    val gap=Analyzer.run("таксист_",true,true,explainWords=true)
    val suggestion=gap.patterns.single().second.first{it.word=="таксиста"}
    check(suggestion.label==suggestion.word){suggestion}
    val solve=checkNotNull(Ege.handle("Укажите ударение: таксИста, мутАнтов, умЫшленно, звонИт"))
    check(solve.answer.startsWith("Ответ: 4\n")&&solve.answer.contains("1) таксИста")&&solve.answer.contains("2) мутАнтов")&&solve.answer.contains("3) умЫшленно")){solve.answer}
    check(solve.wordSteps.take(3).all{it.outcome=="Не определено"&&it.explanation.contains("непригодна для проверки")})
    check(solve.wordSteps.last().outcome=="Ударение совпадает: звонИт")
    check(solve.details.lines().take(3).all{it.contains("данные об ударении непригодны")&&!it.contains("неверно")})
    val wrong=checkNotNull(Ege.handle("Укажите, где допущена ошибка в ударении: таксИста, мутАнтов, умЫшленно, звонИт"))
    check(wrong.answer.startsWith("Ответ: не найдено\n")&&wrong.answer.contains("Проверьте вручную")){wrong.answer}
    check(listOf("такСиста","муТантов","уМышленно").none{it in wrong.answer})
    println("PASS actual corrupt reference: 8 exact pin records, bare/marked/case input unmodified, no fake ambiguity or authoritative accent, no corrupt gap suggestion label, solver correct/incorrect mode abstains while curated звонИт remains trusted")
}


/** Mixed OCR tokens are not Cyrillic word fragments: do not propose or rewrite partial tokens. */
private fun checkMixedScriptReview(){
    val raw="Проверь слово: шумнй.\nOCR: шумнйX."
    val report=Analyzer.run(raw,false,true,explainWords=true)
    check(report.text.text==raw)
    check(report.mixedScriptWords==listOf("шумнйX")){report.mixedScriptWords}
    check(report.wordSteps.map{it.original}.takeLast(2)==listOf("шумнй","шумнйX")){report.wordSteps}
    check(report.wordSteps.last().outcome.isEmpty()&&report.wordSteps.last().lookupWord==null)
    check(report.wordSteps.last().explanation.contains("Автоматический словарный разбор пропущен"))
    val choice=report.errors.single{it.first=="шумнй"}.second.single{it.word=="шумный"}
    val fixed=Analyzer.replaceToken(raw,"шумнй",choice.word)
    check(fixed=="Проверь слово: шумный.\nOCR: шумнйX."){fixed}
    val rechecked=Analyzer.run(fixed,false,true,explainWords=true)
    check(rechecked.mixedScriptWords==listOf("шумнйX")&&rechecked.errors.none{it.first=="шумнй"})
    check(Analyzer.replaceToken(raw,"шумнйX","шумный")==raw)
    val source="слoво, пpивет, пр..бeжать, USB-порт, по‑ру́cски; шумнй.шумнйX; 1) дом; 2.слово; English; слoво"
    val mixed=listOf("слoво","пpивет","пр..бeжать","USB-порт","по‑ру́cски","шумнйX")
    val review=Analyzer.run(source,false,true,explainWords=true)
    check(review.text.text==source)
    check(review.mixedScriptWords==mixed){review.mixedScriptWords}
    check(review.wordSteps.map{it.original}==mixed.take(5)+listOf("шумнй","шумнйX","дом","слово","слoво")){review.wordSteps}
    check(review.wordSteps.filter{it.original in mixed}.all{it.outcome.isEmpty()&&it.lookupWord==null})
    check(review.errors.none{it.first in mixed}&&review.patterns.none{it.first in mixed})
    check(Analyzer.replaceToken(source,"слово","пример")==source.replace("2.слово","2.пример"))
    check(Analyzer.replaceToken(source,"шумнй","шумный")==source.replace("шумнй.шумнйX","шумный.шумнйX"))
    // The local review warns rather than adding an accent or dictionary guess to the mixed span.
    for(input in mixed){
        val stressOnly=Analyzer.run(input,true,false,explainWords=true)
        check(stressOnly.text.text==input&&stressOnly.mixedScriptWords==listOf(input))
        check(stressOnly.ambiguous.isEmpty()&&stressOnly.stressIssues.isEmpty()&&stressOnly.wordSteps.single().lookupWord==null)
    }
    check(Analyzer.gapTokens("бе..шумный, пр..бывать в покое").map{it.third}==listOf("бе..шумный","пр..бывать"))
    println("PASS mixed-script OCR tokens reviewed whole, no dictionary guess or partial replacement, intentional gaps/hyphens/numbered punctuation preserved")
}
