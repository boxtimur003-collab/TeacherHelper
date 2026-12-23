package ru.teacher.helper

import java.util.Locale

/**
 * Подбор слов по словарю: похожие слова (с учётом типичных орфографических ошибок)
 * и поиск по шаблону с пропущенными буквами. Работает прямо по отсортированному файлу словаря.
 *
 * Стоимости правок удвоены, чтобы «дешёвые» ошибки (о/а, двойные согласные, з/с…) стоили 1, а обычные — 2.
 */
object Suggester {
    private val RU = Locale("ru")
    private const val MAXW = 40

    // пары букв, которые часто путают на письме: замена стоит дёшево
    private val CONFUSED: Set<Int> = buildSet {
        for (p in listOf("ао", "еи", "ея", "иы", "эе", "её", "оё", "зс", "дт", "бп", "вф", "гк", "жш", "ъь", "чщ", "шщ", "ий")) {
            add((p[0].code shl 16) or p[1].code)
            add((p[1].code shl 16) or p[0].code)
        }
    }

    private fun sub(a: Char, b: Char): Int =
        if (a == b) 0 else if (CONFUSED.contains((a.code shl 16) or b.code)) 1 else 2

    /** Лишняя (по сравнению с введённым) буква в слове словаря: удвоение и ь/ъ — дёшево. */
    private fun insCost(w: CharArray, i: Int): Int {
        val c = w[i - 1]
        return if ((i >= 2 && w[i - 2] == c) || c == 'ь' || c == 'ъ') 1 else 2
    }

    private fun maxCostFor(n: Int) = when {
        n <= 3 -> 2
        n <= 5 -> 4
        n <= 7 -> 5
        else -> 6
    }

    /**
     * Все слова словаря из диапазона [from, to) со стоимостью правок <= maxCost.
     * Файл отсортирован, поэтому идём по словам подряд, переиспользуем строки таблицы общего префикса
     * и перепрыгиваем целые ветки, где расстояние уже слишком велико.
     */
    private fun fuzzy(words: SortedFile, q: CharArray, maxCost: Int, from: Int, to: Int, out: MutableMap<String, Int>, cap: Int) {
        // C++ processes the mapped file directly; the Kotlin implementation remains a safe fallback.
        NativeCore.fuzzy(words.nativeBuffer, String(q), maxCost, from, to, out.keys.toTypedArray(), cap)?.let { hits ->
            for (hit in hits) out[hit.substring(1)] = hit[0].code - 1
            return
        }
        val n = q.size
        val del = IntArray(n + 1)
        for (j in 1..n) del[j] = if ((j >= 2 && q[j - 1] == q[j - 2]) || q[j - 1] == 'ь' || q[j - 1] == 'ъ') 1 else 2
        val rows = Array(MAXW + 1) { IntArray(n + 1) }
        for (j in 1..n) rows[0][j] = rows[0][j - 1] + del[j]
        val cur = CharArray(MAXW)
        val prev = CharArray(MAXW)
        var prevLen = 0
        var pos = from
        while (pos < to && out.size < cap) {
            val m = words.readKey(pos, cur)
            if (m < 0) { pos = words.next(pos); prevLen = 0; continue }
            var cp = 0
            while (cp < m && cp < prevLen && cur[cp] == prev[cp]) cp++
            var pruneAt = -1
            var i = cp + 1
            while (i <= m) {
                val r = rows[i]
                val p1 = rows[i - 1]
                val ins = insCost(cur, i)
                r[0] = p1[0] + ins
                var mn = r[0]
                for (j in 1..n) {
                    var v = p1[j - 1] + sub(cur[i - 1], q[j - 1])
                    val a = p1[j] + ins
                    if (a < v) v = a
                    val b = r[j - 1] + del[j]
                    if (b < v) v = b
                    if (i >= 2 && j >= 2 && cur[i - 1] == q[j - 2] && cur[i - 2] == q[j - 1]) {
                        val t = rows[i - 2][j - 2] + 2
                        if (t < v) v = t
                    }
                    r[j] = v
                    if (v < mn) mn = v
                }
                // с учётом перестановки соседних букв путь может «перескочить» строку i, поэтому смотрим и на i-1
                var lowest = mn
                if (i >= 2) {
                    var mn1 = Int.MAX_VALUE
                    for (j in 0..n) if (rows[i - 1][j] < mn1) mn1 = rows[i - 1][j]
                    if (mn1 < lowest) lowest = mn1
                }
                if (lowest > maxCost || i - n > maxCost) { pruneAt = i; break }
                i++
            }
            if (pruneAt > 0) {
                System.arraycopy(cur, 0, prev, 0, pruneAt)
                prevLen = pruneAt
                pos = words.prefixEnd(String(cur, 0, pruneAt))
                continue
            }
            if (rows[m][n] <= maxCost) out[String(cur, 0, m)] = rows[m][n]
            System.arraycopy(cur, 0, prev, 0, m)
            prevLen = m
            pos = words.next(pos)
        }
    }

