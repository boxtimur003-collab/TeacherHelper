package ru.teacher.helper

import android.net.Uri
import android.content.Intent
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.style.TextOverflow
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
    var wordPage by rememberSaveable { mutableStateOf(false) }
    var wordQuery by rememberSaveable { mutableStateOf("") }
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
    var columnPreview by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()

    fun openWord(input:String?=null) {
        if(busy)return
        if(input!=null) wordQuery=Wiktionary.normalizeWord(input) ?: return
        wordPage=true; referencePage=false; historyPage=false
        focus.clearFocus()
    }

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
                        MultiMode.WORDS -> MultiReport(chosen, analysis = Analyzer.run(raw, useStress, useSpell, false, explainWords=true))
                        MultiMode.COMMAS -> MultiReport(chosen, hints = LanguageReference.punctuationHints(raw))
                        MultiMode.SOLVE -> {
                            // Existing deterministic OCR gap cleanup; no dependency on Agent or network.
                            val clean = Regex("(?<![А-Яа-яЁё])([А-Яа-яЁё]{1,3})(\\.\\.)\\s+(?=[а-яё])")
                                .replace(raw.replace('\u00a0', ' ')) { it.groupValues[1] + it.groupValues[2] }
                            val byTask = Tasks.handle(clean, task)
                            val byGap = if (byTask == null) Solver.run(clean, online = false) else null
                            val solved=byTask ?: byGap
                            MultiReport(chosen, solved = solved,
                                analysis = if (solved == null || solved.wordSteps.isEmpty()) Analyzer.run(raw, true, true, false, explainWords=true) else null)
                        }
                    }
                }
                report = result
                // Import and editor occupy two items; the result follows.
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

    LaunchedEffect(report, referencePage, historyPage, wordPage) {
        if (report != null && !referencePage && !historyPage && !wordPage) list.animateScrollToItem(2)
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
                    wordPage = false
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

    columnPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { columnPreview = null },
            title = { Text("Две колонки: предпросмотр") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Только для двух отдельных заданий, не для таблиц и пар ответов. Проверьте порядок по оригиналу. Черновик не изменится.", style = MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        item { SelectionContainer { Text(preview) } }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                clip.setText(AnnotatedString(preview))
                notify = "Вариант по колонкам скопирован. Черновик не изменён."
                columnPreview = null
            }) { Text("Скопировать") } },
            dismissButton = { TextButton(onClick = { columnPreview = null }) { Text("Закрыть") } },
        )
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
        Box(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=2.dp)) {
            SectionHeader("Мультитул","Фото и текст",onBack)
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = !referencePage && !historyPage && !wordPage, onClick = {
                referencePage = false; historyPage = false; wordPage=false
            }, label = { Text("Текст") }, enabled = !busy)
            FilterChip(selected = wordPage, onClick = { openWord() },
                label = { Text("Слово") }, enabled = !busy)
            FilterChip(selected = referencePage, onClick = {
                referencePage = true; historyPage = false; wordPage=false
            }, label = { Text("Справочник") }, enabled = !busy)
            FilterChip(selected = historyPage, onClick = {
                historyPage = true; referencePage = false; wordPage=false
            }, label = { Text("История") }, enabled = !busy)
        }
        HorizontalDivider()
        if (wordPage) {
            WordAnalysisPage(wordQuery,{wordQuery=it},ready,Modifier.weight(1f))
        } else if (historyPage) {
            LegacyArchivePage(Modifier.weight(1f)) { text ->
                appendDraft(text)
                historyPage = false
                referencePage = false
                wordPage = false
            }
        } else if (referencePage) {
            ReferencePage(refSection, query, { refSection = it }, { query = it }, Modifier.weight(1f),ready)
        } else {
            DraftActionBar(
                busy = busy,
                hasText = field.text.isNotBlank(),
                onJump = { scope.launch { list.animateScrollToItem(1) } },
                onCopy = { clip.setText(AnnotatedString(field.text)); notify = "Черновик скопирован." },
                onClear = { confirmClear = true },
            )
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { takePhoto() }, enabled = ready && !busy, modifier = Modifier.weight(1f).heightIn(min = 46.dp)) {
                                        Text("Снять фото")
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            try { doc.launch(arrayOf("image/*", "text/plain", "application/pdf")) }
                                            catch (_: Exception) { notify = "Выбор файлов недоступен." }
                                        },
                                        enabled = ready && !busy, modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                                    ) { Text("Фото / PDF") }
                                }
                                Text("Распознавание на устройстве · PDF до 5 страниц. Текст добавится в черновик.", style = MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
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
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Текст задания", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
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
                            minLines = 4, maxLines = 12,
                            shape = RoundedCornerShape(12.dp),
                            placeholder = { Text("Сфотографируйте, вставьте или напишите задание…\nНапример: пр..ехать, бе..шумный") },
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(onClick = { clip.getText()?.text?.let { insertAtSelection(it) } }, enabled = !busy, label = { Text("Вставить") })
                            AssistChip(onClick = { insertAtSelection("..") }, enabled = !busy, label = { Text("Пропуск ..") })
                            AssistChip(onClick = {
                                val next = (Regex("\\((\\d+)\\)").findAll(field.text).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 0) + 1
                                insertAtSelection("($next)")
                            }, enabled = !busy, label = { Text("Пометка (1)") })
                        }
                        val columnOrder = remember(field.text) { OcrColumnPreview.twoNumberedBlocks(field.text) }
                        if (columnOrder != null) {
                            OutlinedButton(onClick = { columnPreview = columnOrder }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text("Просмотреть по двум колонкам")
                            }
                        }
                        val selectedWord=remember(field.selection,field.text){
                            Wiktionary.selectedWord(field.text,field.selection.start,field.selection.end)
                        }
                        if(selectedWord!=null) {
                            OutlinedButton(onClick={openWord(selectedWord)},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                                Text("Разобрать слово «$selectedWord»")
                            }
                        } else if(!field.selection.collapsed) {
                            Text("Для отдельного разбора выделите одно целое слово без пропусков. Несколько слов можно проверить кнопкой «Проверить слова».",
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (notify.isNotEmpty()) Text(notify, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Способ проверки", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MultiMode.entries.forEach { option ->
                                FilterChip(selected = mode == option, enabled = !busy, onClick = { mode = option; report = null }, label = { Text(option.title) })
                            }
                        }
                        AnimatedVisibility(mode == MultiMode.SOLVE) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { taskOpen = true }, enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                                ) { Text(if (selectedTask == 0) "Автоматически определить тип  ▾" else Tasks.names[selectedTask] + "  ▾",maxLines=2,overflow=TextOverflow.Ellipsis) }
                                if(taskOpen) TaskPicker(selectedTask,onClose={taskOpen=false},onSelect={index->
                                    selectedTask=index;taskOpen=false;report=null
                                })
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
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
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
                            result.solved?.let {
                                SolvedCard(it) { clip.setText(AnnotatedString(it.answer)); notify = "Ответ скопирован." }
                                if(it.wordSteps.isEmpty()) Text("Для этого типа надёжный разбор решения каждого слова пока недоступен. Ниже — только словарная проверка распознанных слов.",style=MaterialTheme.typography.bodySmall)
                            }
                            result.analysis?.let { analysis ->
                                Text(if (result.mode == MultiMode.SOLVE && result.solved==null) "Готовый ответ не найден. Разбор по словарю:" else "Разбор по словарю:", style = MaterialTheme.typography.bodyMedium)
                                DictionaryResult(analysis, result.mode == MultiMode.SOLVE || spell, result.mode == MultiMode.SOLVE || stress,
                                    onLookup={word->query=word;refSection=LanguageReference.Section.SPELLING;referencePage=true;historyPage=false}) { from, to ->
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
                    val steps=result.solved?.wordSteps?.takeIf{it.isNotEmpty()} ?: result.analysis?.wordSteps.orEmpty()
                    if(steps.isNotEmpty()){
                        item {
                            Text("Разбор слов · ${steps.size}",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                            Text("Отдельно для распознанных слов, в порядке проверки. Остальные части задания этим списком не проверены.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(steps.size,key={i->"word-step-$i"}) { i ->
                            val step=steps[i]
                            OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)){
                                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    Text("${i+1}. ${step.original}",fontWeight=FontWeight.SemiBold)
                                    if(step.outcome.isNotBlank())Text(step.outcome,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary)
                                    Text(step.explanation,style=MaterialTheme.typography.bodyMedium)
                                    val word=step.lookupWord?.let(Wiktionary::normalizeWord) ?: Wiktionary.normalizeWord(step.original)
                                    if(word!=null) TextButton(onClick={openWord(word)},enabled=!busy){Text("Разобрать слово «$word»")}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Fixed actions stay reachable even when the worksheet fills the scroll area. */
@Composable
private fun DraftActionBar(
    busy: Boolean,
    hasText: Boolean,
    onJump: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onJump, enabled = !busy, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 2.dp)) { Text("К тексту", maxLines = 1) }
        TextButton(onClick = onCopy, enabled = !busy && hasText, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 2.dp)) { Text("Копировать", maxLines = 1) }
        TextButton(onClick = onClear, enabled = !busy && hasText, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 2.dp)) { Text("Очистить", maxLines = 1) }
    }
}

