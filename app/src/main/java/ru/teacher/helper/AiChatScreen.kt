package ru.teacher.helper

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private data class AiTurn(
    val id: String, val question: String, val answer: String? = null,
    val label: String = "", val error: Boolean = false,
)

private data class AiConversation(val id: String, val title: String, val turns: List<AiTurn>, val updated: Long)

/** Kept entirely separate from the old multitool chat file; no migration of captured text. */
private class AiHistory(context: Context) {
    private val prefs = context.getSharedPreferences("offline_ai_conversations", Context.MODE_PRIVATE)

    fun load(): List<AiConversation> = runCatching {
        val array = JSONArray(prefs.getString("chat_list_v1", "[]"))
        List(array.length()) { i ->
            val chat = array.getJSONObject(i)
            val turns = chat.getJSONArray("turns")
            AiConversation(
                chat.getString("id"), chat.getString("title"), List(turns.length()) { j ->
                    val turn = turns.getJSONObject(j)
                    val answer = if (turn.isNull("answer")) null else turn.getString("answer")
                    AiTurn(turn.getString("id"), turn.getString("question"),
                        answer ?: "Ответ не был завершён. Задайте вопрос ещё раз.",
                        turn.optString("label"), turn.optBoolean("error") || answer == null)
                }, chat.optLong("updated")
            )
        }.sortedByDescending { it.updated }
    }.getOrDefault(emptyList())

