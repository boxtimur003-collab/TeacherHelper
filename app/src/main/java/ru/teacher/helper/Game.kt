package ru.teacher.helper

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


/** «Ударник»: нажмите на ударную гласную. Слово с ошибкой вернётся через три хода. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameScreen(onBack: () -> Unit, words: List<String> = Ege.words) {
    val CHALK = MaterialTheme.colorScheme.onBackground
    val YELLOW = MaterialTheme.colorScheme.primary
    val RED = MaterialTheme.colorScheme.error
    val ctx = LocalContext.current
    val prefs = ctx.getSharedPreferences("game", Context.MODE_PRIVATE)
    val queue = remember { mutableStateListOf<String>().apply { addAll(words.shuffled()) } }
    var picked by remember { mutableStateOf<Int?>(null) }
    var streak by remember { mutableStateOf(0) }
    var best by remember { mutableStateOf(prefs.getInt("best", 0)) }
    var mistakes by remember { mutableStateOf(0) }

    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Назад", Modifier.clickable(onClick = onBack).padding(8.dp), color = CHALK, fontSize = 16.sp)
            Spacer(Modifier.weight(1f))
            Text("Подряд: $streak. Рекорд: $best", color = YELLOW, fontSize = 16.sp)
        }
        Spacer(Modifier.weight(1f))
        val word = queue.firstOrNull()
        if (word == null) {
            Text("Все слова пройдены. Ошибок: $mistakes", color = CHALK, fontSize = 24.sp)
        } else {
            val right = word.indexOfFirst { it.isUpperCase() }
            val shown = word.lowercase().replace('ё', 'е')
            Text("Где ударение?", color = CHALK, fontSize = 18.sp)
            Spacer(Modifier.height(24.dp))
            FlowRow(horizontalArrangement = Arrangement.Center) {
                shown.forEachIndexed { i, c ->
                    val vowel = c in "аеиоуыэюя"
                    val done = picked != null
                    val color = when {
                        done && i == right -> YELLOW
                        picked == i -> RED
                        else -> CHALK
                    }
                    Box(
                        Modifier.padding(2.dp).clip(RoundedCornerShape(6.dp))
                            .background(if (vowel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable(enabled = vowel && !done) {
                                picked = i
                                Mistakes.record(ctx, word, i == right)
                                if (i == right) {
                                    streak++
                                    if (streak > best) { best = streak; prefs.edit().putInt("best", best).apply() }
                                } else { streak = 0; mistakes++ }
                            }
                            .padding(horizontal = 5.dp, vertical = 8.dp),
                    ) {
                        val letter = if (done && i == right) "$c\u0301" else c.toString()
                        Text(letter, color = color, fontSize = 34.sp, fontFamily = FontFamily.Serif)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            if (picked != null) {
                val ok = picked == right
                Text(if (ok) "Верно" else "Правильно: $word", color = if (ok) YELLOW else RED, fontSize = 20.sp)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Следующее слово",
                    Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable {
                            val w = queue.removeAt(0)
                            if (!ok) queue.add(minOf(3, queue.size), w)
                            picked = null
                        }.padding(horizontal = 24.dp, vertical = 14.dp),
                    color = CHALK, fontSize = 17.sp,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text("Осталось слов: ${queue.size}", color = CHALK, fontSize = 14.sp)
    }
}
