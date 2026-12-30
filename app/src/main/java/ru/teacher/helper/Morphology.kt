package ru.teacher.helper

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

/** Exact, offline dictionary readings. No suffix guesses, context scoring or spelling verdict. */
object Morphology {
    const val SOURCE_URL="https://opencorpora.org/"
    const val LICENSE_URL="https://creativecommons.org/licenses/by-sa/3.0/"
    enum class Status { INVALID, NOT_READY, UNKNOWN, KNOWN_WITHOUT_MORPHOLOGY, KNOWN_LIMITED, AVAILABLE }
    data class Reading(
        val partOfSpeech:String,
        val initialForm:String?,
        val constantFeatures:List<String>,
        val variableFeatures:List<String>,
        val rawTag:String? = null
    )
    data class Result(val word:String, val status:Status, val readings:List<Reading> = emptyList(), val note:String,
        val yoSuggestions:List<String> = emptyList()) {
        fun render():String = buildString {
            if(word.isNotEmpty()) appendLine("Слово: $word")
            readings.forEachIndexed { index,r ->
                if(readings.size > 1) appendLine("\nВариант ${index+1}")
                appendLine("Часть речи: ${r.partOfSpeech}")
                appendLine("Начальная форма (по словарю): ${r.initialForm ?: "нет данных"}")
                appendLine("Словарные признаки лексемы: ${r.constantFeatures.joinToString(", ").ifEmpty { "не указаны в словаре" }}")
                appendLine("Словарные признаки словоформы: ${r.variableFeatures.joinToString(", ").ifEmpty { "не указаны в словаре" }}")
            }
            append(note)
        }.trim()
    }

    private val inputPattern=Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*")
    // The full data is optional. Initialize only after Dict's publication barrier; hash/map decode lazy.
    private val detailed by lazy { Dict.morphologyData?.let(FullMorphDictionary::open) }
    fun analyze(input:String):Result {
        val w = if(input.length<=256) input.trim().replace("\u0301", "").replace('‑','-').lowercase(Locale.forLanguageTag("ru")) else ""
        if(w.length !in 1..64 || !inputPattern.matches(w)) return Result("", Status.INVALID,
            note="Введите одно русское слово (допускается дефис).")
        if(!Dict.ready) return Result(w, Status.NOT_READY, note="Локальные словари ещё не готовы.")
        val reference = detailed
        val full = reference?.lookup(w)
        if(!full.isNullOrEmpty()) return Result(w, Status.AVAILABLE, full,
            "Источник: Открытый корпус (OpenCorpora), редакция 417150; CC BY-SA 3.0. Это словарные варианты по парадигмам OpenCorpora. Разметка и начальная форма могут отличаться от школьной схемы (например, у причастий и деепричастий). Синтаксическую роль определяют по контексту. Наличие формы не гарантирует нормативное написание.")
        // A missing exact form may have a separate exact spelling with ё.
        // Never attach its readings to w or offer suggestions on an unavailable/corrupt graph.
        val yoSuggestions=if(reference!=null&&full!=null&&full.isEmpty())
            confirmedYoSpellings(w){candidate->reference.lookup(candidate)?.isNotEmpty()==true}
            else emptyList()
        val tags=Dict.pos(w)
        val limited=buildList {
            if('V' in tags) add(Reading("глагол",null,emptyList(),emptyList(),"V"))
            if('G' in tags) add(Reading("деепричастие",null,emptyList(),emptyList(),"G"))
            if('O' in tags) add(Reading("возможна другая часть речи (нет данных)",null,emptyList(),emptyList(),"O"))
        }
        val reason=if(reference==null||full==null) "Полный словарь недоступен." else "В полном словаре нет точной формы."
        if(limited.isNotEmpty()) return Result(w,Status.KNOWN_LIMITED,limited,
            "$reason Показаны только имеющиеся метки старого словаря OpenCorpora; других грамматических признаков в нём нет. Синтаксическую роль определяют по контексту.",yoSuggestions)
        return if(Dict.exactKnown(w)) Result(w,Status.KNOWN_WITHOUT_MORPHOLOGY,
            note="$reason Словоформа есть в орфографической базе, но морфологических данных для неё нет.",yoSuggestions=yoSuggestions)
        else Result(w,Status.UNKNOWN,note=if(reference==null||full==null)
            "$reason В доступной части локального словаря точной формы нет; полную базу проверить не удалось. Это не доказывает ошибку в написании."
        else "$reason В старом локальном словаре точной формы также нет. Это не доказывает ошибку в написании.",yoSuggestions=yoSuggestions)
    }
}

