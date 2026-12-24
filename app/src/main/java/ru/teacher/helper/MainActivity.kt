package ru.teacher.helper

import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.PowerManager
import android.animation.ValueAnimator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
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
    var wallpaper: String
        get() = canonicalThemeKey(p.getString("wallpaper", "live:classic") ?: "live:classic")
        set(v) {
            val key=canonicalThemeKey(v)
            val custom=if(key.startsWith("live:"))customWallpaper else key
            p.edit().putString("wallpaper",key).putString("custom_wallpaper",custom).apply()
        }
    var customWallpaper: String
        get() = p.getString("custom_wallpaper", null) ?: wallpaper.takeUnless { it.startsWith("live:") } ?: "plain"
        set(v) { p.edit().putString("custom_wallpaper",v.takeUnless { it.startsWith("live:") } ?: "plain").apply() }
    var fontScale: Float
        get() = p.getFloat("font_scale", 1f).coerceIn(.85f, 1.3f)
        set(v) { p.edit().putFloat("font_scale", v.coerceIn(.85f, 1.3f)).apply() }
    var liveMotion: Boolean
        get() = p.getBoolean("live_motion", true)
        set(v) { p.edit().putBoolean("live_motion", v).apply() }
    var aiBackground: Boolean
        get() = p.getBoolean("ai_background", true)
        set(v) { p.edit().putBoolean("ai_background", v).apply() }
}

