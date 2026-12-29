package ru.teacher.helper

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/** Explicit, one-word lookup. No background requests, persistent cache, or sentence/context transfer.
 * Sources: https://www.mediawiki.org/wiki/API:Parse ; Russian Wiktionary templates
 * «морфо-ru», «состав», «морфо», «сущ-ru», «Форма-сущ», «Форма-прил».
 * A community dictionary is not a spelling authority: absence is not an error.
 */
object Wiktionary {
    enum class Status { FOUND, NO_RUSSIAN_ENTRY, NOT_FOUND, NETWORK_ERROR, INVALID_INPUT }
    data class Segment(val kind:String, val text:String)
    data class Analysis(val segments:List<Segment>, val sourceNote:String?=null)
    data class Result(
        val status:Status, val word:String, val articleUrl:String?, val revisionUrl:String?,
        val analyses:List<Analysis>, val diagnostic:String, val morphology:List<String> = emptyList()
    )
    const val LICENSE_URL="https://creativecommons.org/licenses/by-sa/4.0/"
    private const val BASE="https://ru.wiktionary.org"
    internal const val MAX_BYTES=512*1024
    private const val MAX_ANALYSES=16
    private const val MAX_MORPHOLOGY=32
    private val allowedWord=Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*")
    /** Case is meaningful for proper nouns. Do not silently change ё to е. */
    fun normalizeWord(input:String):String? {
        if(input.length>256)return null
        val text=Normalizer.normalize(input.trim().replace("\u0301", "").replace('‑','-'),Normalizer.Form.NFC)
        return text.takeIf{it.length in 1..64 && allowedWord.matches(it)}
    }
    /** A selection inside a larger token is not that word. This never expands or transmits a selection. */
    internal fun selectedWord(text:String,start:Int,end:Int):String? {
        if(start !in 0..text.length || end !in 0..text.length || start==end)return null
        var a=minOf(start,end); var b=maxOf(start,end)
        if(b-a>256)return null
        while(a<b && text[a].isWhitespace())a++
        while(b>a && text[b-1].isWhitespace())b--
        val chosen=normalizeWord(text.substring(a,b)) ?: return null
        fun joins(c:Char)=c.isLetterOrDigit() || c in "-‑_\u0301\u0306\u0308…"
        if(a>0 && joins(text[a-1]) || b<text.length && joins(text[b]))return null
        // Explicit worksheet omissions adjacent to the selection are not complete words.
        if(a>=2 && text.substring(a-2,a)==".." || b+2<=text.length && text.substring(b,b+2)=="..")return null
        return chosen
    }
    private fun encode(s:String)=URLEncoder.encode(s,"UTF-8")
    private fun article(title:String)="$BASE/wiki/${encode(title)}"
    private fun revision(id:Long)="$BASE/w/index.php?oldid=$id"
    private fun noResult(status:Status,word:String,message:String,articleUrl:String?=null,revisionUrl:String?=null)=
        Result(status,word,articleUrl,revisionUrl,emptyList(),message)
    private fun unavailable(word:String)=noResult(Status.NETWORK_ERROR,word,
        "Викисловарь недоступен или вернул неподдерживаемый ответ. Это не означает, что слово написано неверно.")