/** Check at most 36 separate exact spellings (8 single and 28 double changes).
 * Only the caller's already-missing exact input may use this helper.
 * More than eight е letters are intentionally skipped; no exhaustive variants or suffix prediction.
 */
internal fun confirmedYoSpellings(word:String,exactExists:(String)->Boolean):List<String>{
    if(word.length !in 1..64)return emptyList()
    val positions=word.indices.filter{word[it]=='е'}
    if(positions.size !in 1..8)return emptyList()
    val found=ArrayList<String>(4)
    fun tryCandidate(first:Int,second:Int?=null):Boolean{
        val candidate=word.toCharArray().apply{
            this[first]='ё'
            second?.let{this[it]='ё'}
        }.concatToString()
        if(exactExists(candidate))found+=candidate
        return found.size==4
    }
    for(i in positions)if(tryCandidate(i))return found.toList()
    for(i in positions.indices)for(j in i+1 until positions.size)
        if(tryCandidate(positions[i],positions[j]))return found.toList()
    return found.toList()
}

/** Internal binary format THM1; exact word graph from pinned OpenCorpora/PyMorphy data.
 * Only exact dictionary paths; no similar-word/prediction engine or dynamic user-supplied data.
 * The original graph has 4-byte payloads (paradigm, form slot) encoded as Base64 after byte 1.
 */
internal class FullMorphDictionary private constructor(private val data:ByteBuffer) {
    private val unitCount=data.getInt(4)
    private val suffixCount=data.getInt(8)
    private val tagCount=data.getInt(12)
    private val paradigmCount=data.getInt(16)
    private val suffixLength=data.getInt(20)
    private val tagLength=data.getInt(24)
    private val paradigmLength=data.getInt(28)
    private val unitStart=32
    private val suffixIndex=unitStart+unitCount*4
    private val tagIndex=suffixIndex+(suffixCount+1)*4
    private val paradigmIndex=tagIndex+(tagCount+1)*4
    private val suffixStart=paradigmIndex+(paradigmCount+1)*4
    private val tagStart=suffixStart+suffixLength
    private val paradigmStart=tagStart+tagLength
    private val prefixes=listOf("", "по", "наи")

