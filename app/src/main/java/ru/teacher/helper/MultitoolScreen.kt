package ru.teacher.helper

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val DRAFT_LIMIT = 12_000
private enum class MultiMode(val title: String, val action: String) {
    SOLVE("Задание", "Решить задание"),
    WORDS("Слова", "Проверить слова"),
    COMMAS("Запятые", "Найти места для проверки"),
}
private data class MultiReport(
    val mode: MultiMode,
    val analysis: Analysis? = null,
    val solved: Solver.Result? = null,
    val hints: List<LanguageReference.ContextHint> = emptyList(),
)

/** Photo/text worksheet, deliberately isolated from all generative AI paths. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MultitoolScreen(ready: Boolean, progress: Int, error: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val clip = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var mode by rememberSaveable { mutableStateOf(MultiMode.SOLVE) }
    var referencePage by rememberSaveable { mutableStateOf(false) }
    var historyPage by rememberSaveable { mutableStateOf(false) }
    var refSection by rememberSaveable { mutableStateOf(LanguageReference.Section.SPELLING) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTask by rememberSaveable { mutableIntStateOf(0) }
    var taskOpen by remember { mutableStateOf(false) }
    var stress by rememberSaveable { mutableStateOf(true) }
    var spell by rememberSaveable { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<MultiReport?>(null) }
    var notify by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    fun replaceDraft(value: String) {
        val limited = value.take(DRAFT_LIMIT)
        field = TextFieldValue(limited, TextRange(limited.length))
        report = null
        notify = if (value.length > DRAFT_LIMIT) "Оставлено $DRAFT_LIMIT символов. Большое задание лучше проверять частями." else ""
    }

    fun appendDraft(value: String) {
        if (value.isBlank()) return
        val old = field.text
        replaceDraft(if (old.isBlank()) value.trim() else old.trimEnd() + "\n\n" + value.trim())
    }

    fun insertAtSelection(value: String) {
        val from = minOf(field.selection.start, field.selection.end)
        val to = maxOf(field.selection.start, field.selection.end)
        val next = field.text.replaceRange(from, to, value)
        if (next.length <= DRAFT_LIMIT) {
            field = TextFieldValue(next, TextRange(from + value.length))
            report = null
            notify = ""
        } else notify = "Не более $DRAFT_LIMIT символов."
    }

    fun runCheck() {
        val raw = field.text.trim()
        if (busy || raw.isEmpty() || (!ready && mode != MultiMode.COMMAS)) return
        val chosen = mode
        val task = selectedTask
        val useSpell = spell
        val useStress = stress
        scope.launch {
            busy = true
            notify = ""
            status = "Проверка…"
            report = null
            focus.clearFocus()
            try {
                val result = withContext(Dispatchers.Default) {
                    when (chosen) {
                        MultiMode.WORDS -> MultiReport(chosen, analysis = Analyzer.run(raw, useStress, useSpell, false))
                        MultiMode.COMMAS -> MultiReport(chosen, hints = LanguageReference.punctuationHints(raw))
                        MultiMode.SOLVE -> {
                            // Existing deterministic OCR gap cleanup; no dependency on Agent or network.
                            val clean = Regex("(?<![А-Яа-яЁё])([А-Яа-яЁё]{1,3})(\\.\\.)\\s+(?=[а-яё])")
                                .replace(raw.replace('\u00a0', ' ')) { it.groupValues[1] + it.groupValues[2] }
                            val byTask = Tasks.handle(clean, task)
                            val byGap = if (byTask == null) Solver.run(clean, online = false) else null
                            MultiReport(chosen, solved = byTask ?: byGap,
                                analysis = if (byTask == null && byGap == null) Analyzer.run(raw, true, true, false) else null)
                        }
                    }
                }
                report = result
                // The first item contains the worksheet, the next is the result.
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify = "Не удалось обработать текст. ${e.message.orEmpty().take(180)}"
            } finally {
                status = ""
                busy = false
            }
        }
    }

    LaunchedEffect(report, referencePage, historyPage) {
        if (report != null && !referencePage && !historyPage) list.animateScrollToItem(1)
    }

    fun import(uri: Uri, photoFile: File? = null) {
        if (busy) return
        scope.launch {
            busy = true
            notify = ""
            status = "Читаю файл…"
            try {
                val got = withContext(Dispatchers.IO) {
                    val type = context.contentResolver.getType(uri).orEmpty()
                    when {
                        type.startsWith("text/") -> context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                            val out = CharArray(DRAFT_LIMIT + 1)
                            var n = 0
                            while (n < out.size) {
                                val count = reader.read(out, n, out.size - n)
                                if (count < 0) break
                                n += count
                            }
                            String(out, 0, n)
                        }.orEmpty()
                        type == "application/pdf" -> Ocr.runPdf(context, uri, { status = it })
                        else -> Ocr.run(context, uri) { status = it }
                    }
                }
                if (got.isBlank()) notify = "Текст не найден. Попробуйте снять задание ровнее или выбрать другое фото."
                else {
                    appendDraft(got)
                    if (notify.isEmpty()) notify = "Текст добавлен. Проверьте, как распознаны буквы и знаки, перед запуском."
                    referencePage = false
                    historyPage = false
                    list.scrollToItem(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify = "Не удалось открыть файл. ${e.message.orEmpty().take(180)}"
            } finally {
                status = ""
                busy = false
                photoFile?.delete()
            }
        }
    }

    val doc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) import(uri)
    }
    // A constant private cache file survives activity recreation while an external camera is open.
    val cameraFile = remember(context) { File(context.cacheDir, "multitool-shot.jpg") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cameraFile)
            import(uri, cameraFile)
        } else cameraFile.delete()
    }
    fun takePhoto() {
        try {
            cameraFile.delete()
            cameraFile.createNewFile()
            camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cameraFile))
        } catch (_: Exception) {
            cameraFile.delete()
            notify = "Не удалось открыть камеру. Используйте фото из галереи."
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Очистить черновик?") },
            text = { Text("Текст и результат текущей проверки будут удалены.") },
            confirmButton = { TextButton(onClick = { replaceDraft(""); confirmClear = false }) { Text("Очистить") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена") } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("‹ Назад") }
            Spacer(Modifier.weight(1f))
            Text("Мультитул", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = !referencePage && !historyPage, onClick = {
                referencePage = false; historyPage = false
            }, label = { Text("Текст") }, enabled = !busy)
            FilterChip(selected = referencePage, onClick = {
                referencePage = true; historyPage = false
            }, label = { Text("Справочник") }, enabled = !busy)
            FilterChip(selected = historyPage, onClick = {
                historyPage = true; referencePage = false
            }, label = { Text("История") }, enabled = !busy)
        }
        HorizontalDivider()
        if (historyPage) {
            LegacyArchivePage(Modifier.weight(1f)) { text ->
                appendDraft(text)
                historyPage = false
                referencePage = false
            }
        } else if (referencePage) {
            ReferencePage(refSection, query, { refSection = it }, { query = it }, Modifier.weight(1f))
        } else {
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                        ) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Рабочий лист", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text("Фото, текст и словарные правила. Работает на устройстве без ИИ.", style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { takePhoto() }, enabled = ready && !busy, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                                        Text("Снять фото")
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            try { doc.launch(arrayOf("image/*", "text/plain", "application/pdf")) }
                                            catch (_: Exception) { notify = "Выбор файлов недоступен." }
                                        },
                                        enabled = ready && !busy, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    ) { Text("Фото / PDF") }
                                }
                                Text("Фото и PDF распознаются локально (до 5 страниц PDF). Импорт добавляется в конец черновика.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (!ready) {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(if (error.isBlank()) "Подготовка словарей: $progress%" else "Словари не открылись", fontWeight = FontWeight.Medium)
                                    if (error.isBlank()) LinearProgressIndicator(progress = { (progress / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                                    else Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    Text("Справочник правил доступен сейчас.", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Text("1. Текст задания", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = field,
                            onValueChange = { next ->
                                if (next.text.length <= DRAFT_LIMIT) {
                                    if (next.text != field.text) { report = null; notify = "" }
                                    field = next
                                } else notify = "Не более $DRAFT_LIMIT символов."
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 5, maxLines = 12,
                            shape = RoundedCornerShape(20.dp),
                            placeholder = { Text("Сфотографируйте, вставьте или напишите задание…\nНапример: пр..ехать, бе..шумный") },
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(onClick = { clip.getText()?.text?.let { insertAtSelection(it) } }, enabled = !busy, label = { Text("Вставить") })
                            AssistChip(onClick = { insertAtSelection("..") }, enabled = !busy, label = { Text("Пропуск ..") })
                            AssistChip(onClick = {
                                val next = (Regex("\\((\\d+)\\)").findAll(field.text).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 0) + 1
                                insertAtSelection("($next)")
                            }, enabled = !busy, label = { Text("Пометка (1)") })
                            AssistChip(onClick = { confirmClear = true }, enabled = field.text.isNotBlank() && !busy, label = { Text("Очистить") })
                        }
                        if (notify.isNotEmpty()) Text(notify, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("2. Способ проверки", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MultiMode.entries.forEach { option ->
                                FilterChip(selected = mode == option, enabled = !busy, onClick = { mode = option; report = null }, label = { Text(option.title) })
                            }
                        }
                        AnimatedVisibility(mode == MultiMode.SOLVE) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { taskOpen = true }, enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                                ) { Text(if (selectedTask == 0) "Тип задания: автоматически  ▾" else Tasks.names[selectedTask] + "  ▾") }
                                DropdownMenu(expanded = taskOpen, onDismissRequest = { taskOpen = false }) {
                                    Tasks.names.forEachIndexed { index, name ->
                                        DropdownMenuItem(text = { Text(name) }, onClick = { selectedTask = index; taskOpen = false; report = null })
                                    }
                                }
                                Text("Подбор пропусков, ответы по словарю и правилам. Спорные варианты отмечаются.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        AnimatedVisibility(mode == MultiMode.WORDS) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = spell, enabled = !busy, onClick = { spell = !spell; report = null }, label = { Text("Орфография") })
                                FilterChip(selected = stress, enabled = !busy, onClick = { stress = !stress; report = null }, label = { Text("Ударения") })
                            }
                        }
                        AnimatedVisibility(mode == MultiMode.COMMAS) {
                            Text("Отмечает знакомые конструкции по пунктуационному справочнику. Смысл и грамматические связи нужно проверить самостоятельно.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = { runCheck() },
                            enabled = !busy && field.text.isNotBlank() && (ready || mode == MultiMode.COMMAS) && (mode != MultiMode.WORDS || spell || stress),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            shape = RoundedCornerShape(18.dp),
                        ) { Text(mode.action, style = MaterialTheme.typography.titleMedium) }
                        if (busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(status, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                report?.let { result ->
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.animateContentSize()) {
                            Text("Результат", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            result.solved?.let { SolvedCard(it) { clip.setText(AnnotatedString(it.answer)); notify = "Ответ скопирован." } }
                            result.analysis?.let { analysis ->
                                Text(if (result.mode == MultiMode.SOLVE) "Готовый ответ не найден. Разбор по словарю:" else "Разбор по словарю:", style = MaterialTheme.typography.bodyMedium)
                                DictionaryResult(analysis, result.mode == MultiMode.SOLVE || spell, result.mode == MultiMode.SOLVE || stress) { from, to ->
                                    replaceDraft(Analyzer.replaceToken(field.text, from, to))
                                    runCheck()
                                }
                            }
                            if (result.mode == MultiMode.COMMAS) {
                                if (result.hints.isEmpty()) Text("Знакомые сочетания не найдены. Это не означает, что все запятые расставлены верно.")
                                else {
                                    Text("Найдено мест для проверки: ${result.hints.size}. Это не список ошибок.", style = MaterialTheme.typography.bodyMedium)
                                    result.hints.take(100).forEach { hint ->
                                        val rule = LanguageReference.entries.first { it.key == hint.key }
                                        Card(Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(hint.phrase + " · " + rule.title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                                Text(hint.context, fontWeight = FontWeight.Medium)
                                                Text(rule.rule, style = MaterialTheme.typography.bodyMedium)
                                                Text(rule.example, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                    if (result.hints.size > 100) Text("Показаны первые 100 мест. Разделите текст на части.")
                                }
                                OutlinedButton(onClick = { refSection = LanguageReference.Section.PUNCTUATION; query = ""; referencePage = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Открыть справочник по запятым")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SolvedCard(result: Solver.Result, onCopy: () -> Unit) {
    var expanded by remember(result.answer, result.details) { mutableStateOf(false) }
    var copied by remember(result.answer) { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (result.answer.contains("автоматического ответа нет", ignoreCase = true)) "Подсказка" else "Ответ по правилам", style = MaterialTheme.typography.labelLarge)
            SelectionContainer { Text(result.answer, style = MaterialTheme.typography.titleLarge) }
            Text("При неоднозначном слове или сложной конструкции сверьте ответ с контекстом.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onCopy(); copied = true }) { Text(if (copied) "Скопировано" else "Копировать") }
                if (result.details.isNotBlank() && result.details != result.answer) TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Скрыть разбор" else "Разбор  ▾")
                }
            }
            AnimatedVisibility(expanded) {
                SelectionContainer { Text(result.details, style = MaterialTheme.typography.bodyMedium) }
            }
            if (result.brief.isNotBlank() && result.brief != result.answer && expanded) {
                SelectionContainer { Text(result.brief, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictionaryResult(result: Analysis, spell: Boolean, stress: Boolean, onPick: (String, String) -> Unit) {
    // Use normal themed text instead of the legacy fixed pastel highlights; chips show all flagged words separately.
    SelectionContainer {
        Text(result.text.text, style = MaterialTheme.typography.bodyLarge)
    }
    if (spell && result.errors.isEmpty()) {
        Text("По используемым правилам неизвестные слова не отмечены. Смысл, контекст и пунктуация этим не проверяются.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val groups = listOf("Не найдено в словаре" to result.errors, "Слова с пропусками" to result.patterns)
    groups.forEach { (title, items) ->
        if (items.isNotEmpty()) {
            Text("$title: ${items.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            items.take(80).forEach { (original, candidates) ->
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(original, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        if (candidates.isEmpty()) Text("Нет вариантов. Проверьте написание.", style = MaterialTheme.typography.bodySmall)
                        else {
                            Text("Нажмите, чтобы заменить все совпадения:", style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                candidates.forEach { candidate ->
                                    SuggestionChip(onClick = { onPick(original, candidate.word) }, label = { Text(candidate.label) })
                                }
                            }
                        }
                    }
                }
            }
            if (items.size > 80) Text("Показаны первые 80 слов. Проверяйте большой текст по частям.")
        }
    }
    if (stress && result.ambiguous.isNotEmpty()) {
        Text("Ударение зависит от значения", style = MaterialTheme.typography.titleMedium)
        result.ambiguous.take(80).forEach { (_, forms) -> SelectionContainer { Text(forms) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReferencePage(
    section: LanguageReference.Section, query: String,
    onSection: (LanguageReference.Section) -> Unit, onQuery: (String) -> Unit, modifier: Modifier,
) {
    val entries = remember(section, query) { LanguageReference.search(section, query) }
    val allCount = remember(section) { LanguageReference.entries.count { it.section == section } }
    LazyColumn(
        modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Справочник", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Краткие правила с примерами · без интернета", color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(section == LanguageReference.Section.SPELLING, { onSection(LanguageReference.Section.SPELLING) }, label = { Text("Орфография") })
                FilterChip(section == LanguageReference.Section.PUNCTUATION, { onSection(LanguageReference.Section.PUNCTUATION) }, label = { Text("Пунктуация") })
            }
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Поиск по словам или правилам") }, shape = RoundedCornerShape(18.dp))
            Text("${entries.size} из $allCount правил", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
        items(entries, key = { it.key }) { entry ->
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(entry.rule, style = MaterialTheme.typography.bodyMedium)
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(entry.example, Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (entries.isEmpty()) item { Text("Ничего не найдено. Проверьте запрос или смените раздел.") }
        item {
            Text("Авторские краткие объяснения на основе академических правил русского правописания и справочников «Грамоты.ру». Не заменяют полный нормативный словарь и не охватывают все исключения.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Old chats remain readable without altering chats.json or routing it into the new AI. */