    fun store(chats: List<AiConversation>) {
        val array = JSONArray()
        chats.sortedByDescending { it.updated }.forEach { chat ->
            val turns = JSONArray()
            chat.turns.forEach { t ->
                turns.put(JSONObject().put("id", t.id).put("question", t.question)
                    .put("answer", t.answer ?: JSONObject.NULL).put("label", t.label).put("error", t.error))
            }
            array.put(JSONObject().put("id", chat.id).put("title", chat.title).put("updated", chat.updated).put("turns", turns))
        }
        // apply updates the in-process snapshot immediately and serializes writes to disk.
        prefs.edit().putString("chat_list_v1", array.toString()).apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val storage = remember { AiHistory(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    val motion = remember { Prefs(context).motion }
    var chats by remember { mutableStateOf(storage.load()) }
    var chatId by rememberSaveable { mutableStateOf(chats.firstOrNull()?.id) }
    var draft by rememberSaveable { mutableStateOf("") }
    var historyOpen by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<AiConversation?>(null) }
    var voiceNotice by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var running by remember { mutableStateOf<LocalAi.Request?>(null) }
    var status by remember { mutableStateOf("") }
    val current = chats.firstOrNull { it.id == chatId }
    val turns = current?.turns.orEmpty()
    val busy = running != null
    val list = rememberLazyListState()
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val recognized = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!recognized.isNullOrBlank()) {
                draft = (draft.trimEnd() + if (draft.isBlank()) "" else " ").plus(recognized).take(4500)
                notice = "Проверьте распознанный текст перед отправкой."
            }
        }
    }

    fun save(items: List<AiConversation>) {
        chats = items.sortedByDescending { it.updated }
        storage.store(chats)
    }

    fun update(chat: AiConversation) {
        save(chats.filterNot { it.id == chat.id } + chat)
    }

    fun newChat() {
        chatId = null
        draft = ""
        notice = ""
        historyOpen = false
    }

    fun stop() {
        running?.cancel()
        if (running != null) status = "Останавливаю…"
    }

    fun send(text: String = draft) {
        val question = text.trim().take(4500)
        if (question.isEmpty() || running != null) return
        val now = System.currentTimeMillis()
        val base = current ?: AiConversation(UUID.randomUUID().toString(),
            question.lineSequence().first().take(42), emptyList(), now)
        val history = base.turns.filter { it.answer != null && !it.error }.flatMap {
            listOf(LocalAi.Message("user", it.question), LocalAi.Message("assistant", it.answer.orEmpty()))
        }
        val turn = AiTurn(UUID.randomUUID().toString(), question)
        val request = LocalAi.request()
        chatId = base.id
        update(base.copy(turns = base.turns + turn, updated = now))
        draft = ""
        notice = ""
        focus.clearFocus()
        running = request
        status = "Готовлю ответ…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Agent.chat(context.applicationContext, question, history, request) { progress ->
                        scope.launch { if (running === request && !request.cancelled) status = progress }
                    }
                } catch (_: Exception) {
                    Agent.ChatReply("Не удалось обработать вопрос. Попробуйте ещё раз.", false, true)
                }
            }
            val conversation = chats.firstOrNull { it.id == base.id }
            if (conversation != null) {
                val completed = if (request.cancelled) turn.copy(answer = "Остановлено", error = true)
                    else turn.copy(answer = result.text, label = result.label, error = result.error)
                update(conversation.copy(turns = conversation.turns.map { if (it.id == turn.id) completed else it },
                    updated = System.currentTimeMillis()))
            }
            if (running === request) {
                running = null
                status = ""
            }
        }
    }

    // Cancellation also works when navigation tabs, Android back, or rotation dispose this screen.
    val latestRequest by rememberUpdatedState(running)
    DisposableEffect(Unit) { onDispose { latestRequest?.cancel() } }
    BackHandler(enabled = historyOpen) { historyOpen = false }

    LaunchedEffect(chatId, turns.size, turns.lastOrNull()?.answer) {
        if (turns.isNotEmpty()) {
            if (motion) list.animateScrollToItem(turns.lastIndex) else list.scrollToItem(turns.lastIndex)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { stop(); onBack() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text("‹ Назад")
            }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text("ИИ-агент", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(current?.title ?: "Новый диалог", style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
            }
            TextButton(onClick = { historyOpen = true }, enabled = !busy, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Чаты")
            }
            FilledTonalButton(onClick = { newChat() }, enabled = !busy, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Text("+", style = MaterialTheme.typography.titleLarge)
            }
        }
        Surface(color = colors.secondaryContainer, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("На устройстве · без сети", style = MaterialTheme.typography.labelLarge,
                    color = colors.onSecondaryContainer, fontWeight = FontWeight.SemiBold)
                Text(LocalAi.MODEL_NAME, style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer)
            }
        }

        if (turns.isEmpty()) {
            FilledTonalButton(
                onClick = { draft = "Составь 5 заданий по запятым с ключом ответов." },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).heightIn(min = 48.dp)
            ) { Text("Составить тест", fontWeight = FontWeight.SemiBold) }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text("Чем помочь сегодня?", style = MaterialTheme.typography.headlineMedium)
                    Text("Объясню правило, помогу решить задание или составить новый тест. История остаётся в этом приложении.",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
                }
                items(listOf(
                    "Решить задание" to "Помоги решить задание ЕГЭ по русскому языку: ",
                    "Объяснить правило" to "Объясни, когда пишется Н и НН, с примерами.",
                    "Подготовиться к ОГЭ" to "Как подготовиться к ОГЭ по русскому языку? Составь короткий план."
                )) { (label, query) ->
                    OutlinedCard(onClick = { draft = query }, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, fontWeight = FontWeight.SemiBold)
                            Text(query.trim(), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    Text("Нейросеть может ошибаться. Для итоговых экзаменационных вариантов проверяйте ключи.",
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                items(turns, key = { it.id }) { turn ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            modifier = Modifier.align(Alignment.End).widthIn(max = 540.dp).fillMaxWidth(.90f),
                            shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                            color = colors.primaryContainer
                        ) {
                            SelectionContainer {
                                Text(turn.question, modifier = Modifier.padding(14.dp),
                                    style = MaterialTheme.typography.bodyLarge, color = colors.onPrimaryContainer)
                            }
                        }
                        if (turn.answer != null) {
                            Surface(modifier = Modifier.align(Alignment.Start).fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp, 20.dp, 20.dp, 20.dp),
                                color = if (turn.error) colors.errorContainer else colors.surfaceVariant) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val answerColor = if (turn.error) colors.onErrorContainer else colors.onSurfaceVariant
                                    Text(turn.label.ifBlank { if (turn.error) "Статус" else "Помощник" },
                                        style = MaterialTheme.typography.labelLarge, color = answerColor, fontWeight = FontWeight.SemiBold)
                                    SelectionContainer { Text(turn.answer, style = MaterialTheme.typography.bodyLarge,
                                        color = if (turn.error) colors.onErrorContainer else colors.onSurface) }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { clipboard.setText(AnnotatedString(turn.answer)) }) { Text("Копировать") }
                                        if (turn.error) TextButton(onClick = { draft = turn.question }, enabled = !busy) { Text("Повторить") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(visible = busy) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(status, modifier = Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { stop() }) { Text("Стоп") }
            }
        }
        Surface(color = colors.surface, tonalElevation = 2.dp, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)) {
            Column(
                (if (motion) Modifier.animateContentSize() else Modifier).fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it.take(4500) },
                    modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 5,
                    shape = RoundedCornerShape(20.dp),
                    placeholder = { Text("Напишите вопрос…") }
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { voiceNotice = true }, enabled = !busy) { Text("Голос") }
                    Text("${draft.length}/4500", style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Button(onClick = { send() }, enabled = draft.isNotBlank() && !busy) { Text("Отправить") }
                }
            }
        }
    }

    if (historyOpen) ModalBottomSheet(onDismissRequest = { historyOpen = false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("История ИИ", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { newChat() }) { Text("Новый чат") }
            }
            Text("Отдельно от фотографий и словарей", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (chats.isEmpty()) item { Text("Пока нет диалогов", modifier = Modifier.padding(16.dp)) }
                items(chats, key = { it.id }) { chat ->
                    Surface(color = if (chat.id == chatId) colors.primaryContainer else colors.surfaceVariant,
                        shape = RoundedCornerShape(14.dp)) {
                        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { chatId = chat.id; draft = ""; notice = ""; historyOpen = false },
                                modifier = Modifier.weight(1f)) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(chat.title, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${chat.turns.size} сообщений", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            TextButton(onClick = { delete = chat }) { Text("Удалить", color = colors.error) }
                        }
                    }
                }
            }
        }
    }
    delete?.let { chat ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text("Удалить этот диалог?") },
            text = { Text("Локальная история «${chat.title}» будет удалена с устройства.") },
            confirmButton = { TextButton(onClick = {
                save(chats.filterNot { it.id == chat.id })
                if (chatId == chat.id) newChat()
                delete = null
            }) { Text("Удалить", color = colors.error) } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Отмена") } })
    }
    if (voiceNotice) AlertDialog(
        onDismissRequest = { voiceNotice = false }, title = { Text("Голосовой ввод") },
        text = { Text("Распознаёт речь системное приложение Android. Запросим режим без интернета, но приложение распознавания может использовать сеть. Готовый текст появится в поле для проверки.") },
        confirmButton = { TextButton(onClick = {
            voiceNotice = false
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Задайте вопрос помощнику")
            try { voice.launch(intent) } catch (_: Exception) {
                notice = "Распознавание речи недоступно. Можно написать вопрос или использовать микрофон клавиатуры."
            }
        }) { Text("Продолжить") } },
        dismissButton = { TextButton(onClick = { voiceNotice = false }) { Text("Отмена") } }
    )
}