    private val SINGLE = setOf("в", "и", "к", "о", "с", "у", "а", "я")

    /** Варианты исправления слова: от самых вероятных к менее вероятным. */
    fun suggest(words: SortedFile, stress: SortedFile, word: String, max: Int = 6): List<String> {
        val l = word.lowercase(RU)
        val n = l.length
        if (n < 2 || n > 30) return emptyList()
        val q = l.toCharArray()
        val maxCost = maxCostFor(n)
        val found = LinkedHashMap<String, Int>()

        // 1) исправления в пределах слов на ту же первую букву; допуск правок растёт постепенно,
        //    поэтому частые опечатки находятся почти мгновенно, а тяжёлый поиск запускается только при нужде
        // первые буквы, которые можно перепутать (з/с, д/т, а/о…), тоже проверяем: «сдесь» → «здесь»
        val starts = listOf(l[0]) + CONFUSED.filter { (it shr 16) == l[0].code }.map { (it and 0xFFFF).toChar() }
        val ranges = starts.map { c ->
            val k = c.toString()
            words.lowerBound(k.toByteArray(Charsets.UTF_8)) to words.prefixEnd(k)
        }
        val commonCache = HashMap<String, Boolean>()
        fun isCommon(w: String) = commonCache.getOrPut(w) { stress.contains(w) }
        fun good(limit: Int) = found.count { (w, c) -> c + (if (isCommon(w)) 0 else 2) <= limit && w != l }
        var budget = 2
        while (true) {
            for ((from, to) in ranges) fuzzy(words, q, budget, from, to, found, 5000)
            if (good(budget) >= 3 || budget >= maxCost) break
            budget = minOf(budget + 2, maxCost)
        }
        // 2) если мало — ищем по всему словарю (ошибка могла быть в первой букве)
        if (good(maxCost) < 3) {
            fuzzy(words, q, minOf(maxCost, 4), 0, words.end, found, 8000)
        }
        found.remove(l)

        val scored = ArrayList<Triple<String, Int, Int>>() // слово, оценка, разница длин
        for ((w, c) in found) {
            if (w.length < 2 || '-' in w) continue
            val common = isCommon(w)
            scored.add(Triple(w, c + (if (common) 0 else 2), Math.abs(w.length - n)))
        }
        // 3) слитное написание двух слов: «вдоме» → «в доме». Обе части должны быть настоящими словами:
        //    частыми (есть в словаре ударений) или достаточно длинными, чтобы не поймать словарный мусор
        if (n >= 4) {
            for (k in 1 until n) {
                val a = l.substring(0, k)
                val b = l.substring(k)
                val sa = if (a.length == 1) a in SINGLE else stress.contains(a)
                val sb = if (b.length == 1) b in SINGLE else stress.contains(b)
                val okA = sa || (a.length >= 6 && words.contains(a))
                val okB = sb || (b.length >= 6 && words.contains(b))
                if (okA && okB && (a.length > 1 || b.length > 1)) scored.add(Triple("$a $b", if (sa && sb) 2 else 3, 0))
            }
        }
        scored.sortWith(compareBy<Triple<String, Int, Int>>({ it.second }, { it.third }, { it.first }))
        return scored.map { it.first }.distinct().take(max)
    }

    /**
     * Подбор слов по шаблону. В pattern каждая '?' — одна неизвестная буква, остальное — буквы как есть.
     * Сначала показываются обычные слова (те, что есть в словаре ударений), потом редкие формы.
     */
    fun matchPattern(words: SortedFile, stress: SortedFile, pattern: String, max: Int = 12): List<String> {
        val p = pattern.lowercase(RU).toCharArray()
        if (p.isEmpty() || p.size >= MAXW || p.none { it == '?' }) return emptyList()
        val firstWild = p.indexOf('?')
        val prefix = String(p, 0, firstWild)
        val from: Int
        val to: Int
        if (prefix.isEmpty()) { from = 0; to = words.end } else {
            from = words.lowerBound(prefix.toByteArray(Charsets.UTF_8)); to = words.prefixEnd(prefix)
        }
        NativeCore.pattern(words.nativeBuffer, String(p), from, to)?.let { hits ->
            val (common, rare) = hits.partition { stress.contains(it) }
            return (common + rare).take(max)
        }
        val buf = CharArray(MAXW)
        val res = ArrayList<String>()
        var pos = from
        while (pos < to && res.size < 3000) {
            val m = words.readKey(pos, buf)
            if (m == p.size) {
                var ok = true
                for (i in 0 until m) {
                    val c = buf[i]
                    if (p[i] == '?') { if (!((c in 'а'..'я') || c == 'ё')) { ok = false; break } } else if (c != p[i]) { ok = false; break }
                }
                if (ok) res.add(String(buf, 0, m))
            }
            pos = words.next(pos)
        }
        val (common, rare) = res.partition { stress.contains(it) }
        return (common + rare).take(max)
    }
}
