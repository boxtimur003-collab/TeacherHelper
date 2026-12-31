package ru.teacher.helper

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration

/** Вариант слова: word — как подставить в текст, label — как показать (с ударением). */
data class Sug(val word: String, val label: String)

data class Analysis(
    val text: AnnotatedString,
    val errors: List<Pair<String, List<Sug>>>,
    val ambiguous: List<Pair<String, String>>,
    /** Слова с пропущенными буквами («к.рта», «в…сна», «з_мля») и подобранные для них слова. */
    val patterns: List<Pair<String, List<Sug>>> = emptyList(),
    /** Готовый ответ (режим «Ответ» или ИИ-агент): показывается вместо разбора. */
    val answer: String? = null,
    /** Разбор к ответу: слово → буква. */
    val details: String? = null,
    /** Короткий ответ: «1 и», «2 ы», «3 -»; для кнопки «Ответ». */
    val brief: String? = null,
    val wordSteps: List<Solver.WordStep> = emptyList(),
    /** Введённое ударение и единственный другой вариант локального словаря. */
    val stressIssues: List<Pair<String, String>> = emptyList(),
    /** Tokens containing both Cyrillic and Latin letters, left unchanged for manual review. */
    val mixedScriptWords: List<String> = emptyList(),
)

/** Ставит ударения, находит орфографические ошибки и подбирает слова по шаблону с пропущенными буквами. */
object Analyzer {
    private val WORD = Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*")
    // «слово-подобный» отрезок: буквы и знаки пропуска (точка, многоточие, подчёркивание)
    private val RUN = Regex("[А-Яа-яЁё._…]+(?:-[А-Яа-яЁё]+)*")
    // В текстовой проверке знак ударения относится к предыдущей букве, а не разделяет слово.
    // Исходные шаблоны для Solver.gapTokens не меняются.
    private val MARKED_WORD = Regex("[А-Яа-яЁё][А-Яа-яЁё\u0301]*(?:[-‑][А-Яа-яЁё][А-Яа-яЁё\u0301]*)*")
    private val MARKED_RUN = Regex("[А-Яа-яЁё._…\u0301]+(?:[-‑][А-Яа-яЁё\u0301]+)*")
    // Mixed OCR words are review-only. Keep compounds and explicit gaps together,
    // but do not merge ordinary single-dot punctuation or numbered task markers.
    private val MIXED_REVIEW_TOKEN = Regex("[A-Za-zА-Яа-яЁё0-9\u0301]+(?:(?:[-‑]|_+|\\.{2,}|…+)[A-Za-zА-Яа-яЁё0-9\u0301]+)*")
    private val RED = SpanStyle(color = Color(0xFFF28B82), textDecoration = TextDecoration.Underline)
    private val YELLOW = SpanStyle(color = Color(0xFFFDD663))
    private val BLUE = SpanStyle(color = Color(0xFF8AB4F8), fontWeight = FontWeight.Bold)
    private val GREEN = SpanStyle(color = Color(0xFF81C995), fontWeight = FontWeight.Bold)
    private const val ACUTE = "\u0301"

    private enum class Kind { WORD, PATTERN, WEAK, MIXED }

    /** WEAK — шаблон только с одиночными точками («к.рта»): точка может оказаться просто опечаткой, поэтому он считается шаблоном, только если что-то нашлось. */
    private class Tok(val start: Int, val end: Int, val kind: Kind)

    private fun isGap(c: Char) = c == '.' || c == '…' || c == '_'
    private fun isLetter(c: Char) = c in 'А'..'я' || c == 'Ё' || c == 'ё'

    private fun mark(w: String, pos: Int): String {
        if (!ReferenceLookup.validStressPosition(w,pos)) return w
        if (w[pos - 1].lowercaseChar() == 'ё') return w // ё всегда ударная
        return w.substring(0, pos) + ACUTE + w.substring(pos)
    }

    private fun suppliedStress(w: String): List<Int> = buildList {
        var letters = 0
        for (c in w) {
            if (c == '\u0301') add(letters) else letters++
        }
    }

    private fun sentenceStart(t: String, i: Int): Boolean {
        var j = i - 1
        while (j >= 0 && t[j].isWhitespace()) j--
        return j < 0 || t[j] in ".!?…:;\n\"«—-–("
    }