@Composable
private fun LegacyArchivePage(modifier: Modifier, onImport: (String) -> Unit) {
    val context = LocalContext.current
    var chats by remember { mutableStateOf<List<Chat>?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        chats = withContext(Dispatchers.IO) { ChatStore.load(context.applicationContext).sortedByDescending { it.updated } }
    }
    val current = chats?.firstOrNull { it.id == selected }
    LazyColumn(
        modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Архив прежней версии", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Сохранённые задания и ответы доступны для чтения. Можно добавить текст в рабочий лист; записи не меняются.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (chats == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else if (current == null) {
            if (chats.isNullOrEmpty()) item { Text("В старом архиве нет сохранённых чатов.") }
            items(chats.orEmpty(), key = { it.id }) { chat ->
                Card(onClick = { selected = chat.id }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(chat.title, fontWeight = FontWeight.SemiBold)
                        Text("Сообщений: ${chat.turns.size}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else {
            item {
                TextButton(onClick = { selected = null }) { Text("‹ Все записи") }
                Text(current.title, style = MaterialTheme.typography.titleLarge)
            }
            items(current.turns, key = { it.id }) { turn ->
                var expanded by remember(turn.id) { mutableStateOf(false) }
                Card(Modifier.fillMaxWidth().animateContentSize()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Задание", style = MaterialTheme.typography.labelLarge)
                        SelectionContainer { Text(if (expanded) turn.input else turn.input.take(350) + if (turn.input.length > 350) "…" else "") }
                        turn.answer?.let { answer ->
                            Text("Сохранённый ответ", style = MaterialTheme.typography.labelLarge)
                            SelectionContainer { Text(if (expanded) answer else answer.take(350) + if (answer.length > 350) "…" else "") }
                        }
                        if (expanded && !turn.details.isNullOrBlank()) {
                            Text("Разбор", style = MaterialTheme.typography.labelLarge)
                            SelectionContainer { Text(turn.details.orEmpty()) }
                        }
                        if (turn.input.length > 350 || (turn.answer?.length ?: 0) > 350 || !turn.details.isNullOrBlank())
                            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Свернуть" else "Показать полностью") }
                        FilledTonalButton(onClick = { onImport(turn.input) }, modifier = Modifier.fillMaxWidth()) { Text("Добавить в черновик") }
                    }
                }
            }
        }
    }
}
