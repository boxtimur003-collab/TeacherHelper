package ru.teacher.helper

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Для ученика: пометка надёжности, режим «Помоги решить», смена номера и исправление ответа. */
object Study {
    var learn by mutableStateOf(false)
    fun key(text: String) = text.lowercase().replace('ё', 'е').filter { it.isLetterOrDigit() }

    fun label(answer: String) = when {
        "автоматического ответа нет" in answer -> "Это задание приложение пока не решает"
        listOf("черновой", "не распознано", "провер", "спорн", "?").any { it in answer.lowercase() } -> "Проверьте: ответ неточный"
        else -> "Найдено по словарю или правилам. Всё равно сверьте"
    }
}

@Composable
fun Link(text: String, onClick: () -> Unit) =
    Text(text, Modifier.clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp), color = MaterialTheme.colorScheme.primary, fontSize = 15.sp)

@Composable
fun AnswerCard(input: String, answer: String, content: @Composable () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("study", Context.MODE_PRIVATE)
    val key = Study.key(input)
    var saved by remember(key) { mutableStateOf(prefs.getString(key, null)) }
    var step by remember(key) { mutableStateOf(0) }
    var editing by remember(key) { mutableStateOf(false) }
    var typed by remember(key) { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var number by remember(key) { mutableStateOf(Tasks.detect(input)) }
    var other by remember(key) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val color = MaterialTheme.colorScheme.onBackground

    Column(Modifier.fillMaxWidth()) {
        Box {
            Link(if (number == 0) "Выбрать номер задания" else "Похоже, это задание $number. Изменить") { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Tasks.names.drop(1).forEachIndexed { i, name ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        menu = false
                        number = i + 1
                        scope.launch {
                            other = withContext(Dispatchers.Default) { (Tasks.handle(input, i + 1) ?: Solver.run(Agent.clean(input)))?.answer }
                                ?: "Для этого номера ответ не найден"
                        }
                        step = 0
                    })
                }
            }
        }
        if (Study.learn && step < 2) {
            if (step == 0) {
                Text("Сначала попробуйте сами.", color = color, fontSize = 18.sp)
                Link("Дать подсказку") { step = 1 }
            } else {
                Text(Tasks.hint(number), color = color, fontSize = 18.sp)
                Link("Показать ответ") { step = 2 }
            }
        } else {
            val mine = saved
            if (mine != null) {
                Text("Ответ: $mine", color = color, fontSize = 24.sp)
                Text("Сохранён на этом телефоне вручную", color = color, fontSize = 13.sp)
                Link("Удалить мой ответ") { prefs.edit().remove(key).apply(); saved = null }
            } else {
                val o = other
                if (o != null) Text(o, color = color, fontSize = 22.sp) else content()
                Text(Study.label(o ?: answer), color = color, fontSize = 13.sp)
                Link("Ответ неверный") { editing = !editing }
            }
            if (editing) {
                OutlinedTextField(value = typed, onValueChange = { typed = it }, label = { Text("Правильный ответ") })
                Link("Запомнить") {
                    if (typed.isNotBlank()) { saved = typed.trim(); prefs.edit().putString(key, typed.trim()).apply(); editing = false }
                }
            }
        }
    }
}
