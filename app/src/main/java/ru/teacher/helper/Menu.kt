package ru.teacher.helper

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Page(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onBack != null) Link("Назад", onBack)
        Text(title, fontSize = 30.sp, fontFamily = FontFamily.Serif, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

/** Строка меню: название и что внутри, разделены линией, как в тетради. */
@Composable
private fun Item(title: String, about: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(title, fontSize = 21.sp, color = MaterialTheme.colorScheme.onBackground)
        Text(about, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

@Composable
fun HomeScreen(open: (Int) -> Unit) = Page("Помощник по русскому", null) {
    Item("Дуэль", "Двое за одним телефоном отвоёвывают экран") { open(12) }
    Item("Мои ошибки", "Слова, которые стоит повторить") { open(13) }
    Item("Решить задание", "Напечатать или вставить текст") { open(4) }
    Item("Фото и история", "Снять задание, открыть прошлые ответы") { open(5) }
    Item("Игры", "Ударения, приставки, Н и НН") { open(6) }
    Item("Учителю", "Варианты с ключами") { open(3) }
    Item("Настройки", "Обновления приложения") { open(1) }
}

/** Ввод задания: крупное поле и кнопки для пропусков и пометок. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InputScreen(onBack: () -> Unit, onSolve: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    Page("Новое задание", onBack) {
        OutlinedTextField(
            value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
            placeholder = { Text("Формулировка задания и варианты ответов") },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { text += ".." }, label = { Text("Пропуск ..") })
            AssistChip(onClick = { text += "(" + (Regex("\\(\\d+\\)").findAll(text).count() + 1) + ")" }, label = { Text("Пометка (1)") })
            AssistChip(onClick = { clipboard.getText()?.text?.let { text += it } }, label = { Text("Вставить") })
            AssistChip(onClick = { text = "" }, label = { Text("Очистить") })
        }
        Button(onClick = { onSolve(text) }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("Решить", fontSize = 18.sp)
        }
    }
}

@Composable
fun GamesScreen(onBack: () -> Unit, open: (Int) -> Unit) = Page("Игры", onBack) {
    Item("Ударник", "Найдите ударную гласную") { open(2) }
    Item("Вставь букву: пре и при", "Выберите приставку по смыслу") { open(7) }
    Item("З или С", "Приставки перед глухими и звонкими") { open(8) }
    Item("Ы или И", "После приставок") { open(9) }
    Item("Ъ или Ь", "Разделительные знаки") { open(10) }
    Item("Н или НН", "Прилагательные и причастия") { open(11) }
}

private val GAP = Regex("\\[(.+?)]")

@Composable
fun LetterGame(topic: String, onBack: () -> Unit) {
    val words = remember(topic) { Ege.TOPICS.getValue(topic).split(' ').shuffled() }
    var i by remember(topic) { mutableStateOf(0) }
    var score by remember(topic) { mutableStateOf(0) }
    var picked by remember(topic) { mutableStateOf<String?>(null) }
    Page(topic, onBack) {
        if (i >= words.size) {
            Text("Верно: $score из ${words.size}", fontSize = 26.sp)
            Button(onClick = { i = 0; score = 0 }) { Text("Ещё раз") }
        } else {
            val w = words[i]
            val right = GAP.find(w)!!.groupValues[1]
            val done = picked != null
            Text(if (done) GAP.replace(w, right) else GAP.replace(w, ".."), fontSize = 34.sp, fontFamily = FontFamily.Serif)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                topic.split('/').forEach { letter ->
                    Button(onClick = { picked = letter; if (letter == right) score++ }, enabled = !done, modifier = Modifier.size(96.dp, 64.dp)) {
                        Text(letter, fontSize = 26.sp)
                    }
                }
            }
            if (done) {
                Text(if (picked == right) "Верно" else "Правильно: $right", fontSize = 20.sp)
                Link("Следующее слово") { i++; picked = null }
            }
            Text("Слово ${i + 1} из ${words.size}. Верно: $score", fontSize = 14.sp)
        }
    }
}