/** Bounded sheet replaces the overflowing platform dropdown. */
@Composable
private fun TaskPicker(selected:Int,onClose:()->Unit,onSelect:(Int)->Unit){
    var q by rememberSaveable { mutableStateOf("") }
    val screen=LocalConfiguration.current.screenHeightDp
    val groups=remember(q){
        val needle=q.trim().lowercase().replace('ё','е')
        Tasks.names.withIndex().filter{it.index!=0 && it.value.lowercase().replace('ё','е').contains(needle)}
            .groupBy{when(it.index){in 1..3,in 22..26 -> "Работа с текстом";in 4..8 -> "Нормы речи";in 9..15 -> "Орфография";else -> "Пунктуация"}}
    }
    Dialog(onDismissRequest=onClose){
        Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surface,
            modifier=Modifier.fillMaxWidth()){
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Text("Тип задания ЕГЭ",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                OutlinedTextField(q,{q=it.take(100)},modifier=Modifier.fillMaxWidth(),singleLine=true,
                    label={Text("Номер или название")},placeholder={Text("Например, 15 или НН")})
                FilledTonalButton(onClick={onSelect(0)},modifier=Modifier.fillMaxWidth()){
                    Text(if(selected==0)"Автоматически · выбрано" else "Автоматически")
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max=(screen*.46f).coerceIn(90f,330f).dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                    groups.forEach{(group,entries)->
                        item{Text(group,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(top=6.dp))}
                        items(entries,key={it.index}){entry->
                            TextButton(onClick={onSelect(entry.index)},modifier=Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=6.dp,vertical=5.dp)){
                                Row(Modifier.fillMaxWidth()){
                                    Text(entry.value,Modifier.weight(1f),color=MaterialTheme.colorScheme.onSurface)
                                    if(selected==entry.index)Text("✓",color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
                                }
                            }
                        }
                    }
                    if(groups.isEmpty())item{Text("Не найдено. Попробуйте другое слово.",style=MaterialTheme.typography.bodySmall)}
                }
                TextButton(onClick=onClose,modifier=Modifier.align(Alignment.End)){Text("Закрыть")}
            }
        }
    }
}

