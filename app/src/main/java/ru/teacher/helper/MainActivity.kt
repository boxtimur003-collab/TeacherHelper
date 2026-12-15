package ru.teacher.helper

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val BG = Color(0xFF202126)
private val SURF = Color(0xFF33353D)
private val SURF2 = Color(0xFF3C3F48)
private val FG = Color(0xFFE8EAED)
private val MUTED = Color(0xFF9AA0A6)
private val ACC = Color(0xFF8AB4F8)
private val SEND = Color(0xFF3B4B8F)
private val RED_C = Color(0xFFF28B82)
private val GREEN_C = Color(0xFF81C995)

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("p", 0)
    var repo: String
        get() = p.getString("repo", null) ?: BuildConfig.DEFAULT_REPO
        set(v) { p.edit().putString("repo", v).apply() }
    var token: String
        get() = p.getString("token", "") ?: ""
        set(v) { p.edit().putString("token", v).apply() }
    var auto: Boolean
        get() = p.getBoolean("auto", true)
        set(v) { p.edit().putBoolean("auto", v).apply() }
    var stress: Boolean
        get() = p.getBoolean("stress", true)
        set(v) { p.edit().putBoolean("stress", v).apply() }
    var spell: Boolean
        get() = p.getBoolean("spell", true)
        set(v) { p.edit().putBoolean("spell", v).apply() }
    var solve: Boolean
        get() = p.getBoolean("solve", true)
        set(v) { p.edit().putBoolean("solve", v).apply() }
    var agent: Boolean
        get() = p.getBoolean("agent", false)
        set(v) { p.edit().putBoolean("agent", v).apply() }
    var apiKey: String
        get() = p.getString("apiKey", "") ?: ""
        set(v) { p.edit().putString("apiKey", v).apply() }
    var model: String
        get() = p.getString("model", null) ?: Agent.DEFAULT_MODEL
        set(v) { p.edit().putString("model", v).apply() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = ACC, background = BG, surface = BG, onSurface = FG, onBackground = FG,
                    surfaceVariant = SURF, onSurfaceVariant = MUTED,
                ),
            ) { App() }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val cs = remember { ChatsState(ctx.applicationContext) }
    var screen by remember { mutableStateOf(0) } // 0 — чат, 1 — настройки, 2 — список чатов
    var ready by remember { mutableStateOf(Dict.ready) }
    var prog by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf("") }
    var upd by remember { mutableStateOf<UpdateInfo?>(null) }

    LaunchedEffect(Unit) {
        val r = withContext(Dispatchers.IO) { runCatching { Dict.init(ctx.applicationContext) { prog = it } } }
        r.exceptionOrNull()?.let { err = "${it.javaClass.simpleName}: ${it.message}" }
        ready = Dict.ready
    }
    // Сохранённые чаты подгружаются при запуске
    LaunchedEffect(Unit) {
        val l = withContext(Dispatchers.IO) { ChatStore.load(ctx.applicationContext) }
        cs.setAll(l)
    }
    // Автопроверка при каждом заходе в приложение
    LaunchedEffect(Unit) {
        if (prefs.auto && prefs.repo.isNotBlank()) {
            upd = withContext(Dispatchers.IO) {
                runCatching { Updater.check(prefs.repo, prefs.token, BuildConfig.GIT_SHA) }.getOrNull()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(BG).systemBarsPadding().imePadding()) {
        when (screen) {
            0 -> MainScreen(prefs, cs, ready, prog, err, upd, { screen = 1 }, { screen = 2 })
            1 -> {
                BackHandler { screen = 0 }
                SettingsScreen(prefs, upd, { upd = it }) { screen = 0 }
            }
            else -> {
                BackHandler { screen = 0 }
                HistoryScreen(cs) { screen = 0 }
            }
        }
    }
}

@Composable
fun Pill(label: String, color: Color = SURF2, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.width(56.dp).height(44.dp).clip(RoundedCornerShape(22.dp))
            .background(if (enabled) color else color.copy(alpha = 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 20.sp, color = FG) }
}

/** Список слов с вариантами: каждый вариант — кнопка, по нажатию слово в тексте заменяется. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SugList(items: List<Pair<String, List<Sug>>>, color: Color, onPick: (String, String) -> Unit) {
    items.forEach { (w, sugs) ->
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Text(w, color = color, fontSize = 17.sp)
            if (sugs.isEmpty()) {
                Text("вариантов нет", color = MUTED, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
            } else {
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sugs.forEach { s ->
                        Box(
                            Modifier.clip(RoundedCornerShape(16.dp)).background(SURF2)
                                .clickable { onPick(w, s.word) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text(s.label, color = FG, fontSize = 17.sp) }
                    }
                }
            }
        }
    }
}

/** Разбор текста: ударения, орфография, шаблоны с пропусками. */
@Composable
fun AnalysisView(r: Analysis, spell: Boolean, stress: Boolean, onReplace: (String, String) -> Unit) {
    SelectionContainer { Text(r.text, fontSize = 20.sp, lineHeight = 32.sp, color = FG) }
    Spacer(Modifier.height(16.dp))
    if (spell) {
        if (r.errors.isEmpty()) {
            Text("Орфография: ошибок не найдено", color = MUTED, fontSize = 15.sp)
        } else {
            Text("Нет в словаре (красным). Нажмите на вариант, чтобы заменить слово:", color = MUTED, fontSize = 15.sp)
            SugList(r.errors, RED_C, onReplace)
        }
        Spacer(Modifier.height(8.dp))
    }
    if (r.patterns.isNotEmpty()) {
        Text("Пропущенные буквы (зелёным). Нажмите на слово, чтобы подставить:", color = MUTED, fontSize = 15.sp)
        SugList(r.patterns, GREEN_C, onReplace)
        Spacer(Modifier.height(8.dp))
    }
    if (stress && r.ambiguous.isNotEmpty()) {
        Text("Ударение зависит от формы слова (синим):", color = MUTED, fontSize = 15.sp)
        r.ambiguous.forEach { (_, v) -> Text(v, color = FG, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/** Сообщение пользователя справа и ответ слева — как в обычном чате. */
@Composable
fun TurnView(t: Turn, an: Analysis?, onReplace: (String, String) -> Unit) {
    var details by remember(t.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp)).background(SEND).padding(horizontal = 14.dp, vertical = 10.dp)) {
                SelectionContainer { Text(t.input, color = FG, fontSize = 16.sp, maxLines = 10, overflow = TextOverflow.Ellipsis) }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (t.answer != null) {
            // только готовый ответ; разбор — по нажатию
            SelectionContainer { Text(t.answer, fontSize = 24.sp, lineHeight = 34.sp, color = FG) }
            if (!t.details.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    if (details) "Скрыть разбор" else "Показать разбор", color = ACC, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { details = !details }.padding(vertical = 6.dp),
                )
                if (details) SelectionContainer { Text(t.details, fontSize = 15.sp, lineHeight = 22.sp, color = MUTED) }
            }
        } else if (an == null) {
            Text("…", color = MUTED, fontSize = 18.sp)
        } else {
            AnalysisView(an, t.spell, t.stress, onReplace)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    prefs: Prefs, cs: ChatsState, ready: Boolean, prog: Int, err: String, upd: UpdateInfo?,
    onSettings: () -> Unit, onHistory: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var stress by remember { mutableStateOf(prefs.stress) }
    var spell by remember { mutableStateOf(prefs.spell) }
    var solve by remember { mutableStateOf(prefs.solve) }
    var agent by remember { mutableStateOf(prefs.agent) }
    // разборы текстов (id хода → (текст, разбор)); считаются по мере показа и при смене слова
    val analyses = remember { mutableStateMapOf<String, Pair<String, Analysis>>() }
    val listState = rememberLazyListState()
    val chat = cs.current
    val turns = chat?.turns ?: emptyList()

    // отправка сообщения: ответ сохраняется в чате сразу
    fun send(raw: String) {
        val t = raw.trim()
        if (t.isEmpty() || working) return
        scope.launch {
            working = true
            val id = UUID.randomUUID().toString()
            val ts = System.currentTimeMillis()
            if (agent) {
                if (prefs.apiKey.isBlank()) {
                    busy = "Для ИИ-агента укажите ключ Anthropic API: ⚙ → Настройки"
                    working = false
                    return@launch
                }
                busy = "ИИ-агент решает… (может занять до минуты)"
                val hist = cs.current?.turns?.filter { it.answer != null }?.takeLast(6)?.map { it.input to it.answer!! } ?: emptyList()
                val r = withContext(Dispatchers.IO) { runCatching { Agent.solve(prefs.apiKey, prefs.model, hist, t) } }
                val ans = r.getOrNull()
                if (ans == null) {
                    busy = "Ошибка ИИ-агента: ${r.exceptionOrNull()?.message ?: "нет ответа"}"
                } else {
                    cs.add(Turn(id, t, ans, null, stress, spell, ts))
                    text = ""
                    busy = ""
                }
            } else {
                busy = if (solve) "Решаю…" else "Проверяю…"
                val r = withContext(Dispatchers.Default) { Analyzer.run(t, stress, spell, solve) }
                if (r.answer != null) {
                    cs.add(Turn(id, t, r.answer, r.details, stress, spell, ts))
                } else {
                    analyses[id] = t to r
                    cs.add(Turn(id, t, null, null, stress, spell, ts))
                }
                text = ""
                busy = ""
            }
            working = false
        }
    }

    fun ocr(uri: Uri, pdf: Boolean = false) {
        scope.launch {
            busy = if (pdf) "Распознаю PDF (до 5 страниц)…" else "Распознаю текст…"
            val t = withContext(Dispatchers.Default) {
                runCatching { if (pdf) Ocr.runPdf(ctx, uri) else Ocr.run(ctx, uri) }.getOrDefault("")
            }
            if (t.isBlank()) {
                busy = "Текст на фото не найден. Попробуйте снять ровнее и при хорошем свете."
            } else {
                send(t.trim())
            }
        }
    }

    // «+»: фото из галереи, текстовый файл или PDF
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val type = ctx.contentResolver.getType(uri) ?: ""
            when {
                type.startsWith("text/") -> scope.launch {
                    busy = "Читаю файл…"
                    val t = withContext(Dispatchers.IO) {
                        runCatching { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText().take(200000) } }.getOrDefault("")
                    }
                    if (t.isBlank()) busy = "Файл пустой или не читается" else send(t.trim())
                }
                type == "application/pdf" -> ocr(uri, pdf = true)
                else -> ocr(uri)
            }
        }
    }
    val photoFile = remember { File(ctx.cacheDir, "shot.jpg") }
    val shot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) ocr(FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", photoFile))
    }

    // новое сообщение или статус — прокручиваем вниз
    LaunchedEffect(turns.size, busy) {
        val n = turns.size + (if (busy.isNotEmpty()) 1 else 0)
        if (n > 0) listState.animateScrollToItem(n - 1)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onHistory), contentAlignment = Alignment.Center) {
                Text("☰", fontSize = 22.sp, color = FG)
            }
            Text(
                chat?.title ?: "Помощник учителя", Modifier.weight(1f).padding(horizontal = 4.dp), textAlign = TextAlign.Center,
                fontSize = 17.sp, color = FG, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable { cs.newChat(); text = ""; busy = "" },
                contentAlignment = Alignment.Center,
            ) { Text("+", fontSize = 28.sp, color = FG) }
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onSettings), contentAlignment = Alignment.Center) {
                Text("⚙", fontSize = 22.sp, color = FG)
                if (upd?.available == true) {
                    Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(10.dp).background(ACC, CircleShape))
                }
            }
        }

        if (upd?.available == true) {
            Box(
                Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SURF)
                    .clickable(onClick = onSettings).padding(14.dp),
            ) { Text("Доступна новая сборка. Нажмите, чтобы обновить.", color = ACC, fontSize = 15.sp) }
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        ) {
            if (turns.isEmpty()) {
                item {
                    Spacer(Modifier.height(100.dp))
                    Text(
                        if (ready) "Какой текст проверить?" else if (err.isNotEmpty()) "Не удалось открыть словари" else "Открываю словари… $prog%",
                        Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 28.sp, lineHeight = 34.sp, color = FG,
                    )
                    if (!ready && err.isEmpty()) {
                        Spacer(Modifier.height(20.dp))
                        LinearProgressIndicator(progress = { prog / 100f }, modifier = Modifier.fillMaxWidth(), color = ACC, trackColor = SURF)
                    }
                    if (err.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        SelectionContainer { Text(err, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 14.sp, color = RED_C) }
                    }
                    if (ready) {
                        Spacer(Modifier.height(10.dp))
                        Text("Сфотографируйте задание, прикрепите файл или вставьте текст", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 15.sp, color = MUTED)
                    }
                }
            }
            items(turns, key = { it.id }) { t ->
                if (t.answer == null) {
                    // разбор не хранится в чате: считаем по тексту (после перезапуска и после замены слова)
                    LaunchedEffect(t.id, t.input, t.stress, t.spell) {
                        val cur = analyses[t.id]
                        if (cur == null || cur.first != t.input) {
                            analyses[t.id] = t.input to withContext(Dispatchers.Default) { Analyzer.run(t.input, t.stress, t.spell, false) }
                        }
                    }
                }
                TurnView(t, analyses[t.id]?.second) { from, to -> cs.replaceInput(t.id, from, to) }
            }
            if (busy.isNotEmpty()) {
                item { Text(busy, color = MUTED, fontSize = 15.sp, modifier = Modifier.padding(vertical = 8.dp)) }
            }
        }

        Column(
            Modifier.padding(10.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(SURF).padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = stress, onClick = { stress = !stress; prefs.stress = stress }, label = { Text("Ударения") })
                FilterChip(selected = spell, onClick = { spell = !spell; prefs.spell = spell }, label = { Text("Орфография") })
                FilterChip(selected = solve, onClick = { solve = !solve; prefs.solve = solve }, label = { Text("Ответ") })
                FilterChip(selected = agent, onClick = { agent = !agent; prefs.agent = agent }, label = { Text("ИИ-агент") })
            }
            TextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Вставьте или введите текст", color = MUTED) },
                modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = FG, unfocusedTextColor = FG, cursorColor = ACC,
                ),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill("+", enabled = ready) { pick.launch(arrayOf("image/*", "text/plain", "application/pdf")) }
                Spacer(Modifier.weight(1f))
                Pill("📷", enabled = ready) {
                    photoFile.delete(); photoFile.createNewFile()
                    shot.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", photoFile))
                }
                Spacer(Modifier.width(6.dp))
                Pill("➤", color = SEND, enabled = ready && text.isNotBlank() && !working) { send(text) }
            }
        }
    }
}

