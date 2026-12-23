package ru.teacher.helper

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    var theme: String
        get() = p.getString("theme", "system") ?: "system"
        set(v) { p.edit().putString("theme", v).apply() }
    var accent: String
        get() = p.getString("accent", "indigo") ?: "indigo"
        set(v) { p.edit().putString("accent", v).apply() }
    var motion: Boolean
        get() = p.getBoolean("motion", true)
        set(v) { p.edit().putBoolean("motion", v).apply() }
}

class MainActivity : ComponentActivity() {
    private var openUpdates by mutableIntStateOf(0)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if(intent.getBooleanExtra(UpdateDownloadService.OPEN_UPDATES,false)) {
            intent.removeExtra(UpdateDownloadService.OPEN_UPDATES)
            openUpdates++
        }
    }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= 10) LocalAi.trim()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(intent.getBooleanExtra(UpdateDownloadService.OPEN_UPDATES,false)) {
            intent.removeExtra(UpdateDownloadService.OPEN_UPDATES)
            openUpdates++
        }
        enableEdgeToEdge()
        setContent {
            val prefs = remember { Prefs(applicationContext) }
            var theme by rememberSaveable { mutableStateOf(prefs.theme) }
            var accent by rememberSaveable { mutableStateOf(prefs.accent) }
            var motion by rememberSaveable { mutableStateOf(prefs.motion) }
            val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            TeacherTheme(dark, accent) {
                App(prefs, theme, accent, motion,
                    { prefs.theme = it; theme = it },
                    { prefs.accent = it; accent = it },
                    { prefs.motion = it; motion = it }, openUpdates)
            }
        }
    }
}

private val tabs = listOf(0 to "Главная", 4 to "Фото", 16 to "Тесты", 17 to "Учитель", 18 to "ИИ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(prefs: Prefs, theme: String, accent: String, motion: Boolean,
        onTheme: (String) -> Unit, onAccent: (String) -> Unit, onMotion: (Boolean) -> Unit, openUpdates: Int = 0) {
    val ctx = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(if(openUpdates>0)1 else 0) }
    LaunchedEffect(openUpdates) { if(openUpdates>0) screen=1 }
    var ready by remember { mutableStateOf(Dict.ready) }
    var prog by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf("") }
    var upd by remember { mutableStateOf<UpdateInfo?>(null) }
    var retryDict by remember { mutableStateOf(0) }
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(retryDict) {
        err = ""
        if (!Dict.ready) {
            val r = withContext(Dispatchers.IO) { runCatching { Dict.init(ctx.applicationContext) { prog = it } } }
            r.exceptionOrNull()?.let { err = "${it.javaClass.simpleName}: ${it.message}" }
        }
        ready = Dict.ready
    }
    LaunchedEffect(Unit) {
        if (prefs.auto && prefs.repo.isNotBlank()) {
            upd = withContext(Dispatchers.IO) {
                runCatching { Updater.check(prefs.repo, prefs.token, BuildConfig.GIT_SHA) }.getOrNull()
            }
        }
    }
    val goHome = { screen = 0 }
    val goPractice = { screen = 16 }
    val goDrills = { screen = 6 }
    BackHandler(enabled = screen != 0) {
        screen = when (screen) {
            2, in 7..11, 12, 13, 15 -> 6
            14 -> 13
            6 -> 16
            else -> 0
        }
    }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            // Avoid hiding the active editor behind the keyboard. Every detail page has Back.
            if (screen in tabs.map { it.first } && WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) == 0) {
                NavigationBar(tonalElevation = 3.dp, containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.pointerInput(screen) {
                        var dx = 0f
                        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                            val index = tabs.indexOfFirst { it.first == screen }
                            if (kotlin.math.abs(dx) >= 48.dp.toPx() && index >= 0) {
                                screen = tabs[(index + if(dx < 0) 1 else -1).coerceIn(0, tabs.lastIndex)].first
                            }
                        }) { change, amount -> change.consume(); dx += amount }
                    }) {
                    tabs.forEach { (id, label) -> NavigationBarItem(
                        selected = screen == id, onClick = { screen = id },
                        icon = { TeacherIcon(id, selected = screen == id) }, label = { Text(label, maxLines = 1) },
                        alwaysShowLabel = true
                    ) }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            Crossfade(targetState = screen, animationSpec = tween(if (motion) 220 else 0), label="section") { route ->
                holder.SaveableStateProvider(route) {
                    when (route) {
                        0 -> Dashboard(ready, prog, err, upd?.available == true, { screen = it }, { retryDict++ })
                        1 -> NewSettingsScreen(prefs, upd, { upd = it }, theme, accent, motion, onTheme, onAccent, onMotion, goHome)
                        4 -> MultitoolScreen(ready, prog, err, goHome)
                        16 -> ExamPracticeScreen(goHome, goDrills)
                        17 -> ExamBuilderScreen(goHome)
                        18 -> AiChatScreen(goHome)
                        2 -> GameScreen(goDrills)
                        6 -> GamesScreen(goPractice) { screen = it }
                        12 -> DuelScreen(goDrills)
                        13 -> MistakesScreen(goDrills) { screen = 14 }
                        14 -> GameScreen({ screen = 13 }, Mistakes.all(ctx))
                        in 7..11, 15 -> LetterGame(mapOf(7 to "пре/при", 8 to "з/с", 9 to "ы/и", 10 to "ъ/ь", 11 to "н/нн", 15 to "словарные").getValue(route), goDrills)
                        else -> Dashboard(ready, prog, err, upd?.available == true, { screen = it }, { retryDict++ })
                    }
                }
            }
        }
    }
}
