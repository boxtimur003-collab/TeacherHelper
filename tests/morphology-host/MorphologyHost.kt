package ru.teacher.helper

import android.content.Context
import java.io.File
import java.nio.ByteBuffer

fun main(args:Array<String>){
    require(args.size==3)
    val source=File(args[0]); val home=File(args[1]).apply{mkdirs()}; val fixture=File(args[2])
    check(Morphology.analyze("стали").status==Morphology.Status.NOT_READY)
    check(Morphology.analyze("слово слово").status==Morphology.Status.INVALID)
    Dict.init(Context(home,source)){}
    check(Dict.ready && Dict.exactKnown("корова"))
    val mode=fixture.name
    if(mode=="fallback"){
        check(Morphology.analyze("звонит").status==Morphology.Status.KNOWN_LIMITED)
        check(Morphology.analyze("корова").status==Morphology.Status.KNOWN_WITHOUT_MORPHOLOGY)
        check(Morphology.analyze("бвадлорпирп").let{it.status==Morphology.Status.UNKNOWN && it.note.contains("полную базу проверить не удалось")})
        println("Fallback: limited verb, known no morphology, unknown, missing/corrupt supplementary data; legacy Dict ready")
        return
    }
    val data=Dict.morphologyData ?: error("Full asset not mapped")
    check(FullMorphDictionary.open(ByteBuffer.wrap(ByteArray(16)))==null)
    val dict=FullMorphDictionary.open(data) ?: error("Full asset invalid")
    val words=fixture.readLines().groupBy{it.substringBefore('\t')}
    for ((word,rows) in words){
        val expected=rows.map{it.substringAfter('\t')}.toSet()
        val actual=dict.lookup(word) ?: error("Lookup corrupt: $word")
        val seen=actual.map{"${it.initialForm}\t${it.rawTag}"}.toSet()
        check(seen==expected){"$word: expected=$expected actual=$seen"}
        val visible=Morphology.analyze(word)
        check(visible.status==Morphology.Status.AVAILABLE && visible.readings.toSet()==actual.toSet())
    }
    check(dict.lookup("бвадлорпирп")==emptyList<Morphology.Reading>())
    check(Morphology.analyze("  СТАЛИ  ").readings.mapNotNull{it.initialForm}.toSet()==setOf("сталь","стать"))
    check(Morphology.analyze("корова").render().contains("существительное"))
    check(Morphology.analyze("коро\u0301ва").readings==Morphology.analyze("корова").readings)
    check(Morphology.analyze("слово/слово").status==Morphology.Status.INVALID)
    println("Exact full dictionary parity: ${words.size} words, ${fixture.readLines().size} reference lemma+tag readings; ambiguity, normalization and unknown passed")
}