class MainActivity : ComponentActivity() {
    private var activeForMotion by mutableStateOf(false)
    private var systemAllowsMotion by mutableStateOf(true)
    private val powerWatcher=object:BroadcastReceiver(){
        override fun onReceive(context:Context,intent:Intent){refreshMotionPolicy()}
    }
    private fun refreshMotionPolicy(){
        systemAllowsMotion=!(getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode &&
            (android.os.Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
    }
    override fun onStart(){
        super.onStart()
        refreshMotionPolicy()
        androidx.core.content.ContextCompat.registerReceiver(this,powerWatcher,IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onResume(){
        super.onResume()
        refreshMotionPolicy()
        activeForMotion=true
    }
    override fun onPause(){
        activeForMotion=false
        super.onPause()
    }
    private var openUpdates by mutableIntStateOf(0)
    private var openAi by mutableIntStateOf(0)
    private var incomingAssignment by mutableStateOf<String?>(null)
    private fun handleIntent(intent: Intent) {
        if(intent.getBooleanExtra(UpdateDownloadService.OPEN_UPDATES,false)) {
            intent.removeExtra(UpdateDownloadService.OPEN_UPDATES)
            openUpdates++
        }
        if(intent.action == Intent.ACTION_VIEW) {
            val value = intent.dataString.orEmpty()
            if(AssignmentLink.looksLikeLink(value)) incomingAssignment = value
        }
        if(intent.getBooleanExtra("teacher_open_ai",false)) {
            intent.removeExtra("teacher_open_ai")
            intent.getStringExtra("teacher_ai_chat_id")?.let { AiChatController.openChatId(it) }
            intent.removeExtra("teacher_ai_chat_id")
            openAi++
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= 10) AiChatController.trim()
    }
    override fun onStop() {
        activeForMotion=false
        unregisterReceiver(powerWatcher)
        super.onStop()
        if (!isChangingConfigurations) AiChatController.cancelForegroundOnly()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TeacherAccount.initialize()
        AiChatController.initialize(this)
        handleIntent(intent)
        enableEdgeToEdge()
        setContent {
            val prefs = remember { Prefs(applicationContext) }
            var theme by rememberSaveable { mutableStateOf(prefs.theme) }
            var accent by rememberSaveable { mutableStateOf(prefs.accent) }
            var motion by rememberSaveable { mutableStateOf(prefs.motion) }
            var wallpaper by rememberSaveable { mutableStateOf(prefs.wallpaper) }
            var fontScale by rememberSaveable { mutableFloatStateOf(prefs.fontScale) }
            var aiBackground by rememberSaveable { mutableStateOf(prefs.aiBackground) }
            var liveMotion by rememberSaveable { mutableStateOf(prefs.liveMotion) }
            val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            TeacherTheme(dark, accent, wallpaper, fontScale, activeForMotion && systemAllowsMotion && motion && liveMotion) {
                App(prefs, theme, accent, motion,
                    { prefs.theme = it; theme = it },
                    { prefs.accent = it; accent = it },
                    { prefs.motion = it; motion = it }, openUpdates,
                    wallpaper, fontScale, aiBackground,
                    { prefs.wallpaper = it; wallpaper = it },
                    { prefs.fontScale = it; fontScale = prefs.fontScale },
                    { prefs.aiBackground = it; aiBackground = it },
                    openAi, incomingAssignment, { incomingAssignment=null;intent.data=null }, liveMotion, { prefs.liveMotion=it;liveMotion=it }, transitionsEnabled=activeForMotion && systemAllowsMotion && motion)
            }
        }
    }
}

private val tabs = listOf(0 to "Главная", 4 to "Фото", 16 to "Тесты", 17 to "Учитель", 18 to "ИИ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(prefs: Prefs, theme: String, accent: String, motion: Boolean,
        onTheme: (String) -> Unit, onAccent: (String) -> Unit, onMotion: (Boolean) -> Unit, openUpdates: Int = 0,
        wallpaper: String = "plain", fontScale: Float = 1f, aiBackground: Boolean = true,
        onWallpaper: (String)->Unit = {}, onFontScale: (Float)->Unit = {}, onAiBackground: (Boolean)->Unit = {},
        openAi: Int = 0, incomingAssignment: String? = null, onAssignmentConsumed: ()->Unit = {}, liveMotion:Boolean=true, onLiveMotion:(Boolean)->Unit={}, transitionsEnabled:Boolean=motion) {
    val ctx = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(if(openUpdates>0)1 else 0) }
    LaunchedEffect(openUpdates) { if(openUpdates>0) screen=1 }
    LaunchedEffect(openAi) { if(openAi>0) screen=18 }
    LaunchedEffect(incomingAssignment) { if(incomingAssignment!=null) screen=16 }
    var examActive by rememberSaveable { mutableStateOf(false) }
    var dictRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(screen) {
        if(screen == 4 || screen == 18 || screen == 2 || screen in 7..15) dictRequested = true
    }
    var ready by remember { mutableStateOf(Dict.ready) }
    var prog by remember { mutableStateOf(0) }
    var err by remember { mutableStateOf("") }
    var upd by remember { mutableStateOf<UpdateInfo?>(null) }
    var retryDict by remember { mutableStateOf(0) }
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(retryDict, dictRequested) {
        if(!dictRequested)return@LaunchedEffect
        err = ""
        if (!Dict.ready) {
            val r = withContext(Dispatchers.IO) { runCatching { Dict.init(ctx.applicationContext) { prog = it } } }
            r.exceptionOrNull()?.let { err = "${it.javaClass.simpleName}: ${it.message}" }
        }
        ready = Dict.ready
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { UpdateDownloads.pruneInstalled(ctx.applicationContext) }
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
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        bottomBar = {
            // Avoid hiding the active editor behind the keyboard. Every detail page has Back.
            if (screen in tabs.map { it.first } && !(screen==16 && examActive) && WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) == 0) {
                NavigationBar(tonalElevation = 0.dp, containerColor = MaterialTheme.colorScheme.surface,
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
                        alwaysShowLabel = true,
                        colors=NavigationBarItemDefaults.colors(
                            selectedIconColor=MaterialTheme.colorScheme.primary,
                            selectedTextColor=MaterialTheme.colorScheme.primary,
                            indicatorColor=MaterialTheme.colorScheme.primaryContainer
                        )
                    ) }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            // Animate the incoming section without composing two heavy pages together.
            val alpha=remember { Animatable(1f) }
            LaunchedEffect(screen,transitionsEnabled) {
                if(transitionsEnabled) { alpha.snapTo(.88f);alpha.animateTo(1f,tween(220)) }
                else alpha.snapTo(1f)
            }
            Box(Modifier.fillMaxSize().graphicsLayer {
                val value=alpha.value
                this.alpha=value
                translationY=(1f-value)*36.dp.toPx()
            }) {
                val route=screen
                holder.SaveableStateProvider(route) {
                    when (route) {
                        0 -> Dashboard(ready, prog, err, upd?.available == true, { screen = it }, { retryDict++ })
                        1 -> NewSettingsScreen(prefs, upd, { upd = it }, theme, accent, motion, onTheme, onAccent, onMotion, goHome, wallpaper, fontScale, onWallpaper, onFontScale, aiBackground, onAiBackground, liveMotion, onLiveMotion)
                        4 -> MultitoolScreen(ready, prog, err, goHome)
                        16 -> ExamPracticeScreen(goHome, goDrills, incomingAssignment, onAssignmentConsumed, { examActive=it }, { screen=18 })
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
