package ru.teacher.helper

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale

/** Отсортированный (по байтам UTF-8) текстовый файл: строка = ключ[\tзначение]. Поиск бинарный, без загрузки в память. */
class SortedFile(private val buf: MappedByteBuffer) {
    private val size: Int = buf.capacity()
    internal val nativeBuffer: MappedByteBuffer get() = buf

    private fun lineStart(p: Int): Int {
        var i = p
        while (i > 0 && buf.get(i - 1) != NL) i--
        return i
    }

    private fun lineEnd(p: Int): Int {
        var i = p
        while (i < size && buf.get(i) != NL) i++
        return i
    }

    private fun cmp(start: Int, key: ByteArray): Int {
        var i = 0
        while (true) {
            var b = if (start + i < size) buf.get(start + i).toInt() and 0xFF else 10
            if (b == 9 || b == 10) b = 0
            val k = if (i < key.size) key[i].toInt() and 0xFF else 0
            if (b != k) return b - k
            if (b == 0) return 0
            i++
        }
    }

    /** Начало строки с данным ключом или -1 */
    fun find(key: String): Int {
        val kb = key.toByteArray(Charsets.UTF_8)
        var lo = 0
        var hi = size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val s = lineStart(mid)
            val c = cmp(s, kb)
            when {
                c == 0 -> return s
                c < 0 -> lo = lineEnd(s) + 1
                else -> hi = s
            }
        }
        return -1
    }

    fun contains(key: String) = find(key) >= 0

    /** Начало первой строки, ключ которой >= key (или размер файла, если таких нет). */
    fun lowerBound(key: ByteArray): Int {
        var lo = 0
        var hi = size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val s = lineStart(mid)
            if (cmp(s, key) < 0) lo = lineEnd(s) + 1 else hi = s
        }
        return minOf(lo, size)
    }

    /** Граница диапазона всех ключей с данным префиксом: [lowerBound(prefix), prefixEnd(prefix)). */
    fun prefixEnd(prefix: String): Int = lowerBound(prefix.toByteArray(Charsets.UTF_8) + 0xFF.toByte())

    val end: Int get() = size

    /** Начало следующей строки. */
    fun next(start: Int): Int = lineEnd(start) + 1

    /** Читает ключ строки (до табуляции) в буфер символов, возвращает длину. Кириллица, дефис и т.п. (BMP). */
    fun readKey(start: Int, out: CharArray): Int {
        var i = start
        var n = 0
        while (i < size && n < out.size) {
            val b = buf.get(i).toInt() and 0xFF
            if (b == 10 || b == 9) break
            when {
                b < 0x80 -> { out[n++] = b.toChar(); i++ }
                b < 0xE0 -> {
                    out[n++] = (((b and 0x1F) shl 6) or (buf.get(i + 1).toInt() and 0x3F)).toChar(); i += 2
                }
                b < 0xF0 -> {
                    out[n++] = (((b and 0x0F) shl 12) or ((buf.get(i + 1).toInt() and 0x3F) shl 6) or (buf.get(i + 2).toInt() and 0x3F)).toChar(); i += 3
                }
                else -> { out[n++] = '?'; i += 4 }
            }
        }
        if (n >= out.size && i < size) {
            val b = buf.get(i).toInt() and 0xFF
            if (b != 10 && b != 9) return -1 // слово не помещается в буфер
        }
        return n
    }

    fun line(start: Int): String {
        val e = lineEnd(start)
        val a = ByteArray(e - start) { buf.get(start + it) }
        return String(a, Charsets.UTF_8)
    }

    companion object {
        private const val NL: Byte = 10
    }
}

object Dict {
    private val RU = Locale("ru")

    private lateinit var words: SortedFile
    private lateinit var stress: SortedFile
    private lateinit var freqs: SortedFile
    private lateinit var morph: SortedFile
    // Optional full morphology; memory-mapped, never copied or decompressed at startup.
    internal var morphologyData: MappedByteBuffer? = null
        private set
    @Volatile
    var ready = false
        private set

    /** При первом запуске копирует словари из ресурсов приложения во внутреннюю память. */
    private val SIZES = mapOf("words.txt" to 36705857L, "stress.txt" to 12463864L, "freq.txt" to 6724397L, "morph.txt" to 11301240L)