    /** Определяет, шаблон ли это: «к.рта», «в..сна», «з_мля». Возвращает тип или null. */
    private fun patternKind(core: String): Kind? {
        if (core.none { isGap(it) }) return null
        val letters = core.count { isLetter(it) }
        if (letters < 2) return null
        // заглавные буквы допустимы только в начале слова: «г.Москва», «ул.Ленина» — это не шаблоны
        var seenLetter = false
        for (c in core) {
            if (!isLetter(c)) continue
            if (seenLetter && c.isUpperCase()) return null
            seenLetter = true
        }
        // одиночные точки между буквами: «т.е.», «т.д.» и подобные сокращения шаблонами не считаем
        val onlySingleDots = core.none { it == '_' || it == '…' } && !core.contains("..")
        if (onlySingleDots) {
            if (letters < 3) return null
            if (core.split('.').all { it.length <= 1 }) return null
            return Kind.WEAK
        }
        return Kind.PATTERN
    }

    private fun tokenize(text: String, includeStress: Boolean = false): List<Tok> {
        // Solver uses the unchanged legacy gap tokenizer. Only review/replacement
        // recognizes mixed-script spans, and never sends them to the dictionary.
        if (!includeStress) return tokenizeRuns(text, false)
        val mixed = MIXED_REVIEW_TOKEN.findAll(text).filter { match ->
            match.value.any(::isLetter) && match.value.any { it in 'A'..'Z' || it in 'a'..'z' }
        }.toList()
        if (mixed.isEmpty()) return tokenizeRuns(text, true)
        val result = ArrayList<Tok>()
        var cursor = 0
        fun ordinary(until: Int) {
            if (until <= cursor) return
            tokenizeRuns(text.substring(cursor, until), true).forEach {
                result.add(Tok(cursor + it.start, cursor + it.end, it.kind))
            }
        }
        for (match in mixed) {
            ordinary(match.range.first)
            cursor = match.range.last + 1
            result.add(Tok(match.range.first, cursor, Kind.MIXED))
        }
        ordinary(text.length)
        return result
    }

    private fun tokenizeRuns(text: String, includeStress: Boolean): List<Tok> {
        val res = ArrayList<Tok>()
        val runs = if (includeStress) MARKED_RUN else RUN
        val words = if (includeStress) MARKED_WORD else WORD
        for (m in runs.findAll(text)) {
            val origA = m.range.first
            var a = origA
            var b = m.range.last + 1
            // точки и многоточие по краям — это обычная пунктуация; по краям пропуском считается только «_»
            while (a < b && (text[a] == '.' || text[a] == '…')) a++
            while (b > a && (text[b - 1] == '.' || text[b - 1] == '…')) b--
            if (a >= b) continue
            val core = text.substring(a, b)
            var k = patternKind(core)
            var start = a
            // «..дравница», «…доровье»: пропуск в начале слова (два знака и больше, либо многоточие)
            val lead = text.substring(origA, a)
            if (k == null && lead.isNotEmpty() && (lead.length >= 2 || lead.contains('…'))) {
                if (patternKind(lead + core) != null) { k = Kind.WEAK; start = origA }
            }
            if (k != null) {
                res.add(Tok(start, b, k))
            } else {
                for (w in words.findAll(core)) res.add(Tok(a + w.range.first, a + w.range.last + 1, Kind.WORD))
            }
        }
        return res
    }

    /** Подбирает слова под шаблон: каждый пропуск — одна буква; если не нашлось, то каждый знак пропуска — отдельная буква. */
    private fun findPattern(core: String): List<String> = searchGap(core, 16).second

    /** Shared decision input for display/replacement: a weak token with matches
     * is a real worksheet gap; one without matches is shown as separate words. */
    private fun markedPatternCandidates(core:String):List<String> =
        findPattern(core.replace(ACUTE,"").replace('‑','-'))


    /** Возвращает использованный шаблон (с '?' на месте пропусков) и найденные слова. */
    fun searchGap(core: String, max: Int): Pair<String, List<String>> {
        val one = StringBuilder()
        val each = StringBuilder()
        var i = 0
        while (i < core.length) {
            val c = core[i]
            if (isGap(c)) {
                var j = i
                while (j < core.length && isGap(core[j])) j++
                one.append('?')
                repeat(j - i) { each.append('?') }
                i = j
            } else {
                one.append(c); each.append(c); i++
            }
        }
        val r = Dict.matchPattern(one.toString(), max)
        if (r.isNotEmpty() || each.toString() == one.toString() || each.count { it == '?' } > 4) return one.toString() to r
        return each.toString() to Dict.matchPattern(each.toString(), max)
    }

