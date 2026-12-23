package ru.teacher.helper

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Слова с ошибками. Слово уходит из списка после двух верных ответов. */
object Mistakes {
    private fun prefs(c: Context) = c.getSharedPreferences("mistakes", Context.MODE_PRIVATE)
    fun all(c: Context): List<String> = prefs(c).all.keys.sorted()
    fun record(c: Context, word: String, ok: Boolean) {
        val left = if (ok) prefs(c).getInt(word, 0) - 1 else 2
        val e = prefs(c).edit()
        if (left > 0) e.putInt(word, left) else e.remove(word)
        e.apply()
    }
}

/** «Захват экрана»: верный ответ расширяет половину игрока, ошибка лишает хода на это слово. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DuelScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var game by remember { mutableStateOf(0) }
    val words = remember(game) { Ege.words.shuffled() }
    var n by remember(game) { mutableStateOf(0) }
    var pos by remember(game) { mutableStateOf(0) } // больше нуля: ведёт нижний
    var winner by remember(game) { mutableStateOf<Int?>(null) }
    var locked by remember(game) { mutableStateOf(setOf<Int>()) }
    val word = words[n % words.size]
    val right = word.indexOfFirst { it.isUpperCase() }
    val roundOver = winner != null || locked.size == 2
    val over = pos >= 5 || pos <= -5
    val share by animateFloatAsState(0.5f + pos * 0.05f, label = "share")

    LaunchedEffect(game, n, roundOver) {
        if (roundOver && !over) {
            delay(1500)
            winner = null
            locked = emptySet()
            n++
        }
    }

    @Composable
    fun Half(side: Int, modifier: Modifier) {
        Column(
            modifier.fillMaxWidth().background(if (side > 0) Color(0xFF1F4FBF) else Color(0xFFC0392B))
                .rotate(if (side > 0) 0f else 180f).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            if (over) {
                Text(if (pos * side > 0) "Победа!" else "Нужен реванш", color = Color.White, fontSize = 34.sp)
                Button(onClick = { game++ }) { Text("Сыграть ещё") }
            } else {
                val status = when {
                    winner == side -> "Ваше слово!"
                    winner != null -> "Соперник быстрее"
                    side in locked -> "Мимо. Ждём соперника"
                    else -> "Где ударение?"
                }
                Text(status, color = Color.White, fontSize = 16.sp)
                FlowRow(horizontalArrangement = Arrangement.Center) {
                    word.lowercase().replace('ё', 'е').forEachIndexed { k, c ->
                        val vowel = c in "аеиоуыэюя"
                        val shown = roundOver && k == right
                        Text(
                            if (shown) c.uppercase() else c.toString(),
                            Modifier.padding(2.dp)
                                .background(if (shown) Color(0xFFF2D675) else if (vowel) Color(0x33FFFFFF) else Color.Transparent)
                                .clickable(enabled = vowel && !roundOver && side !in locked) {
                                    if (winner == null) {
                                        if (k == right) {
                                            winner = side
                                            pos += side
                                        } else {
                                            locked = locked + side
                                            Mistakes.record(ctx, word, false)
                                        }
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            color = if (shown) Color.Black else Color.White, fontSize = 30.sp, fontFamily = FontFamily.Serif,
                        )
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Half(-1, Modifier.weight(1f - share))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Link("Выйти из дуэли", onBack) }
        Half(1, Modifier.weight(share))
    }
}

@Composable
fun MistakesScreen(onBack: () -> Unit, onTrain: () -> Unit) {
    val words = Mistakes.all(LocalContext.current)
    val color = MaterialTheme.colorScheme.onBackground
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Link("Назад", onBack)
        Text("Мои ошибки", color = color, fontSize = 28.sp)
        if (words.isEmpty()) {
            Text("Пока пусто. Слова появятся после ошибок в «Ударнике» и дуэли.", color = color)
        } else {
            Button(onClick = onTrain) { Text("Тренировать (${words.size})") }
            words.forEach { Text(it, color = color, fontSize = 20.sp) }
        }
    }
}