    private fun unit(i:Int):Int = data.getInt(unitStart+i*4)
    private fun follow(i:Int, label:Int):Int? {
        val u=unit(i)
        // Double-array edge address = current state XOR offset XOR byte label.
        val next=i xor ((u ushr 10) shl (if((u and 0x200)!=0) 8 else 0)) xor label
        return if(next in 0 until unitCount && (unit(next) and 0x800000ff.toInt())==label) next else null
    }
    private fun bytesAt(offset:Int,length:Int):String {
        require(length in 0..2048 && offset>=0 && offset.toLong()+length<=data.limit())
        val b=ByteArray(length)
        data.duplicate().apply { position(offset); get(b) }
        return String(b,Charsets.UTF_8)
    }
    private fun bounds(index:Int,count:Int,base:Int,length:Int,i:Int):Pair<Int,Int> {
        require(i in 0 until count)
        val a=data.getInt(index+i*4); val b=data.getInt(index+(i+1)*4)
        require(a in 0..length && b in a..length)
        return base+a to b-a
    }
    private fun suffix(i:Int):String = bounds(suffixIndex,suffixCount,suffixStart,suffixLength,i).let { bytesAt(it.first,it.second) }
    private fun tag(i:Int):List<String> = bounds(tagIndex,tagCount,tagStart,tagLength,i).let { bytesAt(it.first,it.second).split('\t') }.also { require(it.size==4) }
    private fun read(para:Int,form:Int,word:String):Morphology.Reading {
        val (start,length)=bounds(paradigmIndex,paradigmCount,paradigmStart,paradigmLength,para)
        require(length>0 && length%6==0)
        val n=length/6; require(form in 0 until n)
        fun at(i:Int):Int = data.getShort(start+i*2).toInt() and 0xffff
        val formTag=tag(at(n+form)); val p=prefixes[at(2*n+form)]; val s=suffix(at(form))
        require(word.startsWith(p)&&word.endsWith(s)&&word.length>=p.length+s.length)
        val lemma=prefixes[at(2*n)] + word.substring(p.length,word.length-s.length) + suffix(at(0))
        require(lemma.isNotEmpty())
        return Morphology.Reading(formTag[1],lemma,formTag[2].split('\u001f').filter(String::isNotEmpty),
            formTag[3].split('\u001f').filter(String::isNotEmpty),formTag[0])
    }
    /** Null denotes unavailable/corrupt, empty exact missing. All possible dictionary readings are returned. */
    fun lookup(word:String):List<Morphology.Reading>? { return try {
        var state=0
        for(b in word.toByteArray(Charsets.UTF_8)) state=follow(state,b.toInt() and 255) ?: return emptyList()
        state=follow(state,1) ?: return emptyList()
        val found=linkedSetOf<Morphology.Reading>()
        val path=ByteArray(8)
        var visited=0; var payloads=0
        fun visit(node:Int,depth:Int) {
            require(++visited <= 4096)
            val leaf=(unit(node) and 0x100)!=0
            if(depth==8){
                // The pinned Python-compatible encoding ends the Base64 payload with LF.
                val terminal=follow(node,10) ?: error("Missing payload terminator")
                require(!leaf && (unit(terminal) and 0x100)!=0 && ++payloads<=512)
                val bytes=Base64.getDecoder().decode(path); require(bytes.size==4)
                val para=(bytes[0].toInt() and 255)*256+(bytes[1].toInt() and 255)
                val form=(bytes[2].toInt() and 255)*256+(bytes[3].toInt() and 255)
                found+=read(para,form,word)
                return
            }
            require(!leaf)
            // Exactly four bytes -> six base64 symbols then two '=' padding symbols.
            val labels=if(depth<6) "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/" else "="
            for(c in labels) follow(node,c.code)?.let { next -> path[depth]=c.code.toByte(); visit(next,depth+1) }
        }
        visit(state,0)
        require(found.isNotEmpty())
        found.toList()
    } catch (_: IllegalArgumentException) { null }
      catch (_: IndexOutOfBoundsException) { null }
      catch (_: IllegalStateException) { null }
    }

    companion object {
        private const val SIZE=7494174
        private const val SHA="f64b296fd17d1657e1a94d3c762737c0353b3ddea924d21d2630b61a8b99f5b7"
        fun open(buffer:ByteBuffer):FullMorphDictionary? {
            if(buffer.capacity()!=SIZE) return null
            val b=buffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN).apply { clear() }
            val digest=MessageDigest.getInstance("SHA-256")
            digest.update(b.asReadOnlyBuffer())
            if(digest.digest().joinToString(""){"%02x".format(it)}!=SHA) return null
            if(b.get(0)!='T'.code.toByte()||b.get(1)!='H'.code.toByte()||b.get(2)!='M'.code.toByte()||b.get(3)!='1'.code.toByte()) return null
            if(b.getInt(4)!=1226752 || b.getInt(8)!=16311 || b.getInt(12)!=5532 || b.getInt(16)!=3456) return null
            return FullMorphDictionary(b).takeIf { it.paradigmStart.toLong()+it.paradigmLength==SIZE.toLong() }
        }
    }
}
