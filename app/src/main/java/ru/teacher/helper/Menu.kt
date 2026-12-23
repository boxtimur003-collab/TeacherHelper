package ru.teacher.helper

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
fun GamesScreen(onBack: () -> Unit, open: (Int) -> Unit) = Page("Тренировки", onBack) {
    Text("Выберите тему. В каждом новом раунде — ещё не пройденные слова.",
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Item("Ударник", "${Ege.words.size} слов • найдите ударную гласную") { open(2) }
    Item("ПРЕ или ПРИ", "${TrainingBank.questions("пре/при").size} слов • приставки по смыслу") { open(7) }
    Item("З или С", "${TrainingBank.questions("з/с").size} слов • приставки перед согласными") { open(8) }
    Item("Ы или И", "${TrainingBank.questions("ы/и").size} слов • после приставок") { open(9) }
    Item("Ъ или Ь", "${TrainingBank.questions("ъ/ь").size} слов • разделительные знаки") { open(10) }
    Item("Н или НН", "${TrainingBank.questions("н/нн").size} слов • прилагательные и причастия") { open(11) }
    Item("Словарные слова", "${TrainingBank.questions("словарные").size} слов • сложное написание") { open(15) }
}

private data class TrainingAnswer(val question: TrainingQuestion, val choice: String) {
    val correct get() = question.answer == choice
}

private fun topicTitle(topic: String) = if (topic == "словарные") "Словарные слова" else topic.uppercase().replace("/", " или ")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LetterGame(topic: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("training_rounds", 0) }
    val all = remember(topic) { TrainingBank.questions(topic) }
    var seen by remember(topic) { mutableStateOf(prefs.getStringSet("seen:$topic", emptySet()).orEmpty().toSet().intersect(all.map { it.id }.toSet())) }
    var recent by remember(topic) { mutableStateOf(prefs.getStringSet("recent:$topic", emptySet()).orEmpty().toSet()) }
    var size by remember(topic) { mutableStateOf(10) }
    var words by remember(topic) { mutableStateOf<List<TrainingQuestion>>(emptyList()) }
    var answers by remember(topic) { mutableStateOf<List<TrainingAnswer>>(emptyList()) }
    var reviewing by remember(topic) { mutableStateOf(false) }
    var i by remember(topic) { mutableStateOf(0) }
    var started by remember(topic) { mutableStateOf(false) }
    var picked by remember(topic) { mutableStateOf<String?>(null) }
    val correct = answers.count { it.correct }
    val errors = answers.filterNot { it.correct }
    val colors = MaterialTheme.colorScheme
    val green = Color(0xFF1E7D45)
    val red = colors.error

    fun startRound(count: Int) {
        size = count
        val newCycle = seen.size >= all.size
        val next = TrainingBank.round(topic, seen, size, recent)
        if (newCycle) {
            seen = emptySet()
            prefs.edit().remove("seen:$topic").apply()
        }
        reviewing = false
        words = next
        answers = emptyList()
        i = 0
        picked = null
        started = true
    }

    fun retryErrors() {
        val wrong = errors.map { it.question }.distinctBy { it.id }.shuffled()
        reviewing = true
        words = wrong
        answers = emptyList()
        i = 0
        picked = null
    }

    Page(topicTitle(topic), onBack) {
        if (!started) {
            Text("Банк: ${all.size} слов", style = MaterialTheme.typography.titleLarge)
            LinearProgressIndicator(
                progress = { seen.size.toFloat() / all.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)),
            )
            Text("В этом круге пройдено ${seen.size} из ${all.size} слов.",
                color = colors.onSurfaceVariant)
            Text("Размер тренировки", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 20, all.size).distinct().forEach { count ->
                    FilterChip(selected = size == count, onClick = { size = count },
                        label = { Text(if (count == all.size) "Все слова" else "$count слов") })
                }
            }
            Button(onClick = { startRound(size) }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                Text(if (seen.size >= all.size) "Новый круг" else "Начать тренировку")
            }
            Text("Слова не повторяются, пока не закончится банк. Ошибки можно повторить отдельно после раунда.",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        } else if (i >= words.size) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = colors.primaryContainer)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Тренировка завершена", style = MaterialTheme.typography.headlineSmall)
                    Text("$correct / ${words.size}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text("Верных ответов: ${if (words.isEmpty()) 0 else correct * 100 / words.size}%")
                    LinearProgressIndicator(progress = { correct.toFloat() / words.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)))
                }
            }
            if (errors.isNotEmpty()) {
                Text("Разбор ошибок", style = MaterialTheme.typography.titleMedium)
                errors.forEach { mistake ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(mistake.question.full, fontWeight = FontWeight.SemiBold)
                            Text("Ваш ответ: ${mistake.choice} · правильно: ${mistake.question.answer}", color = colors.onSurfaceVariant)
                        }
                    }
                }
                OutlinedButton(onClick = { retryErrors() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Повторить ошибки (${errors.size})")
                }
            } else {
                Text("Все ответы верны! Отличная работа.", color = green, fontWeight = FontWeight.SemiBold)
            }
            Button(onClick = { started = false }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (seen.size >= all.size) "Начать новый круг" else "Новые слова")
            }
            TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("К выбору темы") }
        } else {
            val word = words[i]
            val done = picked != null
            val options = remember(topic, word.id) { TrainingBank.options(topic, word) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (reviewing) "Повтор ошибок" else "Вопрос ${i + 1} из ${words.size}",
                    color = colors.onSurfaceVariant, fontWeight = FontWeight.Medium)
                Text("Верно: $correct", color = green, fontWeight = FontWeight.Medium)
            }
            LinearProgressIndicator(progress = { answers.size.toFloat() / words.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)))
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Выберите пропущенную букву", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    val display = if (done) word.full else word.prompt
                    Text(display.substringBefore(" ("), fontSize = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        color = colors.onSurface)
                    display.substringAfter(" (", "").removeSuffix(")").takeIf { it.isNotBlank() }?.let {
                        Text(it, textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                options.forEach { letter ->
                    val selected = picked == letter
                    val showRight = done && letter == word.answer
                    OutlinedButton(onClick = {
                        if (picked == null) {
                            picked = letter
                            answers = answers + TrainingAnswer(word, letter)
                            if (!reviewing) {
                                seen = seen + word.id
                                recent = answers.takeLast(20).map { it.question.id }.toSet()
                                prefs.edit().putStringSet("seen:$topic", seen.toSet()).putStringSet("recent:$topic", recent.toSet()).apply()
                            }
                        }
                    }, enabled = !done, modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            disabledContainerColor = if (showRight) green.copy(alpha = .14f) else if (selected) red.copy(alpha = .12f) else colors.surfaceVariant,
                            disabledContentColor = if (showRight) green else if (selected) red else colors.onSurfaceVariant,
                        )
                    ) { Text(letter.uppercase(), fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                }
            }
            if (done) {
                Surface(color = if (picked == word.answer) green.copy(alpha = .12f) else colors.errorContainer,
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(if (picked == word.answer) "Верно!" else "Правильный ответ: ${word.answer.uppercase()}",
                            fontWeight = FontWeight.Bold, color = if (picked == word.answer) green else colors.onErrorContainer)
                        Text(word.full, style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface)
                    }
                }
                Button(onClick = { i++; picked = null }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                    Text(if (i + 1 == words.size) "Посмотреть результат" else "Следующее слово")
                }
            } else {
                Text("Нажмите на вариант ответа — сразу узнаете правильное написание.",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