/** Список сохранённых чатов: открыть, удалить. */
@Composable
fun HistoryScreen(cs: ChatsState, onClose: () -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale("ru")) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Text("←", fontSize = 24.sp, color = FG)
            }
            Text("Чаты", fontSize = 20.sp, color = FG, modifier = Modifier.padding(start = 8.dp).weight(1f))
            Text(
                "+ Новый чат", color = ACC, fontSize = 16.sp,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { cs.newChat(); onClose() }.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
        if (cs.chats.isEmpty()) {
            Text("Пока нет сохранённых чатов", color = MUTED, fontSize = 16.sp, modifier = Modifier.padding(top = 24.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(cs.chats.sortedByDescending { it.updated }, key = { it.id }) { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { cs.open(c.id); onClose() }
                            .background(if (c.id == cs.currentId) SURF else Color.Transparent).padding(12.dp),
                    ) {
                        Text(c.title, color = FG, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${fmt.format(Date(c.updated))} · сообщений: ${c.turns.size}", color = MUTED, fontSize = 13.sp)
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                            if (confirm == c.id) { cs.delete(c.id); confirm = null } else confirm = c.id
                        }.padding(horizontal = 12.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (confirm == c.id) "Удалить?" else "🗑", color = if (confirm == c.id) RED_C else MUTED, fontSize = if (confirm == c.id) 15.sp else 20.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(prefs: Prefs, upd: UpdateInfo?, setUpd: (UpdateInfo?) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var repo by remember { mutableStateOf(prefs.repo) }
    var token by remember { mutableStateOf(prefs.token) }
    var auto by remember { mutableStateOf(prefs.auto) }
    var apiKey by remember { mutableStateOf(prefs.apiKey) }
    var model by remember { mutableStateOf(prefs.model) }
    var msg by remember { mutableStateOf("") }

    fun check() {
        scope.launch {
            msg = "Проверяю…"
            try {
                val r = withContext(Dispatchers.IO) { Updater.check(repo.trim(), token.trim(), BuildConfig.GIT_SHA) }
                setUpd(r)
                msg = if (r.available) "Найдена новая сборка" else if (r.building) "Новые коммиты есть, сборка ещё идёт" else "У вас последняя версия"
            } catch (e: Exception) {
                msg = "Ошибка: ${e.message}. Проверьте имя репозитория и интернет."
            }
        }
    }

    fun install(info: UpdateInfo) {
        val url = info.assetUrl ?: return
        scope.launch {
            try {
                msg = "Скачиваю… 0%"
                val f = withContext(Dispatchers.IO) { Updater.download(ctx, url, token.trim()) { msg = "Скачиваю… $it%" } }
                msg = if (Updater.install(ctx, f)) "" else "Разрешите установку из этого приложения и нажмите кнопку ещё раз"
            } catch (e: Exception) {
                msg = "Ошибка: ${e.message}"
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Text("←", fontSize = 24.sp, color = FG)
            }
            Text("Настройки", fontSize = 20.sp, color = FG, modifier = Modifier.padding(start = 8.dp))
        }

        Text("ИИ-агент", fontSize = 17.sp, color = FG)
        Text("Сам находит задание в тексте, проверяет сомнительные слова в интернете (gramota.ru) и выводит только ответ. Включается кнопкой «ИИ-агент» на главном экране.", fontSize = 13.sp, color = MUTED)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = apiKey, onValueChange = { apiKey = it; prefs.apiKey = it.trim() },
            label = { Text("Ключ Anthropic API (sk-ant-…)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = model, onValueChange = { model = it; prefs.model = it.trim() },
            label = { Text("Модель") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Text("Ключ хранится только на этом телефоне и отправляется только на api.anthropic.com.", fontSize = 12.sp, color = MUTED, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Автообновление", fontSize = 17.sp, color = FG)
                Text("Проверять новые коммиты при каждом входе", fontSize = 13.sp, color = MUTED)
            }
            Switch(checked = auto, onCheckedChange = { auto = it; prefs.auto = it })
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = repo, onValueChange = { repo = it; prefs.repo = it.trim() },
            label = { Text("Репозиторий (владелец/имя)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = token, onValueChange = { token = it; prefs.token = it.trim() },
            label = { Text("Токен GitHub (только для закрытого репозитория)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text("Установлена сборка: ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA.take(7)})", color = MUTED, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { check() }, enabled = repo.isNotBlank()) { Text("Проверить сейчас") }
            if (upd?.available == true) Button(onClick = { install(upd) }) { Text("Обновить") }
        }
        if (msg.isNotEmpty()) Text(msg, color = ACC, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))

        if (upd != null) {
            Spacer(Modifier.height(16.dp))
            Text("Коммиты", fontSize = 17.sp, color = FG)
            upd.commits.forEachIndexed { i, c ->
                val fresh = i < upd.newCount
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(c.msg, color = if (fresh) ACC else FG, fontSize = 15.sp)
                    Text("${c.sha.take(7)} · ${c.date}${if (fresh) " · новый" else if (c.sha == BuildConfig.GIT_SHA) " · у вас" else ""}", color = MUTED, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
