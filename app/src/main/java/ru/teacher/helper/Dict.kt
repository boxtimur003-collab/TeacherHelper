package ru.teacher.helper

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.zip.GZIPInputStream

/** Отсортированный (по байтам UTF-8) текстовый файл: строка = ключ[\tзначение]. Поиск бинарный, без загрузки в память. */
class SortedFile(file: File) {
    private val buf: MappedByteBuffer =
        RandomAccessFile(file, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
    private val size: Int = buf.capacity()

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
    private const val DATA_VERSION = 1
    private const val ALPHA = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"
    private val RU = Locale("ru")

    private lateinit var words: SortedFile
    private lateinit var stress: SortedFile
    @Volatile
    var ready = false
        private set

    /** При первом запуске копирует словари из ресурсов приложения во внутреннюю память. */
    private const val WORDS_SIZE = 36705857L
    private const val STRESS_SIZE = 12463864L

    /** Копирует словари при первом запуске; onProgress получает 0..100. */
    fun init(ctx: Context, onProgress: (Int) -> Unit = {}) {
        if (ready) return
        val total = WORDS_SIZE + STRESS_SIZE
        var done = 0L
        var last = -1
        fun prepare(name: String): File {
            val out = File(ctx.filesDir, "d${DATA_VERSION}_$name")
            if (out.exists() && out.length() > 0L) {
                done += out.length()
                return out
            }
            val tmp = File(ctx.filesDir, "$name.tmp")
            ctx.assets.open("$name.gz").use { i ->
                GZIPInputStream(i, 65536).use { g ->
                    tmp.outputStream().use { o ->
                        val b = ByteArray(65536)
                        while (true) {
                            val n = g.read(b)
                            if (n <= 0) break
                            o.write(b, 0, n)
                            done += n
                            val p = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (p != last) { last = p; onProgress(p) }
                        }
                    }
                }
            }
            tmp.renameTo(out)
            return out
        }
        words = SortedFile(prepare("words.txt"))
        stress = SortedFile(prepare("stress.txt"))
        onProgress(100)
        ready = true
    }

    fun known(word: String): Boolean {
        val l = word.lowercase(RU)
        if (words.contains(l)) return true
        if ('-' in l) return l.split('-').all { it.isEmpty() || words.contains(it) }
        return false
    }

    /** Варианты исправления: слова на расстоянии одной правки. */
    fun suggest(word: String, max: Int = 4): List<String> {
        val l = word.lowercase(RU)
        if (l.length > 25) return emptyList()
        val out = LinkedHashSet<String>()
        fun t(c: String) {
            if (c.isNotEmpty() && c != l && words.contains(c)) out.add(c)
        }
        for (i in l.indices) t(l.removeRange(i, i + 1))
        for (i in 0 until l.length - 1) {
            val a = l.toCharArray()
            val x = a[i]; a[i] = a[i + 1]; a[i + 1] = x
            t(String(a))
        }
        for (i in l.indices) for (c in ALPHA) if (c != l[i]) {
            val a = l.toCharArray(); a[i] = c; t(String(a))
        }
        for (i in 0..l.length) for (c in ALPHA) t(l.substring(0, i) + c + l.substring(i))
        return out.take(max)
    }

    /** Позиции ударения: ударение стоит после символа с этим номером (1 = после первой буквы). Пусто, если слова нет в базе. */
    fun stressPositions(word: String): List<Int> {
        val s = stress.find(word.lowercase(RU))
        if (s < 0) return emptyList()
        val ln = stress.line(s)
        val t = ln.indexOf('\t')
        if (t < 0) return emptyList()
        return ln.substring(t + 1).split(',').mapNotNull { it.trim().toIntOrNull() }
    }
}