    /** Call on an IO dispatcher, only in response to the user's explicit request. */
    fun lookup(input:String):Result=lookupWith(input,::download)
    internal fun lookupWith(input:String,fetch:(URL)->String):Result {
        val word=normalizeWord(input) ?: return noResult(Status.INVALID_INPUT,"",
            "Введите одно русское слово без пробелов и знаков препинания (дефис внутри слова допустим).")
        return try {
            val url=URL("$BASE/w/api.php?action=parse&format=json&formatversion=2&redirects=1&prop=wikitext%7Csections%7Crevid&page=${encode(word)}")
            parseResponse(word,fetch(url))
        } catch (_:Exception) { unavailable(word) }
    }
    private fun download(url:URL):String {
        // Never follow transport redirects or take network addresses from article content.
        require(url.protocol=="https" && url.host=="ru.wiktionary.org" && url.port==-1 && url.path=="/w/api.php")
        val deadline=System.nanoTime()+12_000_000_000L
        val c=url.openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects=false
            c.connectTimeout=5000
            c.readTimeout=5000
            c.useCaches=false
            c.requestMethod="GET"
            c.setRequestProperty("User-Agent","TeacherHelper/1.0 (Android; https://github.com/boxtimur003-collab/TeacherHelper)")
            c.setRequestProperty("Accept","application/json")
            c.setRequestProperty("Accept-Encoding","identity")
            require(c.responseCode==200)
            require(c.contentType?.substringBefore(';')?.trim()?.equals("application/json",ignoreCase=true)==true)
            require(c.contentEncoding==null || c.contentEncoding.equals("identity",ignoreCase=true))
            require(c.contentLength<0 || c.contentLength<=MAX_BYTES)
            return c.inputStream.use{readBounded(it,deadline)}
        } finally { c.disconnect() }
    }
    internal fun readBounded(stream:InputStream,deadline:Long=System.nanoTime()+12_000_000_000L):String {
        val bytes=ByteArrayOutputStream()
        val buf=ByteArray(8192)
        while(true){
            require(System.nanoTime()<deadline)
            val n=stream.read(buf)
            require(System.nanoTime()<deadline)
            if(n<0)break
            require(n>0 && bytes.size()+n<=MAX_BYTES)
            bytes.write(buf,0,n)
        }
        return Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
    }
    private fun parseResponse(word:String,body:String):Result {
        require(body.length<=MAX_BYTES)
        val root=JSONObject(body)
        if(root.has("error")){
            return if(root.getJSONObject("error").optString("code")=="missingtitle")
                noResult(Status.NOT_FOUND,word,"Такой статьи не найдено. Отсутствие статьи не доказывает ошибку в слове.",article(word))
            else unavailable(word)
        }
        val page=root.getJSONObject("parse")
        val title=page.getString("title")
        val target=normalizeWord(title) ?: return unavailable(word)
        val id=page.optLong("revid",-1)
        require(id>0)
        val sections=page.getJSONArray("sections")
        var russian=false
        // The Russian-language section has level 1, not a nested heading or a translation.
        for(i in 0 until sections.length()){
            val s=sections.getJSONObject(i)
            val level=s.get("level").toString().toIntOrNull() ?: error("Section level")
            val line=s.getString("line").trim()
            require(level in 1..6)
            if(level==1 && line=="Русский")russian=true
        }
        // MW formatversion=2 returns a plain wikitext string. Accept old v1 shape as well.
        val raw=when(val value=page.get("wikitext")){
            is String -> value
            is JSONObject -> value.getString("*")
            else -> error("Wikitext")
        }
        val extracted=parseWikitext(raw,target)
        // If a valid raw Russian heading disagrees with the section metadata, don't claim absence.
        if(!russian && extracted.russian)return unavailable(word)
        if(!russian)return noResult(Status.NO_RUSSIAN_ENTRY,word,
            "Статья есть, но раздел русского языка не найден. Это не орфографический вердикт.",article(title),revision(id))
        if(target!=word)return Result(Status.FOUND,word,article(title),revision(id),emptyList(),
            "Викисловарь перенаправил запрос к другой словарной статье ($target). Не переносим чужой разбор на введённую форму.")
        val analyses=if(extracted.russian)extracted.analyses else emptyList()
        val morphology=if(extracted.russian)extracted.morphology else emptyList()
        val message=buildString {
            append("Найден раздел русского языка в Викисловаре. Это справочный источник, а не доказательство нормативного написания.")
            if(analyses.isEmpty())append(" Поддерживаемого явного морфемного разбора для этой формы нет.")
            if(morphology.isEmpty())append(" Дополнительные морфологические признаки не извлечены; смотрите статью.")
            else append(" Приведены только распознанные словарные признаки; без контекста возможна неоднозначность.")
            if(analyses.isNotEmpty())append(" Морфемы переданы по шаблонам статьи; школьная трактовка отдельных аффиксов может отличаться.")
        }
        return Result(Status.FOUND,word,article(title),revision(id),analyses,message,morphology)
    }
    private data class Parsed(val russian:Boolean,val analyses:List<Analysis>,val morphology:List<String>)
    private data class Heading(val level:Int,val name:String)
    private fun heading(line:String):Heading? {
        val s=line.trim(); val lead=s.takeWhile{it=='='}.length; val tail=s.takeLastWhile{it=='='}.length
        if(lead !in 1..6 || tail!=lead || s.length<=lead*2)return null
        return Heading(lead,s.substring(lead,s.length-tail).trim())
    }
    private val hiddenNames=listOf("nowiki","pre","ref","syntaxhighlight","source")
    private const val MAX_HIDDEN_MARKERS=256
    private const val MAX_TAG_LENGTH=2048
    private const val MAX_TEMPLATE_CANDIDATES=256
    private const val MAX_TEMPLATE_FIELDS=64
    private const val MAX_PREFIX=128
    private fun hiddenName(raw:String,start:Int):String?=hiddenNames.firstOrNull{name ->
        raw.regionMatches(start,name,0,name.length,ignoreCase=true) &&
            (start+name.length==raw.length || raw[start+name.length].isWhitespace() || raw[start+name.length] in charArrayOf('>','/'))
    }
    /** Strip known non-content regions with a monotonic scan; malformed/excessive regions leave no extraction. */
    private fun stripHidden(raw:String):String? {
        val out=StringBuilder(raw.length); var cursor=0; var markers=0
        while(cursor<raw.length){
            val start=raw.indexOf('<',cursor)
            if(start<0){out.append(raw,cursor,raw.length);break}
            out.append(raw,cursor,start)
            if(raw.startsWith("<!--",start)){
                if(++markers>MAX_HIDDEN_MARKERS)return null
                val end=raw.indexOf("-->",start+4)
                if(end<0)return null
                out.append('\n');cursor=end+3;continue
            }
            // A stray closer for a hidden tag suggests malformed/nested source. Do not recover guesses.
            if(raw.startsWith("</",start) && hiddenName(raw,start+2)!=null)return null
            val name=hiddenName(raw,start+1)
            if(name==null){out.append('<');cursor=start+1;continue}
            if(++markers>MAX_HIDDEN_MARKERS)return null
            var at=start+1+name.length; var quote:Char?=null
            // Bound attribute scan as well as region count. Do not treat quoted '>' as a tag end.
            while(at<raw.length && at-start<=MAX_TAG_LENGTH){
                val c=raw[at]
                if(c=='<')return null
                if(quote!=null){if(c==quote)quote=null}
                else if(c=='"' || c=='\'')quote=c
                else if(c=='>')break
                at++
            }
            if(at>=raw.length || at-start>MAX_TAG_LENGTH || raw[at]!='>' || quote!=null)return null
            var before=at-1
            while(before>start && raw[before].isWhitespace())before--
            if(raw[before]=='/'){
                out.append('\n');cursor=at+1;continue
            }
            // Find the matching closer. The consumed body will never be rescanned by this function.
            val close="</$name"
            var end=raw.indexOf(close,at+1,ignoreCase=true)
            while(end>=0){
                var finish=end+close.length
                while(finish<raw.length && raw[finish].isWhitespace() && finish-end<=MAX_TAG_LENGTH)finish++
                if(finish<raw.length && finish-end<=MAX_TAG_LENGTH && raw[finish]=='>'){
                    cursor=finish+1;break
                }
                end=raw.indexOf(close,end+close.length,ignoreCase=true)
            }
            if(end<0)return null
            out.append('\n')
        }
        return out.toString()
    }
    private val russianHeader=setOf("{{-ru-}}","Русский")
    private val morphologyHeads=setOf("Морфологические и синтаксические свойства","Морфемный разбор","Морфемный состав","Состав слова")
    private fun parseWikitext(raw:String,word:String):Parsed {
        val safe=stripHidden(raw) ?: return Parsed(false,emptyList(),emptyList())
        val analyses=linkedSetOf<Analysis>(); val morphology=linkedSetOf<String>()
        var inRussian=false; var hasRussian=false; var relevant=false; var lead=false
        val buffer=StringBuilder()
        fun flush(){
            if(inRussian && (relevant || lead)){
                for(t in outerTemplates(buffer.toString())){
                    if(relevant && analyses.size<MAX_ANALYSES)parseMorphemes(t,word)?.let{analyses.add(it)}
                    if(morphology.size<MAX_MORPHOLOGY)parseMorphology(t)?.let{morphology.add(it)}
                }
            }
            buffer.setLength(0)
        }
        for(line in safe.lineSequence()){
            val h=heading(line)
            if(h==null){buffer.append(line).append('\n');continue}
            flush()
            if(h.level==1){inRussian=h.name in russianHeader;hasRussian=hasRussian||inRussian;lead=inRussian;relevant=false}
            else if(inRussian){lead=h.level==2;relevant=h.level>=3 && h.name in morphologyHeads}
        }
        flush()
        return Parsed(hasRussian,analyses.toList(),morphology.toList())
    }
    private data class Template(val name:String,val positional:List<String>,val named:Map<String,String>){
        fun param(key:String,index:Int):String?=listOfNotNull(named[key],named[index.toString()],positional.getOrNull(index-1)).distinct().singleOrNull()
    }
    /** Top-level templates only. Split pipes outside braces/links, never evaluate wikitext. */
    private fun outerTemplates(block:String):List<Template>{
        val result=mutableListOf<Template>();var i=0;var links=0;var lineStart=0;var scanned=0
        while(i<block.length){
            if(block[i]=='\n'){lineStart=i+1;i++;continue}
            if(block.startsWith("[[",i)){links++;i+=2;continue}
            if(block.startsWith("]]",i)){links=maxOf(0,links-1);i+=2;continue}
            if(!block.startsWith("{{",i)){i++;continue}
            if(++scanned>MAX_TEMPLATE_CANDIDATES || result.size>=128)return emptyList()
            val start=i; val fields=mutableListOf<String>(); var depth=1; var brackets=0; var mark=i+2
            // Limit prefix inspection before scanning a candidate. No repeated search/copy of a long line.
            val prefixOk=start-lineStart<=MAX_PREFIX && block.substring(lineStart,start).trim() in setOf("","*","#")
            i+=2
            while(i<block.length && depth>0){
                when {
                    block[i]=='\n'->{lineStart=i+1;i++}
                    block.startsWith("{{",i)->{depth++;i+=2;if(depth>32)return emptyList()}
                    block.startsWith("}}",i)->{depth--;if(depth==0){if(fields.size>=MAX_TEMPLATE_FIELDS)return emptyList();fields.add(block.substring(mark,i))};i+=2}
                    block.startsWith("[[",i)->{brackets++;i+=2}
                    block.startsWith("]]",i)->{brackets=maxOf(0,brackets-1);i+=2}
                    block[i]=='|' && depth==1 && brackets==0->{if(fields.size>=MAX_TEMPLATE_FIELDS)return emptyList();fields.add(block.substring(mark,i));mark=i+1;i++}
                    else -> i++
                }
            }
            if(depth!=0)return emptyList()
            if(links!=0 || !prefixOk)continue
            if(fields.isEmpty())continue
            val name=fields.first().trim().lowercase(Locale.ROOT).replace('_',' ').replace(Regex("\\s+")," ")
            val pos=mutableListOf<String>();val named=linkedMapOf<String,String>();var duplicate=false
            for(field in fields.drop(1)){
                val k=Regex("^\\s*([А-Яа-яЁёA-Za-z0-9_-]+)\\s*=").find(field)
                if(k==null)pos.add(field.trim()) else {
                    val key=k.groupValues[1].lowercase(Locale.ROOT)
                    if(named.containsKey(key))duplicate=true
                    named[key]=field.substring(k.range.last+1).trim()
                }
            }
            // Explicit numeric parameters plus positional ones can overwrite each other in MW.
            if(!duplicate && !(pos.isNotEmpty()&&named.keys.any{it.all(Char::isDigit)}))result.add(Template(name,pos,named))
        }
        return result
    }
    private val simpleMorph=Regex("(?:[А-Яа-яЁё]+(?:\\([А-Яа-яЁё]+\\))?j?|∅|0)")
    private val postfixes=setOf("ся","сь","то","либо","нибудь")
    private fun labelled(value:String,kind:String):Segment? {
        if(!simpleMorph.matches(value))return null
        val normal=if(value=="0")"∅" else value
        if(kind=="Корень" && normal=="∅")return null
        return Segment(kind,normal)
    }
    private fun markerSegment(raw:String,modern:Boolean,ended:Boolean,endingFollows:Boolean):Segment? {
        val v=raw.trim()
        return when {
            v.startsWith('+')->labelled(v.drop(1),"Окончание")
            modern && v.startsWith("--")->labelled(v.drop(2),"Суффиксоид")
            modern && v.endsWith("--")->labelled(v.dropLast(2),"Префиксоид")
            modern && v.startsWith('-')&&v.endsWith('-')->labelled(v.drop(1).dropLast(1),"Интерфикс")
            v.endsWith('-')->labelled(v.dropLast(1),"Приставка")
            v.startsWith('-')->{
                val text=v.drop(1)
                val kind=if(!modern)"Суффикс" else if(ended || text in postfixes && !endingFollows)"Постфикс" else if(endingFollows && text !in postfixes)"Суффикс" else "Суффикс / постфикс"
                labelled(text,kind)
            }
            else -> labelled(v,"Корень")
        }
    }
    private val sourceNames=mapOf("т" to "Тихонов, 1996","т3" to "Тихонов, 2003","к" to "Кузнецова и Ефремова, 1986","ке" to "Кузнецова и Ефремова, 1986","е" to "Ефремова, 2010","бус" to "Большой универсальный словарь русского языка")
    private fun sourceNote(raw:String?):String? {
        if(raw.isNullOrBlank())return null
        val entries=raw.split(';').mapNotNull{item->
            val pieces=item.trim().split(':',limit=2)
            val name=sourceNames[pieces[0].lowercase(Locale.ROOT)] ?: return@mapNotNull null
            if(pieces.size==2){val base=normalizeWord(pieces[1]) ?: return@mapNotNull null;"$name (по статье о слове «$base»)"}else name
        }.distinct()
        return entries.takeIf{it.isNotEmpty()}?.joinToString("; ",prefix="В статье указано: ")
    }
    private fun parseMorphemes(t:Template,word:String):Analysis? {
        val out=mutableListOf<Segment>();var note:String?=null
        when(t.name){
            "морфо-ru","состав"->{
                val modern=t.name=="морфо-ru"
                // Only documented positional form; source attribution is an optional named field.
                if(t.named.keys.any{it!="и"})return null
                val items=if(modern)t.positional else {
                    if(t.positional.firstOrNull()!="ru")return null
                    t.positional.drop(1)
                }
                if(items.size !in 1..16 || (!modern && items.size>5))return null
                for((i,item) in items.withIndex()){val segment=markerSegment(item,modern,out.any{it.kind=="Окончание"},items.drop(i+1).any{it.startsWith('+')}) ?: return null;out.add(segment)}
                note=sourceNote(t.named["и"])
            }
            "морфо"->{
                if(t.named.isNotEmpty() || t.positional.size !in 2..5 || t.positional[1].isBlank())return null
                val roles=listOf("Приставка","Корень","Суффикс","Окончание","Постфикс")
                for((i,part) in t.positional.withIndex())if(part.isNotBlank())out.add(labelled(part,roles[i]) ?: return null)
            }
            else -> return null
        }
        if(out.none{it.kind=="Корень"})return null
        // Do not infer missing parts. Only keep source segmentations that actually account for this spelling.
        val surface=out.joinToString(""){it.text.replace("∅","").replace("j","").replace(Regex("\\([А-Яа-яЁё]+\\)"),"")}
        if(surface.lowercase(Locale.ROOT)!=word.replace("-","").lowercase(Locale.ROOT))return null
        if(out.any{'j' in it.text || '(' in it.text})note=listOfNotNull(note,"Обозначения j и скобки сохранены из статьи (скрытый йот и наложение морфем).").joinToString(". ")
        return Analysis(out,note)
    }
    private val cases=mapOf("и" to "именительный","в" to "винительный","р" to "родительный","д" to "дательный","т" to "творительный","п" to "предложный","м" to "местный","з" to "звательный","р2" to "разделительный","ив" to "именительный или винительный","рв" to "родительный или винительный","рт" to "родительный или творительный","рвп" to "родительный, винительный или предложный","рдп" to "родительный, дательный или предложный","рдтп" to "родительный, дательный, творительный или предложный","дп" to "дательный или предложный","дпз" to "дательный, предложный или звательный","др2" to "дательный или разделительный","сч" to "счётная форма")
    private val numbers=mapOf("ед" to "единственное число","1" to "единственное число","мн" to "множественное число","дв" to "двойственное число")
    private val tenses=mapOf("н" to "настоящее время","наст" to "настоящее время","п" to "прошедшее время","пр" to "прошедшее время","прош" to "прошедшее время","б" to "будущее время","буд" to "будущее время")
    private val persons=mapOf("1" to "1-е лицо","2" to "2-е лицо","3" to "3-е лицо","13" to "1-е или 3-е лицо","23" to "2-е или 3-е лицо","123" to "1-е, 2-е или 3-е лицо")
    private val moods=mapOf("и" to "изъявительное наклонение","изъяв" to "изъявительное наклонение","ind" to "изъявительное наклонение","п" to "повелительное наклонение","повел" to "повелительное наклонение","imp" to "повелительное наклонение","с" to "сослагательное наклонение","сосл" to "сослагательное наклонение","kon" to "сослагательное наклонение","subj" to "сослагательное наклонение","н" to "инфинитив","inf" to "инфинитив")
    private val genders=mapOf("м" to "мужской род","ж" to "женский род","с" to "средний род")
    private val nounIndex=mapOf("м" to "мужской род, неодушевлённое","мо" to "мужской род, одушевлённое","ж" to "женский род, неодушевлённое","жо" to "женский род, одушевлённое","с" to "средний род, неодушевлённое","со" to "средний род, одушевлённое","мо-жо" to "общий род, одушевлённое","m a" to "мужской род, одушевлённое","m ina" to "мужской род, неодушевлённое","f a" to "женский род, одушевлённое","f ina" to "женский род, неодушевлённое","n a" to "средний род, одушевлённое","n ina" to "средний род, неодушевлённое")
    private fun lemma(raw:String?):String?=raw?.substringBefore('#')?.let(::normalizeWord)
    // Do not collapse conflicting named/positional language flags to a null/default-Russian value.
    private fun foreignLanguage(t:Template,index:Int?=null):Boolean = listOfNotNull(
        t.named["язык"],t.named["lang"],index?.let{t.named[it.toString()]},index?.let{t.positional.getOrNull(it-1)}
    ).any{it.isNotBlank()&&it!="ru"}
    private fun parseMorphology(t:Template):String? {
        val facts=mutableListOf<String>()
        when {
            t.name=="сущ-ru" -> {
                facts.add("Существительное")
                val tokens=t.param("индекс",2)?.split(Regex("\\s+")) ?: emptyList()
                val marker=if(tokens.size>=2 && tokens.take(2).joinToString(" ") in nounIndex)tokens.take(2).joinToString(" ")else tokens.firstOrNull()
                nounIndex[marker]?.let{facts.add(it)}
                lemma(t.param("слово",1))?.let{facts.add("Лемма: $it")}
            }
            t.name=="сущ ru" || t.name.startsWith("сущ ru ") -> {
                facts.add("Существительное")
                nounIndex[t.name.removePrefix("сущ ru ").split(' ').take(2).joinToString(" ")]?.let{facts.add(it)}
            }
            t.name=="форма-сущ" -> {
                if(foreignLanguage(t,7))return null
                facts.add("Форма существительного")
                lemma(t.param("база",1))?.let{facts.add("Лемма: $it")}
                cases[t.param("падеж",2)]?.let{facts.add("Падеж: $it")}
                numbers[t.param("число",3)]?.let{facts.add(it)}
            }
            t.name=="форма-прил" -> {
                if(foreignLanguage(t))return null
                facts.add("Форма прилагательного")
                lemma(t.param("база",1))?.let{facts.add("Лемма: $it")}
                genders[t.param("род",2)]?.let{facts.add(it)}
                if(t.param("род",2)=="мн" || t.named["мн"]=="1")facts.add("множественное число")
                if(t.param("кр",3) in setOf("1","кр"))facts.add("краткая форма")
                cases[t.param("падеж",4)]?.let{facts.add("Падеж: $it")}
            }
            t.name=="форма-гл" -> {
                if(foreignLanguage(t))return null
                facts.add(when{t.named["деепр"]=="1"->"Деепричастие";t.named["прич"]=="1"->"Причастие";else->"Форма глагола"})
                lemma(t.param("база",1))?.let{facts.add("Лемма: $it")}
                val tense=tenses[t.param("время",2)]
                tense?.let{facts.add(it)}
                if(tense=="прошедшее время")genders[t.param("род",3)]?.let{facts.add(it)}
                else if(tense!=null)persons[t.param("лицо",4)]?.let{facts.add(it)}
                numbers[t.param("число",5)]?.let{facts.add(it)}
                moods[t.param("накл",6)]?.let{facts.add(it)}
            }
            t.name=="форма-прич" || t.name=="форма-мест" || t.name=="форма-числ" -> {
                if(foreignLanguage(t,if(t.name=="форма-прич")7 else null))return null
                // The name explicitly identifies the form; no undocumented grammatical flags.
                facts.add(when(t.name){"форма-прич"->"Форма причастия";"форма-мест"->"Форма местоимения";else->"Форма числительного"})
            }
            t.name=="прил ru" || t.name.startsWith("прил ru ") || t.name=="прил-ru" -> facts.add("Прилагательное")
            t.name=="гл ru" || t.name.startsWith("гл ru ") || t.name=="гл-ru" -> facts.add("Глагол")
            else -> return null
        }
        return facts.joinToString(" · ")
    }
}
