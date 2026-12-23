package ru.teacher.helper

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val SheetShape = RoundedCornerShape(24.dp)

@Composable
private fun ExamTop(title: String, subtitle: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("‹  Назад") }
            Spacer(Modifier.weight(1f))
            Text("РУССКИЙ ЯЗЫК", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ExamSwitcher(exam: ExamKind, onChange: (ExamKind) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ExamKind.entries.forEach { e ->
            val selected = e == exam
            Card(
                onClick = { onChange(e) },
                shape = SheetShape,
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(e.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(e.grades, style = MaterialTheme.typography.bodySmall)
                    if (selected) Text("Выбрано", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

@Composable
private fun ExamTopicRow(topic: ExamTopic, count: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f))) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Text("${topic.number}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(topic.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                Text(count, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun readSeen(context: Context, exam: ExamKind): Set<String> =
    context.getSharedPreferences("exam_progress_v1", Context.MODE_PRIVATE).getStringSet(exam.name, emptySet()).orEmpty().toSet()

private fun writeSeen(context: Context, exam: ExamKind, questions: List<ExamQuestion>) {
    if (questions.isEmpty()) return
    var seen = readSeen(context, exam)
    questions.groupBy { it.number }.forEach { (number, answered) ->
        val pool = ExamBank.pool(exam, number)
        if (pool.all { it.id in seen }) seen = seen - pool.map { it.id }.toSet()
        seen = seen + answered.map { it.id }
    }
    context.getSharedPreferences("exam_progress_v1", Context.MODE_PRIVATE).edit().putStringSet(exam.name, seen).apply()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExamPracticeScreen(onBack: () -> Unit, onLegacy: () -> Unit = {}) {
    val context = LocalContext.current
    var examName by rememberSaveable { mutableStateOf(ExamKind.EGE.name) }
    val exam = ExamKind.valueOf(examName)
    var selected by rememberSaveable { mutableStateOf(-1) }
    var questionIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var isVariant by rememberSaveable { mutableStateOf(false) }
    var revision by rememberSaveable { mutableIntStateOf(0) }
    var leave by remember { mutableStateOf(false) }
    var complete by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val seen = remember(exam, revision) { readSeen(context, exam) }
    val questions = remember(questionIds) { questionIds.mapNotNull(ExamBank::find) }
    val topics = ExamBank.topics(exam)

    fun begin(number: Int?, size: Int) {
        questionIds = ArrayList(ExamBank.practice(exam, number, size, seen).map { it.id })
        isVariant = number == null
        reviewing = false
        complete = false
        selected = -1
    }
    fun returnToChoose() {
        questionIds = arrayListOf()
        selected = -1
        complete = false
        leave = false
        revision++
    }

    BackHandler(enabled = questions.isNotEmpty() || selected != -1) {
        if (questions.isNotEmpty() && !complete) leave = true else returnToChoose()
    }

    if (leave) {
        AlertDialog(onDismissRequest = { leave = false }, title = { Text("Выйти из тренировки?") },
            text = { Text("Текущий результат не будет сохранён.") },
            confirmButton = { TextButton(onClick = { returnToChoose() }) { Text("Выйти") } },
            dismissButton = { TextButton(onClick = { leave = false }) { Text("Продолжить") } })
    }

    if (questions.isNotEmpty()) {
        key(questions.joinToString(":") { it.id }) {
            PracticeSession(questions, isVariant,
                onBack = { if (complete) returnToChoose() else leave = true },
                onFinish = { answered -> if (!complete) { if (!reviewing) writeSeen(context, exam, answered); complete = true; revision++ } },
                onRetry = { retry ->
                    complete = false
                    reviewing = true
                    isVariant = false
                    questionIds = ArrayList(retry.map { it.id })
                    revision++
                },
            )
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ExamTop("Подготовка", "Выберите экзамен и решайте задания в удобном темпе.", onBack) }
        item { ExamSwitcher(exam) { examName = it.name; selected = -1 } }
        item {
            Card(onClick = { begin(null, 1) }, shape = SheetShape, modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Вариант целиком", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("${topics.size} заданий • все тестовые темы ${exam.label}", style = MaterialTheme.typography.bodyLarge)
                    Text("Ответы и разбор после завершения", style = MaterialTheme.typography.bodySmall)
                    Text("Начать  →", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            Text("Это авторский тренировочный вариант, не официальный КИМ. Сочинение${if (exam == ExamKind.OGE) " и изложение" else ""} не оцениваются.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            val total = ExamBank.questions.count { it.exam == exam }
            val shown = seen.count { ExamBank.find(it)?.exam == exam }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Пройдено в текущем круге: $shown из $total", style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress = { shown.toFloat() / total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)))
            }
        }
        item {
            OutlinedButton(onClick = onLegacy, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text("Словарные тренировки")
            }
        }
        topics.groupBy { it.section }.forEach { (section, sectionTopics) ->
            item { SectionLabel(section) }
            items(sectionTopics, key = { "${exam.name}:${it.number}" }) { topic ->
                val pool = ExamBank.pool(exam, topic.number)
                val left = pool.count { it.id !in seen }
                Column(Modifier.animateContentSize()) {
                    ExamTopicRow(topic, "${pool.size} упражнений · новых $left") { selected = if (selected == topic.number) -1 else topic.number }
                    AnimatedVisibility(visible = selected == topic.number) {
                        Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val max = if (left > 0) left else pool.size
                            Text(if (left == 0) "Банк пройден. Начнём новый круг." else "Сколько новых заданий решать?",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(5, 10, 20, max).filter { it <= max }.distinct().ifEmpty { listOf(max) }.forEach { n ->
                                    FilledTonalButton(onClick = { begin(topic.number, n) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                                        Text(if (n == max) "Все ($n)" else "$n")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeSession(
    questions: List<ExamQuestion>, variant: Boolean, onBack: () -> Unit,
    onFinish: (List<ExamQuestion>) -> Unit, onRetry: (List<ExamQuestion>) -> Unit,
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var drafts by rememberSaveable { mutableStateOf(ArrayList(List(questions.size) { "" })) }
    var checked by rememberSaveable { mutableStateOf(ArrayList(List(questions.size) { false })) }
    var result by rememberSaveable { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }
    // A retry can contain exactly the same question IDs. Reset the screen only on a user-started retry.
    val q = questions[index.coerceIn(0, questions.lastIndex)]
    val answers = questions.indices.filter { questions[it].isCorrect(drafts.getOrElse(it) { "" }) }
    val wrong = questions.indices.filterNot { it in answers }
    val colors = MaterialTheme.colorScheme
    val current = drafts[index]
    val locked = !variant && checked[index]

    fun update(value: String) {
        drafts = ArrayList(drafts).apply { set(index, value) }
    }
    fun finish() {
        result = true
        onFinish(questions.filterIndexed { i, _ -> drafts[i].isNotBlank() })
    }

    if (confirmFinish) {
        AlertDialog(onDismissRequest = { confirmFinish = false },
            title = { Text("Завершить вариант?") },
            text = { Text("Пропущено заданий: ${drafts.count { it.isBlank() }}. Можно вернуться к ним.") },
            confirmButton = { TextButton(onClick = { confirmFinish = false; finish() }) { Text("Завершить") } },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Продолжить") } })
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ExamTop(if (result) "Результат" else if (variant) "Тренировочный вариант" else "Задание ${q.number}",
            if (result) "Проверьте ответы и повторите сложные места." else q.exam.label, onBack)
        if (result) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    Card(shape = SheetShape, modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${answers.size} / ${questions.size}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                            Text("Верно: ${answers.size * 100 / questions.size}% · тренировочный результат (не баллы экзамена)")
                            LinearProgressIndicator(progress = { answers.size.toFloat() / questions.size },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)))
                        }
                    }
                }
                if (wrong.isNotEmpty()) item {
                    Button(onClick = {
                        // Reset before parent swaps the question set; avoids stale state when all answers were wrong.
                        index = 0
                        drafts = ArrayList(List(wrong.size) { "" })
                        checked = ArrayList(List(wrong.size) { false })
                        result = false
                        onRetry(wrong.map { questions[it] })
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Повторить ошибки (${wrong.size})") }
                }
                items(questions.indices.toList(), key = { it }) { i ->
                    val question = questions[i]
                    val right = i in answers
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
                        containerColor = if (right) colors.secondaryContainer else colors.errorContainer
                    )) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${i + 1}. № ${question.number} · ${if (right) "Верно" else "Ошибка"}", fontWeight = FontWeight.Bold)
                            Text(question.display(), style = MaterialTheme.typography.bodyMedium)
                            Text("Ваш ответ: ${drafts[i].ifBlank { "нет ответа" }}")
                            Text("Правильно: ${question.answer}", fontWeight = FontWeight.SemiBold)
                            Text(question.explanation(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 52.dp)) { Text("К выбору заданий") }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${index + 1} из ${questions.size}", style = MaterialTheme.typography.labelLarge)
                Text("Отвечено: ${drafts.count { it.isNotBlank() }}", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            }
            LinearProgressIndicator(progress = { (index + 1).toFloat() / questions.size },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(8.dp)))
            if (variant) {
                // Compact navigation between test items, useful when skipping a difficult question.
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(questions.indices.toList(), key = { it }) { n ->
                        FilterChip(selected = n == index, onClick = { index = n }, label = {
                            Text(if (drafts[n].isBlank()) "${n + 1}" else "${n + 1} ✓")
                        })
                    }
                }
            }
            AnimatedContent(targetState = index, transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.weight(1f), label = "exam question") { page ->
                // Read the displayed question and its answer from page, not the incoming target.
                val displayed = questions[page]
                val value = drafts.getOrElse(page) { "" }
                val isLocked = !variant && checked.getOrElse(page) { false }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Card(Modifier.fillMaxWidth(), shape = SheetShape,
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("№ ${displayed.number} · ${ExamBank.title(displayed.exam, displayed.number)}", style = MaterialTheme.typography.labelLarge,
                                color = colors.primary, fontWeight = FontWeight.Bold)
                            Text(displayed.prompt, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    if (displayed.options.isNotEmpty()) {
                        displayed.options.forEachIndexed { n, option ->
                            val number = (n + 1).toString()
                            val selected = value == number
                            val correct = isLocked && displayed.isCorrect(number)
                            val bg = when {
                                correct -> colors.secondaryContainer
                                isLocked && selected -> colors.errorContainer
                                selected -> colors.primaryContainer
                                else -> colors.surfaceVariant.copy(alpha = .65f)
                            }
                            Card(onClick = { if (page == index && !isLocked) update(number) },
                                enabled = !isLocked && page == index, modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
                                    containerColor = bg, disabledContainerColor = bg)) {
                                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    RadioButton(selected = selected, onClick = null, enabled = !isLocked)
                                    Text("${n + 1}. $option", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                                        color = colors.onSurface)
                                    if (correct) Text("✓", color = colors.primary)
                                }
                            }
                        }
                    } else if (displayed.multi) {
                        val positions = Regex("\\((\\d+)\\)").findAll(displayed.prompt).map { it.groupValues[1] }.distinct().toList()
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            positions.forEach { pos ->
                                FilterChip(selected = value.contains(pos), onClick = {
                                    if (page == index && !isLocked)
                                        update(if (pos in value) value.replace(pos, "") else (value + pos).toList().sorted().joinToString(""))
                                }, enabled = !isLocked, label = { Text(pos, style = MaterialTheme.typography.titleMedium) })
                            }
                        }
                        Text("Ответ: ${value.ifBlank { "выберите позиции" }}", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        OutlinedTextField(value = value, onValueChange = { if (page == index && !isLocked) update(it) },
                            label = { Text("Ваш ответ") }, modifier = Modifier.fillMaxWidth(), enabled = !isLocked,
                            singleLine = true)
                    }
                    if (isLocked) {
                        val good = displayed.isCorrect(value)
                        Surface(shape = RoundedCornerShape(16.dp), color = if (good) colors.secondaryContainer else colors.errorContainer) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(if (good) "Верный ответ" else "Правильный ответ: ${displayed.answer}", fontWeight = FontWeight.Bold)
                                Text(displayed.explanation())
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (variant) {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { index-- }, enabled = index > 0, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Назад") }
                    Button(onClick = { if (index == questions.lastIndex) { if (drafts.any { it.isBlank() }) confirmFinish = true else finish() } else index++ },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(if (index == questions.lastIndex) "Завершить" else "Далее") }
                }
            } else {
                Button(onClick = {
                    if (!locked) checked = ArrayList(checked).apply { set(index, true) }
                    else if (index == questions.lastIndex) finish()
                    else index++
                }, enabled = current.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 52.dp)) {
                    Text(if (!locked) "Проверить" else if (index == questions.lastIndex) "Результат" else "Следующее задание")
                }
            }
        }
    }
}

/** Durable collection, storing full question snapshots as well as IDs. Changes in a later bank do not change a teacher's old works. */
private data class SavedExam(
    val id: String, val title: String, val exam: ExamKind, val created: String,
    val papers: List<List<ExamQuestion>>
)

private object ExamCollection {
    private const val PREF = "teacher_exam_collection_v1"
    fun encode(work: SavedExam): JSONObject = JSONObject().apply {
        put("id", work.id); put("title", work.title); put("exam", work.exam.name); put("created", work.created)
        put("papers", JSONArray().apply {
            work.papers.forEach { paper ->
                put(JSONArray().apply {
                    paper.forEach { q ->
                        put(JSONObject().apply {
                            put("id", q.id); put("number", q.number); put("prompt", q.prompt); put("answer", q.answer)
                            put("note", q.note); put("multi", q.multi)
                            put("options", JSONArray(q.options)); put("alternatives", JSONArray(q.alternatives))
                        })
                    }
                })
            }
        })
    }

    fun decode(j: JSONObject): SavedExam {
        val exam = ExamKind.valueOf(j.getString("exam"))
        val papers = j.getJSONArray("papers")
        val all = List(papers.length()) { n ->
            val a = papers.getJSONArray(n)
            List(a.length()) { i ->
                val q = a.getJSONObject(i)
                fun array(key: String) = q.getJSONArray(key).let { ar -> List(ar.length()) { ar.getString(it) } }
                ExamQuestion(q.getString("id"), exam, q.getInt("number"), q.getString("prompt"), array("options"),
                    q.getString("answer"), q.getString("note"), q.getBoolean("multi"), array("alternatives"))
            }
        }
        require(all.isNotEmpty() && all.all { it.isNotEmpty() })
        return SavedExam(j.getString("id"), j.getString("title"), exam, j.getString("created"), all)
    }

    fun load(context: Context): List<SavedExam> {
        val json = runCatching { JSONArray(context.getSharedPreferences(PREF, 0).getString("works", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until json.length()).mapNotNull { i -> runCatching { decode(json.getJSONObject(i)) }.getOrNull() }
    }

    private fun draftFile(context: Context) = File(context.filesDir, "teacher_exam_draft_v1.json")
    fun storeDraft(context: Context, work: SavedExam) { draftFile(context).writeText(encode(work).toString()) }
    fun getDraft(context: Context, id: String): SavedExam? = runCatching {
        decode(JSONObject(draftFile(context).readText())).takeIf { it.id == id }
    }.getOrNull()
    fun clearDraft(context: Context) { draftFile(context).delete() }

    fun put(context: Context, works: List<SavedExam>) {
        val json = JSONArray()
        works.forEach { json.put(encode(it)) }
        context.getSharedPreferences(PREF, 0).edit().putString("works", json.toString()).apply()
    }
}

private fun shareExam(context: Context, text: String, title: String) {
    if (text.isBlank()) return
    // Android Binder has a transaction size limit; large collections are shared as actual text files.
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title)
    if (text.length <= 30_000) {
        intent.putExtra(Intent.EXTRA_TEXT, text)
    } else {
        val file = File.createTempFile("teacher-works-", ".txt", context.cacheDir)
        file.writeText(text, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        intent.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri("Учебный комплект", uri)
    }
    context.startActivity(Intent.createChooser(intent, title))
}

@Composable
private fun QuantityRow(label: String, sub: String? = null, count: Int, max: Int, min: Int = 0, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = { onChange(count - 1) }, enabled = count > min,
            modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Box(Modifier.width(38.dp), contentAlignment = Alignment.Center) { Text("$count", fontWeight = FontWeight.SemiBold) }
        FilledTonalButton(onClick = { onChange(count + 1) }, enabled = count < max,
            modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
fun ExamBuilderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var examName by rememberSaveable { mutableStateOf(ExamKind.EGE.name) }
    val exam = ExamKind.valueOf(examName)
    var title by rememberSaveable { mutableStateOf("") }
    var copies by rememberSaveable { mutableIntStateOf(1) }
    var countsEncoded by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val counts = remember(countsEncoded) { countsEncoded.mapNotNull { s ->
        val p = s.split(":"); if (p.size == 2) p[0].toIntOrNull()?.let { n -> p[1].toIntOrNull()?.let { n to it } } else null
    }.toMap() }
    var saved by remember { mutableStateOf(ExamCollection.load(context)) }
    var mode by rememberSaveable { mutableStateOf("build") }
    var previewId by rememberSaveable { mutableStateOf<String?>(null) }
    // Saved-state bundles have size limits. Store large drafts privately on disk instead of putting worksheet JSON in a Bundle.
    var preview by remember { mutableStateOf<SavedExam?>(previewId?.let { id -> saved.firstOrNull { it.id == id } ?: ExamCollection.getDraft(context, id) }) }
    var generating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val activePreview = preview
    var delete by remember { mutableStateOf<SavedExam?>(null) }
    var notice by remember { mutableStateOf("") }
    val total = counts.values.sum()
    val topics = ExamBank.topics(exam)
    val color = MaterialTheme.colorScheme

    fun setCounts(value: Map<Int, Int>) { countsEncoded = ArrayList(value.filterValues { it > 0 }.map { "${it.key}:${it.value}" }) }
    fun save(work: SavedExam) {
        if (saved.none { it.id == work.id }) {
            saved = listOf(work) + saved
            ExamCollection.put(context, saved)
            notice = "Сохранено в сборник"
        }
    }
    fun closePreview() { preview = null; previewId = null; ExamCollection.clearDraft(context) }
    fun createPreview() {
        if (generating || total !in 1..120) return
        generating = true
        notice = ""
        val chosenExam = exam
        val chosenCounts = counts.toMap()
        val chosenCopies = copies
        val chosenTitle = title.trim().ifBlank { "Работа по русскому языку" }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val papers = ExamBank.variants(chosenExam, chosenCounts, chosenCopies)
                    val work = SavedExam(UUID.randomUUID().toString(), chosenTitle, chosenExam,
                        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("ru")).format(Date()), papers)
                    ExamCollection.storeDraft(context, work)
                    work
                }
            }
            result.onSuccess { preview = it; previewId = it.id }
                .onFailure { notice = "Не удалось создать работу: ${it.localizedMessage ?: "проверьте свободное место"}" }
            generating = false
        }
    }
    BackHandler(enabled = activePreview != null || mode == "collection") {
        if (activePreview != null) closePreview() else mode = "build"
    }
    delete?.let { work ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text("Удалить работу?") }, text = { Text(work.title) },
            confirmButton = { TextButton(onClick = {
                saved = saved.filterNot { it.id == work.id }; ExamCollection.put(context, saved); delete = null
            }) { Text("Удалить", color = color.error) } }, dismissButton = { TextButton(onClick = { delete = null }) { Text("Отмена") } })
    }
    if (activePreview != null) {
        ExamPreview(activePreview, activePreview.id in saved.map { it.id }, onBack = ::closePreview,
            onSave = { save(activePreview) })
        return
    }
    Column(Modifier.fillMaxSize()) {
      LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ExamTop("Конструктор", "Соберите задания для урока и сохраните ключи отдельно.", onBack) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(selected = mode == "build", onClick = { mode = "build" }, label = { Text("Новая работа") }, modifier = Modifier.weight(1f))
                FilterChip(selected = mode == "collection", onClick = { mode = "collection" }, label = { Text("Сборник (${saved.size})") }, modifier = Modifier.weight(1f))
            }
        }
        if (mode == "collection") {
            if (saved.isEmpty()) item {
                Card(shape = SheetShape) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Пока пусто", style = MaterialTheme.typography.titleLarge)
                        Text("Работы, сохранённые в конструкторе, появятся здесь.")
                        Button(onClick = { mode = "build" }, modifier = Modifier.fillMaxWidth()) { Text("Создать работу") }
                    }
                }
            }
            items(saved, key = { it.id }) { work ->
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(work.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text("${work.exam.label} · ${work.papers.size} вар. · ${work.papers.first().size} заданий", color = color.onSurfaceVariant)
                        Text(work.created, style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { preview = work; previewId = work.id }) { Text("Открыть") }
                            TextButton(onClick = { delete = work }) { Text("Удалить", color = color.error) }
                        }
                    }
                }
            }
        } else {
            item { ExamSwitcher(exam) { examName = it.name; setCounts(emptyMap()) } }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { setCounts(topics.associate { it.number to 1 }) }, modifier = Modifier.weight(1f)) { Text("Все типы × 1") }
                    TextButton(onClick = { setCounts(emptyMap()) }, modifier = Modifier.weight(1f)) { Text("Сбросить выбор") }
                }
            }
            item {
                OutlinedTextField(value = title, onValueChange = { title = it.take(100) }, label = { Text("Название работы") },
                    placeholder = { Text("Например: Пунктуация, 9 класс") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                Card(shape = SheetShape, colors = CardDefaults.cardColors(containerColor = color.primaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Учебный комплект", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        QuantityRow("Количество вариантов", "До 30 вариантов", copies, 30, 1) { copies = it }
                        Text("$total заданий × $copies вар.", fontWeight = FontWeight.Bold)
                        Text("Каждый вариант без повторов внутри. Между вариантами без повторов до исчерпания банка.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            topics.groupBy { it.section }.forEach { (section, rows) ->
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(section)
                        TextButton(onClick = {
                            val selected = rows.all { (counts[it.number] ?: 0) > 0 }
                            val next = counts.toMutableMap()
                            rows.forEach { if (selected) next.remove(it.number) else next[it.number] = 1 }
                            if (next.values.sum() <= 120) setCounts(next)
                        }) { Text(if (rows.all { (counts[it.number] ?: 0) > 0 }) "Снять" else "Выбрать все") }
                    }
                }
                items(rows, key = { "${exam.name}:${it.number}" }) { topic ->
                    val max = ExamBank.pool(exam, topic.number).size
                    val value = counts[topic.number] ?: 0
                    Surface(shape = RoundedCornerShape(16.dp), color = if (value > 0) color.primaryContainer else color.surfaceVariant.copy(alpha = .60f)) {
                        Box(Modifier.padding(12.dp)) {
                            QuantityRow("№ ${topic.number}. ${topic.title}", "$max в банке", value,
                                minOf(max, value + 120 - total)) { setCounts(counts + (topic.number to it)) }
                        }
                    }
                }
            }
            item {
                Text("Авторский учебный банк. Можно выбрать до 120 заданий в одном варианте. Сочинение и изложение в конструктор пока не входят.",
                    style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant)
                if (total > 0 && counts.any { (n, v) -> v * copies > ExamBank.pool(exam, n).size }) {
                    Text("В некоторых темах банк меньше запрошенного объёма: упражнения будут повторяться между вариантами после исчерпания банка.",
                        style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                Text("Перед сохранением откроется предпросмотр заданий и ключей.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))

            }
        }
        item { if (notice.isNotBlank()) Text(notice, color = color.primary); Spacer(Modifier.height(16.dp)) }
      }
      if (mode == "build") {
          Surface(color = color.surface, tonalElevation = 2.dp) {
              Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                  Button(onClick = ::createPreview, enabled = total in 1..120 && !generating,
                      modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                      if (generating) {
                          CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                          Spacer(Modifier.width(10.dp)); Text("Составляем...")
                      } else Text(if (total == 0) "Выберите задания" else "Составить $copies вар. · $total заданий")
                  }
              }
          }
      }
    }
}

@Composable
private fun ExamPreview(work: SavedExam, isSaved: Boolean, onBack: () -> Unit, onSave: () -> Unit) {
    val context = LocalContext.current
    var number by rememberSaveable(work.id) { mutableIntStateOf(0) }
    var keys by rememberSaveable(work.id) { mutableStateOf(false) }
    var notes by rememberSaveable(work.id) { mutableStateOf(false) }
    val content = remember(work, number, notes) {
        ExamBank.worksheet(work.exam, work.papers[number], "${work.title} — вариант ${number + 1}", notes)
    }
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ExamTop(work.title, "${work.exam.label} · ${work.papers.size} вар. · ${work.papers[number].size} заданий", onBack)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { number-- }, enabled = number > 0) { Text("‹") }
            Text("Вариант ${number + 1} из ${work.papers.size}", fontWeight = FontWeight.Medium)
            OutlinedButton(onClick = { number++ }, enabled = number < work.papers.lastIndex) { Text("›") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !keys, onClick = { keys = false }, label = { Text("Задания") })
            FilterChip(selected = keys, onClick = { keys = true }, label = { Text("Ключи") })
            if (keys) FilterChip(selected = notes, onClick = { notes = !notes }, label = { Text("Разбор") })
        }
        Surface(modifier = Modifier.weight(1f).fillMaxWidth(), shape = SheetShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                SelectionContainer { Text(if (keys) content.second else content.first, style = MaterialTheme.typography.bodyLarge) }
            }
        }
        Button(onClick = {
            val all = work.papers.mapIndexed { i, paper ->
                val (tasks, answers) = ExamBank.worksheet(work.exam, paper, "${work.title} — вариант ${i + 1}", notes)
                if (keys) answers else tasks
            }.joinToString("\n\n")
            shareExam(context, all, if (keys) "Поделиться ключами" else "Поделиться заданиями")
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (keys) "Поделиться ключами" else "Поделиться заданиями")
        }
        OutlinedButton(onClick = onSave, enabled = !isSaved, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(if (isSaved) "В сборнике ✓" else "Сохранить в сборник")
        }
    }
}
