package ru.teacher.helper

import android.content.Context
import java.io.File
import kotlin.system.measureNanoTime

fun main(args:Array<String>){
    val source=File(args[0]);val home=File(args[1]).apply{mkdirs()}
    val unrelated=File(home,"user-essay.tmp").apply{writeText("Нельзя удалять")}
    val oldWord=File(home,"d1_words.txt").apply{writeText("old")}
    val priorFreq=File(home,"d2_freq.txt").apply{writeText("truncated")}
    val progress=mutableListOf<Int>()
    Dict.init(Context(home,source, setOf("freq.txt"))){progress+=it}
    check(Dict.ready)
    check(!oldWord.exists()&&unrelated.readText()=="Нельзя удалять")
    check(priorFreq.length()==File(source,"freq.txt").length())
    check(!File(home,"d2_freq.txt.partial").exists())
    check(progress.first()==1&&progress.last()==100)
    check(Dict.exactKnown("корова")&&Dict.exactKnown("договор"))
    check(!Dict.exactKnown("бвадлорпирп"))
    check(ReferenceLookup.stressed("звонит",Dict.stressPositions("звонит")).contains("звони́т"))
    val first=measureNanoTime{check("корова" in Dict.suggest("карова"))}
    val cache=measureNanoTime{repeat(100){check("корова" in Dict.suggest("карова"))}}
    val patterns=Dict.matchPattern("к?рта")
    check(patterns.isNotEmpty())
    check(Dict.matchPattern("к?рта")==patterns)
    println("Dictionary mapping, compressed fallback, unrelated file preservation, exact lookup and cache parity passed")
    println("One first correction: ${first/1e6}ms; 100 repeated cached: ${cache/1e6}ms (host only)")
}