    /** Словари лежат в APK без сжатия и читаются прямо оттуда: копировать ничего не нужно. */
    @Synchronized fun init(ctx: Context, onProgress: (Int) -> Unit = {}) {
        if (ready) return
        // Only exact dictionary migration files may be removed; other temporary user files are not ours.
        onProgress(1)
        var copied = 0L
        val total = SIZES.values.sum()
        fun map(name: String): MappedByteBuffer {
            try {
                ctx.assets.openFd(name).use { fd ->
                    val mapped=FileInputStream(fd.fileDescriptor).channel.map(
                        FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength,
                    )
                    File(ctx.filesDir,"d1_$name").delete()
                    File(ctx.filesDir,"d2_$name").delete()
                    File(ctx.filesDir,"d2_$name.partial").delete()
                    return mapped
                }
            } catch (e: FileNotFoundException) {
                // запасной путь: файл в APK сжат, тогда один раз копируем во внутреннюю память
                val out = File(ctx.filesDir, "d2_$name")
                if (!out.exists() || out.length() != SIZES[name]) {
                    val tmp=File(ctx.filesDir,"d2_$name.partial")
                    try {
                        ctx.assets.open(name).use { i ->
                            tmp.outputStream().use { o ->
                                val b = ByteArray(65536)
                                while (true) {
                                    val n = i.read(b)
                                    if (n < 0) break
                                    if (n == 0) continue
                                    o.write(b, 0, n)
                                    copied += n
                                    onProgress((copied * 100 / total).toInt().coerceIn(1, 99))
                                }
                                o.fd.sync()
                            }
                        }
                        check(tmp.length()==SIZES[name]){"Неполный словарь $name"}
                        check(tmp.renameTo(out)){"Не удалось сохранить словарь $name"}
                    } finally {tmp.delete()}
                }
                return RandomAccessFile(out, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
            }
        }
        words = SortedFile(map("words.txt"))
        onProgress(60)
        stress = SortedFile(map("stress.txt"))
        onProgress(85)
        freqs = SortedFile(map("freq.txt"))
        morph = SortedFile(map("morph.txt"))
        // Missing/unsupported/compressed supplementary asset must not break ordinary dictionaries.
        morphologyData = try {
            ctx.assets.openFd("morphology-v1.morph").use { fd ->
                if(fd.declaredLength != 7494174L) null else
                    FileInputStream(fd.fileDescriptor).use { stream ->
                        stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                    }
            }
        } catch (_: java.io.IOException) { null }
          catch (_: IllegalArgumentException) { null }
          catch (_: SecurityException) { null }
        ready = true
        onProgress(100)
    }

    fun exactKnown(word:String):Boolean=ready&&words.contains(word.lowercase(RU))
    fun known(word: String): Boolean {
        if(!ready)return false
        val l = word.lowercase(RU)
        if (words.contains(l)) return true
        if ('-' in l) return l.split('-').all { it.isEmpty() || words.contains(it) }
        return false
    }

    /** Варианты исправления слова: похожие слова с учётом типичных ошибок, а также слитное написание двух слов. */
    private val suggestionCache=BoundedLookupCache<Pair<String,Int>,List<String>>(256)
    private val patternCache=BoundedLookupCache<Pair<String,Int>,List<String>>(256)
    fun suggest(word: String, max: Int = 6): List<String> {
        if(!ready || word.length !in 2..64 || max<=0)return emptyList()
        val l = word.lowercase(RU)
        return suggestionCache.getOrCompute(l to max.coerceAtMost(64)){
            if ('-' !in l) Suggester.suggest(words, stress, l, max.coerceAtMost(64))
            else {
                val parts=l.split('-')
                val bad=parts.indexOfFirst{it.isNotEmpty()&&!words.contains(it)}
                if(bad<0) emptyList() else Suggester.suggest(words,stress,parts[bad],max.coerceAtMost(64)).filter{' ' !in it}
                    .map{s->parts.mapIndexed{i,p->if(i==bad)s else p}.joinToString("-")}
            }
        }
    }

    /** Как часто слово встречается в русских текстах (0 — нет в частотном словаре). */
    fun freq(word: String): Long {
        if (!ready) return 0
        val s = freqs.find(word.lowercase(RU))
        if (s < 0) return 0
        val ln = freqs.line(s)
        val t = ln.indexOf('\t')
        return if (t < 0) 0 else ln.substring(t + 1).trim().toLongOrNull() ?: 0
    }

    /** Есть ли в словаре хоть одно слово, начинающееся с prefix (поиск по основе слова). */
    fun hasPrefix(prefix: String): Boolean {
        val p = prefix.lowercase(RU)
        if (!ready || p.isEmpty()) return false
        return words.lowerBound(p.toByteArray(Charsets.UTF_8)) < words.prefixEnd(p)
    }

    /** Слово есть в словаре ударений (обычная, не редкая лексика). */
    fun isCommon(word: String): Boolean = ready && stress.contains(word.lowercase(RU))

    /** Подбор слов по шаблону: '?' — одна пропущенная буква, например «к?рта» → карта, корта, курта. */
    fun matchPattern(pattern: String, max: Int = 16): List<String> {
        if(!ready||pattern.length !in 1..64||max<=0)return emptyList()
        val key=pattern.lowercase(RU) to max.coerceAtMost(64)
        return patternCache.getOrCompute(key){Suggester.matchPattern(words,stress,key.first,key.second)}
    }

    /** Позиции ударения: ударение стоит после символа с этим номером (1 = после первой буквы). Пусто, если слова нет в базе. */
    fun stressPositions(word: String): List<Int> {
        if(!ready)return emptyList()
        val s = stress.find(word.lowercase(RU))
        if (s < 0) return emptyList()
        val ln = stress.line(s)
        val t = ln.indexOf('\t')
        if (t < 0) return emptyList()
        return ln.substring(t + 1).split(',').mapNotNull { it.trim().toIntOrNull() }
    }

    /** Метки из OpenCorpora: V — глагол, G — деепричастие, O — возможна и другая часть речи. */
    fun pos(word: String): String {
        if(!ready)return ""
        val s = morph.find(word.lowercase(RU))
        return if (s < 0) "" else morph.line(s).substringAfter('\t', "")
    }
}
