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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.AnnotatedString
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

private val BG = Color(0xFFF7F9FC)
private val SURF = Color(0xFFE6ECF6)
private val SURF2 = Color(0xFFD5DEEF)
private val FG = Color(0xFF1B2440)
private val MUTED = Color(0xFF5A6480)
private val ACC = Color(0xFF1F4FBF)
private val SEND = Color(0xFFC9D6F5)
private val RED_C = Color(0xFFC0392B)
private val GREEN_C = Color(0xFF1E7D45)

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
}

class MainActivity : ComponentActivity() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= 10) LocalAi.trim()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = androidx.compose.material3.lightColorScheme(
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
    var screen by remember { mutableStateOf(0) }
    var start by remember { mutableStateOf<String?>(null) } // 0 — чат, 1 — настройки; список чатов — боковая панель
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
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

    BackHandler(enabled = drawerState.isOpen) { drawerScope.launch { drawerState.close() } }

    Box(Modifier.fillMaxSize().background(BG)) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = screen == 5,
            drawerContent = {
                ChatsDrawer(
                    cs,
                    onNew = { cs.newChat(); drawerScope.launch { drawerState.close() } },
                    onOpen = { id -> cs.open(id); drawerScope.launch { drawerState.close() } },
                )
            },
        ) {
            Box(Modifier.fillMaxSize().background(BG).systemBarsPadding().imePadding()) {
                val home = { screen = 0 }
                if (screen != 0 && !drawerState.isOpen) BackHandler { screen = if (screen in 7..11 || screen == 15) 6 else 0 }
                when (screen) {
                    0 -> HomeScreen { screen = it }
                    1 -> SettingsScreen(prefs, upd, { upd = it }) { screen = 0 }
                    2 -> GameScreen(home)
                    3 -> TeacherScreen(home)
                    4 -> InputScreen(home) { start = it; screen = 5 }
                    5 -> MainScreen(prefs, cs, ready, prog, err, upd, { screen = 1 }, { drawerScope.launch { drawerState.open() } }, start) { start = null }
                    6 -> GamesScreen(home) { screen = it }
                    12 -> DuelScreen(home)
                    13 -> MistakesScreen(home) { screen = 14 }
                    14 -> GameScreen(home, Mistakes.all(LocalContext.current))
                    else -> LetterGame(mapOf(7 to "пре/при", 8 to "з/с", 9 to "ы/и", 10 to "ъ/ь", 11 to "н/нн", 15 to "словарные").getValue(screen)) { screen = 6 }
                }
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

/** Пузырь пользователя: длинный (распознанный) текст сворачивается, кнопка плавно раскрывает его целиком. */
@Composable
fun UserBubble(id: String, text: String) {
    var expanded by remember(id) { mutableStateOf(false) }
    var overflow by remember(id, text) { mutableStateOf(false) }
    Box(
        Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(20.dp)).background(SEND)
            .animateContentSize(animationSpec = tween(320, easing = FastOutSlowInEasing))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column {
            SelectionContainer {
                Text(
                    text, color = FG, fontSize = 16.sp, lineHeight = 22.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 8, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow },
                )
            }
            if (overflow || expanded) {
                Text(
                    if (expanded) "Скрыть" else "Показать весь", color = ACC, fontSize = 14.sp,
                    modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { expanded = !expanded }.padding(vertical = 4.dp),
                )
            }
        }
    }
}

