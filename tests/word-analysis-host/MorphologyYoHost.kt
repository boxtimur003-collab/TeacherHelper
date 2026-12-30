package ru.teacher.helper

import android.content.Context
import java.io.File

/** Exact dictionary form and explicit alternate choice through the same screen normalization and state. */
fun main(args:Array<String>){
    Dict.init(Context(File(args[1]).apply{mkdirs()},File(args[0])))
    check(Dict.ready)
    fun chosen(raw:String)=Morphology.analyze(checkNotNull(Wiktionary.normalizeWord(raw)))
    if(args.getOrNull(2)=="fallback"){
        val result=chosen("еще")
        check(result.status!=Morphology.Status.AVAILABLE&&result.yoSuggestions.isEmpty())
        check(result.note.contains("Полный словарь недоступен"))
        println("PASS missing/corrupt full graph never produces alternate ё suggestions")
        return
    }
    val expected=linkedMapOf("еще" to "ещё","еще́" to "ещё","ЕЩЕ" to "ещё","ее" to "её","ребенок" to "ребёнок","пришел" to "пришёл",
        "мое" to "моё","насчет" to "насчёт","идем" to "идём",
        "серьезно" to "серьёзно","придется" to "придётся","пойдем" to "пойдём",
        "твое" to "твоё","нашел" to "нашёл","свое" to "своё","вперед" to "вперёд",
        "идет" to "идёт","ребенка" to "ребёнка","пошел" to "пошёл","счет" to "счёт")
    for((raw,alternate) in expected){
        val initial=chosen(raw)
        check(initial.status==Morphology.Status.KNOWN_WITHOUT_MORPHOLOGY&&initial.readings.isEmpty()){initial}
        check(initial.word==Wiktionary.normalizeWord(raw)!!.lowercase()&&alternate in initial.yoSuggestions){initial}
        check(initial.word!=alternate&&initial.yoSuggestions.distinct().size==initial.yoSuggestions.size)
        check(initial.yoSuggestions.size in 1..4)
        val session=WordAnalysisResults(raw,initial)
        check(session.yoAlternative==null&&session.canSelectYo(alternate))
        val exact=chosen(alternate)
        check(exact.word==alternate&&exact.status==Morphology.Status.AVAILABLE&&exact.readings.isNotEmpty())
        check(exact.yoSuggestions.isEmpty())
        val after=session.withYoResult(exact)
        check(after.local===initial&&after.word==raw&&after.yoFor(WordTool.MORPHOLOGY)===exact)
        check(after.yoFor(WordTool.MORPHEMES)==null&&after.yoFor(WordTool.GRAMOTA)==null)
        check(after.withYoResult(chosen("дом"))===after)
        check(after.forWord("друг").yoAlternative==null&&after.forWord("друг").local==null)
    }
    println("PASS all 18 missing top-frequency е forms retain unknown exact morphology, explicit verified ё alternative, original result/input unchanged")
    for(w in listOf("все","всё","небо","нёбо","осел","осёл")){
        val r=chosen(w)
        check(r.status==Morphology.Status.AVAILABLE&&r.yoSuggestions.isEmpty()){r}
    }
    check(chosen("ёжик").word=="ёжик"&&chosen("ёжик").status==Morphology.Status.AVAILABLE)
    check(chosen("по‑русски").word=="по-русски"&&chosen("по‑русски").yoSuggestions.isEmpty())
    check(chosen("организации-получателе").yoSuggestions.isEmpty())
    check(chosen("бвадлорпирп").yoSuggestions.isEmpty())
    check(chosen("ееееееееееееее").yoSuggestions.isEmpty())
    println("PASS exact ambiguous Е/Ё forms never suggested as corrections; NFC, stress and hyphen normalization; unknown compound and many е stay unknown")
    var probes=0
    check(confirmedYoSpellings("ееееееее"){probes++;false}.isEmpty()&&probes==36)
    probes=0;check(confirmedYoSpellings("еееееееее"){probes++;true}.isEmpty()&&probes==0)
    probes=0;check(confirmedYoSpellings("ееееееее"){probes++;true}.size==4&&probes==4)
    check(confirmedYoSpellings("трехколесный"){it=="трёхколёсный"}==listOf("трёхколёсный"))
    check(confirmedYoSpellings("е".repeat(65)){error("overlong query")}.isEmpty())
    println("PASS candidate generation bounded 36 probes, 4 suggestions, >8 е skipped, double substitution")
}