    /** Слова с пропусками: (начало, конец, текст) — только те, для которых нашёлся хотя бы один вариант. */
    fun gapTokens(text: String): List<Triple<Int, Int, String>> =
        tokenize(text).filter { it.kind != Kind.WORD }.map { Triple(it.start, it.end, text.substring(it.start, it.end)) }

    fun caseLike(orig: String, cand: String): String = matchCase(orig, cand)

    fun answerOnly(text: String, answer: String) = Analysis(AnnotatedString(text), emptyList(), emptyList(), emptyList(), answer, null)

    private fun matchCase(orig: String, cand: String): String {
        val letters = orig.filter { isLetter(it) }
        if (letters.isEmpty() || cand.isEmpty()) return cand
        if (letters.length > 1 && letters.all { it.isUpperCase() }) return cand.uppercase()
        if (letters[0].isUpperCase()) return cand.substring(0, 1).uppercase() + cand.substring(1)
        return cand
    }

    private fun toSugs(orig: String, cands: List<String>, doStress: Boolean): List<Sug> = cands.map { c ->
        val w = matchCase(orig, c)
        var label = w
        if (doStress && ' ' !in w) {
            val ps = Dict.stressPositions(w)
            if (ps.isNotEmpty()&&!ReferenceLookup.hasInvalidStressPosition(w,ps)) label = mark(w, ps[0])
        }
        Sug(w, label)
    }

