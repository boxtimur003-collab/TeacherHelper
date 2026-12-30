package ru.teacher.helper

import java.net.URLEncoder
import java.util.Locale

/** Only an explicitly chosen single Russian word may leave the app. No full-text queries or photo upload. */
internal object ReferenceLookup {
    enum class Source { GRAMOTA, AKADEMOS, GOOGLE_GRAMOTA }
    private val WORD = Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*")
    fun word(input:String):String? {
        val normalized=input.trim().replace("\u0301","").replace('‑','-').lowercase(Locale("ru"))
        return normalized.takeIf{it.length in 1..64 && WORD.matches(it)}
    }
    fun url(source:Source,input:String):String? {
        val w=word(input) ?: return null
        val encoded=URLEncoder.encode(w,"UTF-8")
        return when(source){
            Source.GRAMOTA -> "https://gramota.ru/poisk?mode=slovari&query=$encoded"
            Source.AKADEMOS -> "https://orfo.ruslang.ru/search/word?query=$encoded&text_check=0&yo=1"
            Source.GOOGLE_GRAMOTA -> "https://www.google.com/search?q="+URLEncoder.encode("site:gramota.ru $w","UTF-8")
        }
    }
    fun validStressPosition(word:String,position:Int):Boolean =
        position in 1..word.length && word[position-1].lowercaseChar() in "аеёиоуыэюя"
    fun hasInvalidStressPosition(word:String,positions:List<Int>):Boolean =
        positions.any{!validStressPosition(word,it)}
    // A caller may use this display formatter for explicitly selected valid positions.
    // Confidence in the dictionary record must be checked separately as a whole.
    fun stressed(word:String,positions:List<Int>):List<String> = positions.distinct().sorted().filter {
        validStressPosition(word,it)
    }.map {
        if(word[it-1].lowercaseChar()=='ё')word else word.substring(0,it)+"\u0301"+word.substring(it)
    }.distinct()
}

/** Cache completed deterministic lookups only; compute outside lock to avoid blocking parallel callers. */
internal class BoundedLookupCache<K,V>(private val capacity:Int) {
    init { require(capacity>0) }
    private val map=object:LinkedHashMap<K,V>(capacity,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<K,V>?):Boolean=size>capacity
    }
    fun getOrCompute(key:K, compute:()->V):V {
        synchronized(map){map[key]?.let{return it}}
        val value=compute()
        synchronized(map){map[key]=value}
        return value
    }
    fun clear(){synchronized(map){map.clear()}}
    fun size():Int=synchronized(map){map.size}
}
