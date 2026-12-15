package ru.teacher.helper

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration

data class Analysis(
    val text: AnnotatedString,
    val errors: List<Pair<String, List<String>>>,
    val ambiguous: List<Pair<String, String>>,
)

/** Ставит ударения и находит орфографические ошибки по локальным словарям. */
object Analyzer {
    private val WORD = Regex("[А-Яа-яЁё]+(?:-[А-Яа-яЁё]+)*")
    private val RED = SpanStyle(color = Color(0xFFF28B82), textDecoration = TextDecoration.Underline)
    private val YELLOW = SpanStyle(color = Color(0xFFFDD663))
    private val BLUE = SpanStyle(color = Color(0xFF8AB4F8), fontWeight = FontWeight.Bold)
    private const val ACUTE = "\u0301"

    private fun mark(w: String, pos: Int): String {
        if (pos < 1 || pos > w.length) return w
        if (w[pos - 1].lowercaseChar() == 'ё') return w // ё всегда ударная
        return w.substring(0, pos) + ACUTE + w.substring(pos)
    }

    private fun sentenceStart(t: String, i: Int): Boolean {
        var j = i - 1
        while (j >= 0 && t[j].isWhitespace()) j--
        return j < 0 || t[j] in ".!?…:;\n\"«—-–(" 
    }

    fun run(text: String, doStress: Boolean, doSpell: Boolean): Analysis {
        val errs = LinkedHashMap<String, List<String>>()
        val amb = LinkedHashMap<String, String>()
        val b = AnnotatedString.Builder()
        var last = 0
        for (m in WORD.findAll(text)) {
            b.append(text.substring(last, m.range.first))
            val w = m.value
            var shown = w
            var style: SpanStyle? = null
            val known = !doSpell || w.length < 2 || Dict.known(w)
            if (!known) {
                val nameLike = w[0].isUpperCase() && !sentenceStart(text, m.range.first)
                if (nameLike) {
                    style = YELLOW
                } else {
                    style = RED
                    errs.getOrPut(w) { Dict.suggest(w) }
                }
            } else if (doStress) {
                val ps = Dict.stressPositions(w)
                if (ps.isNotEmpty()) {
                    shown = mark(w, ps[0])
                    if (ps.size > 1) {
                        amb[w] = ps.joinToString(" / ") { mark(w, it) }
                        style = BLUE
                    }
                }
            }
            if (style != null) b.withStyle(style) { append(shown) } else b.append(shown)
            last = m.range.last + 1
        }
        b.append(text.substring(last))
        return Analysis(b.toAnnotatedString(), errs.toList(), amb.toList())
    }
}