    fun run(text: String, doStress: Boolean, doSpell: Boolean, doSolve: Boolean = false, explainWords: Boolean = false): Analysis {
        if (doSolve) {
            val r = Solver.run(text)
            if (r != null) return Analysis(AnnotatedString(text), emptyList(), emptyList(), emptyList(), r.answer, r.details, r.brief, wordSteps = if(explainWords)r.wordSteps else emptyList())
        }
        val errs = LinkedHashMap<String, List<Sug>>()
        val amb = LinkedHashMap<String, String>()
        val pats = LinkedHashMap<String, List<Sug>>()
        val stressIssues = LinkedHashMap<String, String>()
        val mixedScriptWords = LinkedHashSet<String>()
        val wordSteps=ArrayList<Solver.WordStep>()
        val b = AnnotatedString.Builder()
        var last = 0

        fun emitWord(w: String, start: Int) {
            var shown = w
            var style: SpanStyle? = null
            val plain = w.replace(ACUTE, "")
            val marked = plain != w
            val dictionaryWord = plain.replace('‑','-')
            val known = !doSpell || plain.length < 2 || Dict.known(dictionaryWord)
            var ps:List<Int> = emptyList()
            var suppliedMismatch = false
            var invalidReference = false
            if (!known) {
                val nameLike = plain[0].isUpperCase() && !sentenceStart(text, start)
                if (nameLike) {
                    style = YELLOW
                } else {
                    style = RED
                    errs.getOrPut(w) { toSugs(w, Dict.suggest(dictionaryWord), doStress) }
                }
            } else if (doStress) {
                ps = Dict.stressPositions(dictionaryWord)
                invalidReference = ReferenceLookup.hasInvalidStressPosition(plain,ps)
                if(invalidReference){
                    // Do not infer the correct stress even if one of several positions is valid.
                    // Preserve both unmarked and explicitly marked input exactly.
                    style=YELLOW
                } else if (ps.isNotEmpty()) {
                    val expected = mark(plain, ps[0])
                    // Ничего не исправляем молча: уже введённое ударение сохраняется в отображаемом тексте.
                    if (!marked) shown = expected
                    if (ps.size > 1) {
                        amb[w] = ps.joinToString(" / ") { mark(plain, it) }
                        style = BLUE
                    } else if(marked) {
                        if (suppliedStress(w) != ps) {
                            suppliedMismatch = true
                            stressIssues[w] = expected
                            style = YELLOW
                        }
                    }
                }
            }
            if(explainWords){
                val notes=ArrayList<String>()
                if(doSpell){
                    notes += when {
                        plain.length<2 -> "Короткая форма не проверялась на написание."
                        known && Dict.exactKnown(dictionaryWord) -> "Точная форма есть в локальном словаре. Это не проверка уместности в контексте."
                        known -> "Составная форма принята по используемым словарным правилам; сверьте написание целиком."
                        else -> "Точная форма не найдена: это не обязательно ошибка (например, имя или редкое слово)."
                    }
                }else notes += "Написание не проверялось."
                if(doStress){
                    notes += when {
                        !known -> "Ударение не определялось для неизвестной формы."
                        invalidReference -> "Позиция в локальном словаре непригодна для проверки ударения. Исходный текст сохранён; сверьте по другому словарю."
                        ps.size>1 -> "В локальном словаре несколько ударений: ${ps.joinToString(" / "){mark(plain,it)}}. Нужен контекст."
                        suppliedMismatch -> "Введённое ударение не совпадает с единственным вариантом локального словаря: ${mark(plain,ps[0])}. Исходный текст сохранён."
                        ps.size==1 && marked -> "Введённое ударение совпадает с локальным словарём: ${mark(plain,ps[0])}."
                        ps.size==1 -> "Ударение по локальному словарю: ${mark(plain,ps[0])}."
                        else -> "Нет данных об ударении."
                    }
                }else notes += "Ударение не проверялось."
                val suggestions=errs[w].orEmpty().take(6).joinToString(" / "){it.label}
                if(suggestions.isNotBlank()) notes += "Возможные формы: $suggestions."
                wordSteps.add(Solver.WordStep(w, if(ps.size==1 && !invalidReference)mark(plain,ps[0]) else "",notes.joinToString(" ")))
            }
            if (style != null) b.withStyle(style) { append(shown) } else b.append(shown)
        }

        for (t in tokenize(text, includeStress = true)) {
            b.append(text.substring(last, t.start))
            last = t.end
            val w = text.substring(t.start, t.end)
            if (t.kind == Kind.MIXED) {
                mixedScriptWords.add(w)
                b.withStyle(YELLOW) { append(w) }
                if (explainWords) wordSteps.add(Solver.WordStep(w, "",
                    "Смешаны кириллица и латиница. Автоматический словарный разбор пропущен. Сверьте исходный текст или фото; это не обязательно ошибка."))
                continue
            }
            if (t.kind == Kind.WORD) {
                emitWord(w, t.start)
                continue
            }
            val found = markedPatternCandidates(w)
            if (found.isNotEmpty() || t.kind == Kind.PATTERN) {
                pats.getOrPut(w) { toSugs(w, found, doStress) }
                if(explainWords){
                    val outcome=found.take(6).joinToString(" / "){matchCase(w,it)}.ifEmpty{"Не определено"}
                    val reason=(if(found.isEmpty()) "Локальная база не дала подходящих форм. Проверьте пропуск." else "Найдены формы по шаблону пропуска в локальной базе; правильный выбор зависит от контекста и правила.") + if(ACUTE in w) " При подборе по шаблону знак ударения не учитывался." else ""
                    wordSteps.add(Solver.WordStep(w,outcome,reason,found.singleOrNull()?.let{matchCase(w,it)}))
                }
                b.withStyle(GREEN) { append(w) }
            } else {
                // «слабый» шаблон без находок — обычный текст
                var l2 = 0
                for (m in MARKED_WORD.findAll(w)) {
                    b.append(w.substring(l2, m.range.first))
                    emitWord(m.value, t.start + m.range.first)
                    l2 = m.range.last + 1
                }
                b.append(w.substring(l2))
            }
        }
        b.append(text.substring(last))
        return Analysis(b.toAnnotatedString(), errs.toList(), amb.toList(), pats.toList(), wordSteps=wordSteps, stressIssues=stressIssues.toList(), mixedScriptWords=mixedScriptWords.toList())
    }

    /** Заменяет в тексте все вхождения слова (или шаблона) from на to; части других слов не затрагиваются. */
    fun replaceToken(text: String, from: String, to: String): String {
        val sb = StringBuilder()
        var last = 0
        for (t in tokenize(text, includeStress = true)) {
            if (t.kind == Kind.MIXED) continue
            val w = text.substring(t.start, t.end)
            if (w == from) {
                sb.append(text, last, t.start).append(to)
                last = t.end
            } else if (t.kind == Kind.WEAK) {
                // A strong gap is always one worksheet token. A weak gap with
                // dictionary matches is also shown as one token. Only the same
                // weak fallback displayed as ordinary words may be split here.
                val matches=MARKED_WORD.findAll(w).filter{it.value==from}.toList()
                if(matches.isNotEmpty()&&markedPatternCandidates(w).isEmpty()){
                    for(m in matches){
                        val s = t.start + m.range.first
                        sb.append(text, last, s).append(to)
                        last = t.start + m.range.last + 1
                    }
                }
            }
        }
        sb.append(text, last, text.length)
        return sb.toString()
    }
}
