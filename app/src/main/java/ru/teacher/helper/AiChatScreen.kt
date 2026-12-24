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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.Manifest
import android.os.Build
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val controller=AiChatController
    val snapshot by controller.state.collectAsState()
    LaunchedEffect(Unit){controller.initialize(context.applicationContext)}
    val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){}
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    // Keep the composer available above the IME, including short/landscape windows.
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val motion = remember { Prefs(context).motion }
    val chats=snapshot.chats
    var chatId by rememberSaveable { mutableStateOf<String?>(null) }
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(snapshot.loaded,snapshot.openRevision){
        if(snapshot.openRevision>0&&snapshot.requestedChat!=null){chatId=snapshot.requestedChat;initialized=true;controller.consumeOpenRequest()}
        else if(snapshot.loaded&&!initialized){chatId=chats.firstOrNull()?.id;initialized=true}
    }
    var draft by rememberSaveable { mutableStateOf("") }
    var historyOpen by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<AiConversation?>(null) }
    var voiceNotice by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var essayDialog by rememberSaveable{mutableStateOf(false)}
    var essaySource by rememberSaveable{mutableStateOf("")}
    var essayProblem by rememberSaveable{mutableStateOf("")}
    var essayText by rememberSaveable{mutableStateOf("")}
    var essayCheck by rememberSaveable{mutableStateOf(true)}
    val running=snapshot.operation
    val status=snapshot.status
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

    fun newChat() {
        chatId=null;draft="";notice="";controller.clearNotice();historyOpen=false
    }
    fun stop(){controller.cancel()}
    fun askNotificationPermission(){
        if(Prefs(context).aiBackground && Build.VERSION.SDK_INT>=33 &&
            ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(snapshot.operation?.id){
        if(snapshot.operation?.background==true)askNotificationPermission()
    }
    fun send(text:String=draft){
        val question=text.trim().take(4500)
        if(question.isEmpty()||busy)return
        val id=controller.submit(context,chatId,question,Prefs(context).aiBackground)?:return
        chatId=id;draft="";notice="";focus.clearFocus()
    }
    fun sendEssay(){
        val request=AiEssay.Request(essaySource.trim(),essayProblem.trim(),if(essayCheck)essayText.trim() else null)
        if(!request.valid()){notice="Заполните исходный текст, проблему и сочинение; общий объём до 6000 символов.";return}
        val id=controller.requestEssay(context,request.source,request.problem,request.essay,Prefs(context).aiBackground)?:return
        chatId=id;essayDialog=false;notice="";focus.clearFocus()
    }
    val op by rememberUpdatedState(snapshot.operation)
    DisposableEffect(Unit){onDispose{if((context as? Activity)?.isChangingConfigurations!=true)op?.takeIf{!it.background&&!it.installing}?.let{controller.cancel(it.id)}}}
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
            TextButton(onClick = { if(running?.let{!it.background&&!it.installing}==true)stop(); onBack() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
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
        if (!keyboardVisible) {
        Surface(color = colors.secondaryContainer, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(when(snapshot.modelState){
                    LocalAi.ModelState.READY->"На устройстве · без сети"
                    LocalAi.ModelState.BUNDLED->"Локальный ИИ · модель в сборке"
                    LocalAi.ModelState.DOWNLOAD_REQUIRED->"Локальный ИИ · модель не установлена"
                    LocalAi.ModelState.UNSUPPORTED->"Локальная модель недоступна на устройстве"
                    null->"Проверяю локальную модель…"
                }, style = MaterialTheme.typography.labelLarge,
                    color = colors.onSecondaryContainer, fontWeight = FontWeight.SemiBold)
                Text(LocalAi.MODEL_NAME, style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer)
                if(snapshot.modelState==LocalAi.ModelState.DOWNLOAD_REQUIRED){
                    Text("Банк заданий работает и без модели.",style=MaterialTheme.typography.bodySmall,color=colors.onSecondaryContainer)
                    FilledTonalButton(onClick={controller.install(context)},enabled=!busy&&snapshot.loaded,modifier=Modifier.fillMaxWidth()){Text("Установить модель · 1,12 ГБ")}
                }
            }
        }

        FilledTonalButton(onClick={essayDialog=true},enabled=!busy&&snapshot.loaded,
            modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp).heightIn(min=44.dp)){
            Text("Сочинение №27 · образец / проверка")
        }
        }
        if (turns.isEmpty()) {
            if (!keyboardVisible) FilledTonalButton(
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
                                    var expanded by rememberSaveable(turn.id){mutableStateOf(false)}
                                    val shown=if(turn.answer.length>2600&&!expanded) turn.answer.take(2600)+"\n…" else turn.answer
                                    SelectionContainer { Text(shown, style = MaterialTheme.typography.bodyMedium,
                                        color = if (turn.error) colors.onErrorContainer else colors.onSurface) }
                                    if(turn.answer.length>2600)TextButton(onClick={expanded=!expanded}){Text(if(expanded)"Свернуть" else "Открыть всю сборку")}
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { clipboard.setText(AnnotatedString(turn.answer)) }) { Text("Копировать") }
                                        if (turn.error && !turn.question.startsWith("Проверка сочинения")&&!turn.question.startsWith("Образец сочинения")) TextButton(onClick = { draft = turn.question.take(4500) }, enabled = !busy) { Text("Повторить") }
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
                if (notice.isNotBlank()||snapshot.notice.isNotBlank()) Text(notice.ifBlank{snapshot.notice}, style = MaterialTheme.typography.bodySmall,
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
                    Button(onClick = { send() }, enabled = draft.isNotBlank() && !busy && snapshot.loaded) { Text("Отправить") }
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
                controller.deleteChat(chat.id)
                if (chatId == chat.id) newChat()
                delete = null
            }) { Text("Удалить", color = colors.error) } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Отмена") } })
    }
    if(essayDialog) ModalBottomSheet(onDismissRequest={essayDialog=false}){
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=640.dp),contentPadding=PaddingValues(16.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)){
            item {
                Text("Сочинение ЕГЭ №27",style=MaterialTheme.typography.titleLarge)
                Text("Введите реальный исходный текст. ИИ даёт учебный образец или замечания по К1–К10. Это не официальный балл.",style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    FilterChip(selected=!essayCheck,onClick={essayCheck=false},label={Text("Образец")})
                    FilterChip(selected=essayCheck,onClick={essayCheck=true},label={Text("Проверка")})
                }
            }
            item {
                OutlinedTextField(essayProblem,{essayProblem=it.take(500)},label={Text("Проблема из задания")},modifier=Modifier.fillMaxWidth(),maxLines=3)
                OutlinedTextField(essaySource,{essaySource=it.take(5000)},label={Text("Исходный текст")},modifier=Modifier.fillMaxWidth(),minLines=4,maxLines=8)
                if(essayCheck){
                    OutlinedTextField(essayText,{essayText=it.take(3500)},label={Text("Ваше сочинение")},modifier=Modifier.fillMaxWidth(),minLines=4,maxLines=8)
                    Text("Примерное количество слов: ${AiEssay.wordCount(essayText,essayProblem)} (минимум 150)",style=MaterialTheme.typography.bodySmall)
                }
                val input=AiEssay.Request(essaySource,essayProblem,if(essayCheck)essayText else null)
                if(!input.valid())Text("Заполните поля, общий объём до 6000 символов.",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                Button(onClick={sendEssay()},enabled=input.valid()&&!busy&&snapshot.loaded,modifier=Modifier.fillMaxWidth()){
                    Text(if(essayCheck)"Проверить сочинение" else "Создать учебный образец")
                }
                TextButton(onClick={essayDialog=false},modifier=Modifier.fillMaxWidth()){Text("Закрыть")}
            }
        }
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