/** Сообщение пользователя справа и ответ слева — как в обычном чате. live != null — ответ ещё решается, показываем то, что уже готово. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TurnView(t: Turn, an: Analysis?, live: String?, onReplace: (String, String) -> Unit) {
    var details by remember(t.id) { mutableStateOf(false) }
    var showBrief by remember(t.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { UserBubble(t.id, t.input) }
        Spacer(Modifier.height(10.dp))
        if (live != null) {
            Text(if (live.isBlank() || Study.learn) "Решаю…" else "$live ▌", fontSize = 24.sp, lineHeight = 34.sp, color = if (live.isBlank()) MUTED else FG)
        } else if (t.answer != null) {
            AnswerCard(t.input, t.answer) {
            // только готовый ответ; разбор — по нажатию
            SelectionContainer { Text(t.answer, fontSize = 24.sp, lineHeight = 34.sp, color = FG) }
            if (!t.details.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (details) "Скрыть разбор" else "Показать разбор", color = ACC, fontSize = 15.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { details = !details }.padding(vertical = 6.dp, horizontal = 4.dp),
                    )
                    if (!t.brief.isNullOrBlank()) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Ответ", color = FG, fontSize = 15.sp,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(SURF2).clickable { showBrief = true }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                }
                if (showBrief && !t.brief.isNullOrBlank()) {
                    ModalBottomSheet(onDismissRequest = { showBrief = false }, containerColor = SURF, contentColor = FG) {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).padding(bottom = 36.dp)) {
                            Text("Ответ", fontSize = 20.sp, color = ACC)
                            Spacer(Modifier.height(12.dp))
                            SelectionContainer {
                                Column {
                                    t.brief.lines().forEach { line ->
                                        Text(
                                            line, fontSize = 22.sp, lineHeight = 32.sp,
                                            color = if (line.contains("не распознано")) RED_C else if (line.startsWith("?")) MUTED else FG,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = details,
                    enter = expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(320)),
                    exit = shrinkVertically(tween(260, easing = FastOutSlowInEasing)) + fadeOut(tween(200)),
                ) {
                    SelectionContainer { Text(t.details.orEmpty(), fontSize = 15.sp, lineHeight = 22.sp, color = MUTED) }
                }
            }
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
    onSettings: () -> Unit, onHistory: () -> Unit, start: String?, onStarted: () -> Unit,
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
    var task by remember { mutableStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // разборы текстов (id хода → (текст, разбор)); считаются по мере показа и при смене слова
    val analyses = remember { mutableStateMapOf<String, Pair<String, Analysis>>() }
    // ходы, ответ на которые ещё решается: id → то, что уже готово (показывается сразу, не дожидаясь конца)
    val pending = remember { mutableStateMapOf<String, String>() }
    // текст, который уже распознан (PDF постранично), пока идёт распознавание остального
    var ocrLive by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val chat = cs.current
    val turns = chat?.turns ?: emptyList()

    // отправка сообщения: оно появляется в чате сразу, ответ дописывается по мере решения
    fun send(raw: String) {
        val t = raw.trim()
        if (t.isEmpty() || working) return
        scope.launch {
            working = true
            val id = UUID.randomUUID().toString()
            val ts = System.currentTimeMillis()
            val useAgent = agent
            val useSolve = solve
            val useStress = stress
            val useSpell = spell
            ocrLive = ""
            text = ""
            pending[id] = ""
            cs.add(Turn(id, t, null, null, useStress, useSpell, ts))
            // «Ответ» — офлайн-решатель; «ИИ-агент» — словари плюс локальная нейросеть.
            busy = if (useAgent) "Агент ищет задание и решает…" else if (useSolve) "Решаю…" else "Проверяю…"
            val progress: (Int, Int) -> Unit = { d, n -> busy = (if (useAgent) "Агент решает… " else "Решаю… ") + "$d из $n" }
            val part: (String) -> Unit = { pending[id] = it }
            val r = withContext(Dispatchers.Default) {
                val ege = if (!useAgent && (useSolve || task > 0)) Tasks.handle(t, task) else null
                if (useAgent) {
                    val sol = Agent.solve(ctx.applicationContext, t, task, progress, part) { busy = it }
                    if (sol != null) Analysis(AnnotatedString(t), emptyList(), emptyList(), emptyList(), sol.answer, sol.details, sol.brief)
                    else Analyzer.run(t, useStress, useSpell, false)
                } else if (ege != null) {
                    Analysis(AnnotatedString(t), emptyList(), emptyList(), emptyList(), ege.answer, ege.details, ege.brief)
                } else if (useSolve) {
                    // шум распознавания (ссылки, колонтитулы, «и.. гонять») убираем и без агента
                    val sol = Solver.run(Agent.clean(t), online = false, progress = progress, part = part)
                    if (sol != null) Analysis(AnnotatedString(t), emptyList(), emptyList(), emptyList(), sol.answer, sol.details, sol.brief)
                    else Analyzer.run(t, useStress, useSpell, false)
                } else {
                    Analyzer.run(t, useStress, useSpell, false)
                }
            }
            if (r.answer != null) cs.updateTurn(id, r.answer, r.details, r.brief) else analyses[id] = t to r
            pending.remove(id)
            busy = ""
            working = false
        }
    }

    // задание с экрана ввода решаем, когда открыты словари
    LaunchedEffect(start, ready) {
        if (ready && start != null) { send(start); onStarted() }
    }

    fun ocr(uri: Uri, pdf: Boolean = false) {
        scope.launch {
            busy = if (pdf) "Распознаю PDF (до 5 страниц)…" else "Распознаю текст…"
            ocrLive = ""
            val t = withContext(Dispatchers.Default) {
                runCatching {
                    if (pdf) Ocr.runPdf(ctx, uri, { busy = it }, { ocrLive = it }) else Ocr.run(ctx, uri) { busy = it }
                }.getOrDefault("")
            }
            if (t.isBlank()) {
                ocrLive = ""
                busy = "Текст на фото не найден. Попробуйте снять ровнее и при хорошем свете."
            } else {
                // распознанный текст сразу появляется в чате, решение идёт следом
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
    LaunchedEffect(turns.size, busy, ocrLive.isNotEmpty()) {
        val n = turns.size + (if (ocrLive.isNotEmpty()) 1 else 0) + (if (busy.isNotEmpty()) 1 else 0)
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
                Modifier.size(48.dp).clip(CircleShape).clickable { cs.newChat(); text = ""; busy = ""; ocrLive = "" },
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
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            androidx.compose.material3.Button(modifier = Modifier.fillMaxWidth().height(56.dp), onClick = {
                                photoFile.delete(); photoFile.createNewFile()
                                shot.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", photoFile))
                            }) { Text("📷 Сфотографировать задание", fontSize = 17.sp) }
                            androidx.compose.material3.OutlinedButton(modifier = Modifier.fillMaxWidth().height(56.dp), onClick = { clipboard.getText()?.text?.let { send(it) } }) { Text("Вставить скопированный текст", fontSize = 17.sp) }
                        }
                    }
                }
            }
            items(turns, key = { it.id }) { t ->
                if (t.answer == null && t.id !in pending) {
                    // разбор не хранится в чате: считаем по тексту (после перезапуска и после замены слова)
                    LaunchedEffect(t.id, t.input, t.stress, t.spell) {
                        val cur = analyses[t.id]
                        if (cur == null || cur.first != t.input) {
                            analyses[t.id] = t.input to withContext(Dispatchers.Default) { Analyzer.run(t.input, t.stress, t.spell, false) }
                        }
                    }
                }
                TurnView(t, analyses[t.id]?.second, pending[t.id]) { from, to -> cs.replaceInput(t.id, from, to) }
            }
            if (ocrLive.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) { UserBubble("ocr-live", ocrLive) }
                }
            }
            if (busy.isNotEmpty()) {
                item { Text(busy, color = MUTED, fontSize = 15.sp, modifier = Modifier.padding(vertical = 8.dp)) }
            }
        }

        Column(
            Modifier.padding(10.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(SURF).padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = Study.learn, onClick = { Study.learn = !Study.learn }, label = { Text("Помоги решить") })
                FilterChip(selected = more, onClick = { more = !more }, label = { Text("Ещё") })
                Box {
                    FilterChip(selected = task > 0, onClick = { menu = true }, label = { Text(if (task == 0) "Задание: авто" else Tasks.names[task]) })
                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        Tasks.names.forEachIndexed { i, name ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text(name) }, onClick = { task = i; menu = false })
                        }
                    }
                }
                if (more) {
                FilterChip(selected = stress, onClick = { stress = !stress; prefs.stress = stress }, label = { Text("Ударения") })
                FilterChip(selected = spell, onClick = { spell = !spell; prefs.spell = spell }, label = { Text("Орфография") })
                FilterChip(selected = solve, onClick = { solve = !solve; prefs.solve = solve }, label = { Text("Ответ") })
                FilterChip(selected = agent, onClick = { agent = !agent; prefs.agent = agent }, label = { Text("ИИ-агент") })
                }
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

/** Боковая панель с чатами: выезжает слева не на весь экран, закрывается свайпом, нажатием на затемнение или «назад». */
@Composable
fun ChatsDrawer(cs: ChatsState, onNew: () -> Unit, onOpen: (String) -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale("ru")) }
    ModalDrawerSheet(
        modifier = Modifier.width(300.dp),
        drawerContainerColor = SURF,
        drawerContentColor = FG,
        drawerTonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            Text("Чаты", fontSize = 20.sp, color = FG, modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SURF2).clickable(onClick = onNew)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("+", fontSize = 22.sp, color = ACC)
                Text("Новый чат", fontSize = 16.sp, color = FG, modifier = Modifier.padding(start = 12.dp))
            }
            Spacer(Modifier.height(8.dp))
            if (cs.chats.isEmpty()) {
                Text("Пока нет сохранённых чатов", color = MUTED, fontSize = 15.sp, modifier = Modifier.padding(start = 8.dp, top = 16.dp))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(cs.chats.sortedByDescending { it.updated }, key = { it.id }) { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(if (c.id == cs.currentId) SURF2 else Color.Transparent)
                                .clickable { confirm = null; onOpen(c.id) }.padding(12.dp),
                        ) {
                            Text(c.title, color = FG, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${fmt.format(Date(c.updated))} · ${c.turns.size}", color = MUTED, fontSize = 12.sp)
                        }
                        Box(
                            Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                                if (confirm == c.id) { cs.delete(c.id); confirm = null } else confirm = c.id
                            }.padding(horizontal = 10.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (confirm == c.id) "Удалить?" else "🗑", color = if (confirm == c.id) RED_C else MUTED, fontSize = if (confirm == c.id) 14.sp else 18.sp)
                        }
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