private data class LocalWordResult(val known:Boolean,val forms:List<String>,val suggestions:List<String>,val invalidStress:Boolean)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordReferenceCard(query:String,ready:Boolean) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val word=ReferenceLookup.word(query)
    var checked by remember(word){mutableStateOf<LocalWordResult?>(null)}
    var checking by remember(word){mutableStateOf(false)}
    var status by remember(word){mutableStateOf("")}
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.primaryContainer)){
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text("Словарная проверка",fontWeight=FontWeight.SemiBold)
            if(word==null)Text("Введите одно русское слово, чтобы проверить написание и ударение. Полный текст и фото не отправляются.",style=MaterialTheme.typography.bodySmall)
            else {
                Text(word,style=MaterialTheme.typography.titleMedium)
                FilledTonalButton(enabled=ready&&!checking,onClick={
                    scope.launch{
                        checking=true;status=""
                        try{checked=withContext(Dispatchers.Default){
                            val exact=Dict.exactKnown(word)
                            val positions=Dict.stressPositions(word)
                            val invalid=ReferenceLookup.hasInvalidStressPosition(word,positions)
                            LocalWordResult(exact,if(invalid)emptyList()else ReferenceLookup.stressed(word,positions),if(exact)emptyList()else Dict.suggest(word,6),invalid)
                        }}catch(e:CancellationException){throw e}
                        catch(e:Exception){status="Локальный поиск не завершён"}
                        finally{checking=false}
                    }
                }){Text(if(checking)"Проверяем…" else "Проверить локально")}
                if(!ready)Text("Словари ещё открываются; сайты можно открыть ниже.",style=MaterialTheme.typography.bodySmall)
                if(checking)LinearProgressIndicator(Modifier.fillMaxWidth())
                checked?.let{data->
                    Text(if(data.known)"Точная форма есть в локальной базе." else "Точная форма не найдена в локальной базе.")
                    if(data.invalidStress)Text("Позиция в локальном словаре непригодна для проверки ударения. Сверьте по другому словарю.",style=MaterialTheme.typography.bodySmall)
                    else if(data.forms.isNotEmpty())Text("Ударение: "+data.forms.joinToString(" / "))
                    else Text("Данные об ударении отсутствуют.",style=MaterialTheme.typography.bodySmall)
                    if(data.suggestions.isNotEmpty())Text("Возможные формы: "+data.suggestions.joinToString(", "),style=MaterialTheme.typography.bodySmall)
                    Text("База не заменяет современный академический словарь; омонимы сверяйте по смыслу.",style=MaterialTheme.typography.bodySmall)
                }
                Text("Сверить в браузере (передаётся только «$word»):",style=MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf(ReferenceLookup.Source.GRAMOTA to "Грамота.ру",ReferenceLookup.Source.AKADEMOS to "Академос РАН",
                        ReferenceLookup.Source.GOOGLE_GRAMOTA to "Google · Грамота").forEach{(source,title)->
                        TextButton(onClick={
                            val link=ReferenceLookup.url(source,word)
                            if(link!=null) runCatching {context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link)))}
                                .onFailure{status="Браузер недоступен"}
                        }){Text(title)}
                    }
                }
                if(status.isNotBlank())Text(status,style=MaterialTheme.typography.bodySmall)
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
private fun DictionaryResult(result: Analysis, spell: Boolean, stress: Boolean, onLookup:(String)->Unit, onPick: (String, String) -> Unit) {
    // Use normal themed text instead of the legacy fixed pastel highlights; chips show all flagged words separately.
    SelectionContainer {
        Text(result.text.text, style = MaterialTheme.typography.bodyLarge)
    }
    if (spell && result.errors.isEmpty() && result.mixedScriptWords.isEmpty()) {
        Text("По используемым правилам неизвестные слова не отмечены. Смысл, контекст и пунктуация этим не проверяются.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (result.mixedScriptWords.isNotEmpty()) {
        Text("Смешаны кириллица и латиница: ${result.mixedScriptWords.size}", style = MaterialTheme.typography.titleMedium)
        Text("Это может быть обычное написание или ошибка распознавания. Сверьте исходный текст вручную; автоматической замены нет.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        result.mixedScriptWords.take(80).forEach { word -> SelectionContainer { Text(word) } }
        if (result.mixedScriptWords.size > 80) Text("Показаны первые 80 слов. Проверяйте большой текст по частям.")
    }
    val groups = listOf("Не найдено в словаре" to result.errors, "Слова с пропусками" to result.patterns)
    groups.forEach { (title, items) ->
        if (items.isNotEmpty()) {
            Text("$title: ${items.size}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            items.take(80).forEach { (original, candidates) ->
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(original, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        if(ReferenceLookup.word(original)!=null) TextButton(onClick={onLookup(original)}){Text("Сверить в словаре")}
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
    if (stress && result.stressIssues.isNotEmpty()) {
        Text("Проверьте указанное ударение", style = MaterialTheme.typography.titleMedium)
        Text("Показан единственный вариант из локального словаря; черновик не изменён.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        result.stressIssues.take(80).forEach { (original, expected) ->
            SelectionContainer { Text("$original → $expected") }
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
    onSection: (LanguageReference.Section) -> Unit, onQuery: (String) -> Unit, modifier: Modifier, ready:Boolean,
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
            if(section==LanguageReference.Section.SPELLING)WordReferenceCard(query,ready)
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
        if (entries.isEmpty()) item { Text("В кратком справочнике нет подходящего правила. Можно проверить слово в словаре.") }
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
