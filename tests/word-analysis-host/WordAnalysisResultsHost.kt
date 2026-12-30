package ru.teacher.helper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Actual parser + local dictionary. Fixtures are synthetic, no network/Android UI. */
fun main(args:Array<String>){
    Dict.init(Context(File(args[1]).apply{mkdirs()},File(args[0])))
    check(Dict.ready)
    val word="придорожный"
    val local=Morphology.analyze(word)
    check(local.word==word && local.status==Morphology.Status.AVAILABLE && local.readings.isNotEmpty())
    val ambiguous=Morphology.analyze("стали")
    check(ambiguous.readings.map{it.partOfSpeech}.distinct().size>=2){ambiguous}
    val sections=JSONArray().put(JSONObject().put("line","Русский").put("level",1))
        .put(JSONObject().put("line","Морфологические и синтаксические свойства").put("level",3))
    val raw="= {{-ru-}} =\n=== Морфологические и синтаксические свойства ===\n{{прил ru}}\n{{морфо-ru|при-|дорож|-н|+ый|и=т}}"
    val response=JSONObject().put("parse",JSONObject().put("title",word).put("revid",42).put("sections",sections).put("wikitext",raw)).toString()
    var fetches=0
    val online=Wiktionary.lookupWith(word){fetches++;response}
    check(fetches==1&&online.status==Wiktionary.Status.FOUND&&online.morphology.isNotEmpty())
    check(online.analyses.single().segments.map{it.text}==listOf("при","дорож","н","ый"))
    check(online.revisionUrl=="https://ru.wiktionary.org/w/index.php?oldid=42")
    val session=WordAnalysisResults(word,local,online)
    check(session.localFor(WordTool.MORPHOLOGY)===local)
    check(session.onlineFor(WordTool.MORPHOLOGY)===online)
    check(session.onlineFor(WordTool.MORPHEMES)===online)
    check(session.localFor(WordTool.MORPHEMES)==null)
    check(session.onlineFor(WordTool.WIKTIONARY)===online)
    check(session.localFor(WordTool.WIKTIONARY)==null)
    check(session.onlineFor(WordTool.MORPHOLOGY)===online && session.localFor(WordTool.MORPHOLOGY)===local)
    check(session.onlineFor(WordTool.GRAMOTA)==null && session.localFor(WordTool.GRAMOTA)==null)
    check(session.onlineFor(WordTool.MORPHEMES)===online && fetches==1)
    check(session.onlineAction("initial")=="Обновить ответ Викисловаря")
    println("PASS actual parser returns morphology + morphemes; switching both directions preserves identity, revision and one fetch; Gramota remains separate")
    val normalized=Wiktionary.normalizeWord(" придоро́жный ")
    check(session.forWord(normalized)===session)
    for(next in listOf("стали","Придорожный",null)){
        val other=session.forWord(next)
        check(other.word==next&&other.localFor(WordTool.MORPHOLOGY)==null&&WordTool.entries.all{other.onlineFor(it)==null})
        check(other.onlineAction("initial")=="initial")
        check(other.forWord(word).local==null&&other.forWord(word).online==null)
    }
    check(fetches==1)
    println("PASS exact spelling isolation, normalized equivalent input, invalid/new input clears results, no old-session restore")
    val noNetwork=Wiktionary.lookupWith(word){error("Offline fixture")}
    check(noNetwork.status==Wiktionary.Status.NETWORK_ERROR&&noNetwork.analyses.isEmpty()&&noNetwork.morphology.isEmpty())
    val failed=WordAnalysisResults(word,local,noNetwork)
    check(failed.onlineFor(WordTool.MORPHEMES)===noNetwork&&failed.onlineFor(WordTool.MORPHOLOGY)===noNetwork)
    check(failed.onlineAction("initial")=="Повторить запрос Викисловаря")
    check(failed.localFor(WordTool.MORPHOLOGY)===local)
    check(failed.onlineFor(WordTool.GRAMOTA)==null)
    check(failed.forWord("стали").online==null)
    println("PASS network failure explicit, no invented analysis, local answer survives, retry is explicit")
    val unknown=Morphology.analyze("бвадлорпирп")
    check(unknown.status==Morphology.Status.UNKNOWN&&unknown.readings.isEmpty())
    check(WordAnalysisResults(unknown.word,unknown).localFor(WordTool.MORPHOLOGY)===unknown)
    check(WordAnalysisResults(ambiguous.word,ambiguous).localFor(WordTool.MORPHOLOGY)!!.readings==ambiguous.readings)
    println("PASS dictionary unknown remains unknown and ambiguous readings remain complete")
}
