package ru.teacher.helper

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Учителю: несколько вариантов по выбранной теме, задания и ключи отправляются раздельно. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeacherScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val topics = listOf("Ударения" to "", "пре/при" to "пре/при", "з/с" to "з/с", "ы/и" to "ы/и", "ъ/ь" to "ъ/ь", "Словарные" to "словарные", "Н и НН" to "н/нн")
    var topic by remember { mutableStateOf(0) }
    var count by remember { mutableStateOf(2) }
    var result by remember { mutableStateOf<Solver.Result?>(null) }
    var keys by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.onBackground

    fun share(text: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        ctx.startActivity(Intent.createChooser(i, "Отправить"))
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Link("Назад", onBack)
        Text("Варианты для класса", color = color, fontSize = 26.sp)
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            topics.forEachIndexed { i, t ->
                FilterChip(selected = topic == i, onClick = { topic = i; result = null }, label = { Text(t.first) })
            }
        }
        Text("Сколько вариантов: $count", color = color, fontSize = 17.sp)
        Slider(value = count.toFloat(), onValueChange = { count = it.toInt(); result = null }, valueRange = 1f..30f)
        Button(onClick = { keys = false; result = Ege.handle("$count вариантов ${topics[topic].second}") }) { Text("Составить варианты") }
        result?.let { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Link("Отправить задания") { share(r.answer) }
                Link("Отправить ключи") { share(r.details) }
                Link(if (keys) "Показать задания" else "Показать ключи") { keys = !keys }
            }
            SelectionContainer { Text(if (keys) r.details else r.answer, color = color, fontSize = 16.sp, lineHeight = 24.sp) }
        }
    }
}
