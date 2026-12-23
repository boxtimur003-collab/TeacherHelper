package ru.teacher.helper

import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewSettingsScreen(prefs: Prefs, update: UpdateInfo?, onUpdate: (UpdateInfo?)->Unit,
                      theme: String, accent: String, motion: Boolean,
                      onTheme: (String)->Unit, onAccent: (String)->Unit, onMotion: (Boolean)->Unit, onBack: ()->Unit) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var repo by remember { mutableStateOf(prefs.repo) }
    var token by remember { mutableStateOf(prefs.token) }
    var auto by remember { mutableStateOf(prefs.auto) }
    var advanced by remember { mutableStateOf(false) }
    var showToken by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    val transfer by remember(ctx) { UpdateDownloads.observe(ctx.applicationContext) }.collectAsState()
    val downloading = transfer.phase == DownloadPhase.DOWNLOADING
    val ready = transfer.phase == DownloadPhase.READY
    val busy = checking || cleaning || downloading
    val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(!granted) status="Скачивание продолжится, но уведомление отключено. Следите за прогрессом здесь."
    }
    var failure by remember { mutableStateOf(false) }
    val colors=MaterialTheme.colorScheme
    val validRepo = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(repo.trim())
    fun check() {
        if (busy || !validRepo) return
        scope.launch {
            checking=true; status="Проверяем обновления…"; failure=false
            try {
                val r=withContext(Dispatchers.IO){ Updater.check(repo.trim(),token.trim(),BuildConfig.GIT_SHA) }
                onUpdate(r)
                status=when {r.available -> "Доступна новая версия";r.building -> "Новая сборка ещё готовится";else -> "Установлена последняя версия"}
            } catch (e: CancellationException) {throw e}
            catch (e: Exception) {failure=true;status="Не удалось проверить: ${e.message.orEmpty().take(200)}"}
            finally {checking=false}
        }
    }
    fun downloadOrInstall() {
        if (busy) return
        if (ready) {
            val apk=UpdateDownloads.readyFile(ctx) ?: return
            try {
                status=if(Updater.install(ctx,apk)) "Открылось окно установки Android" else "Разрешите установку из этого приложения и нажмите «Установить» снова."
                failure=false
            } catch(e:Exception){failure=true;status="Не удалось открыть установку: ${e.message.orEmpty().take(180)}"}
            return
        }
        val info=update ?: return
        if(UpdateDownloads.begin(ctx.applicationContext,info,repo.trim())) {
            failure=false;status=""
            if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(ctx,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    fun cleanup() {
        if(busy) return
        scope.launch {
            cleaning=true;failure=false
            try {
                val freed=withContext(Dispatchers.IO){UpdateDownloads.cleanup(ctx.applicationContext)}
                status=if(freed>0) "Освобождено ${android.text.format.Formatter.formatFileSize(ctx,freed)}" else "Лишних установочных файлов нет"
            } catch(e:Exception){failure=true;status="Ошибка очистки: ${e.message.orEmpty().take(180)}"}
            finally {cleaning=false}
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        SectionHeader("Настройки","Управляйте приложением",onBack)
        Text("Внешний вид",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=colors.surface)) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Тема",fontWeight=FontWeight.SemiBold)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    listOf("system" to "Системная","light" to "Светлая","dark" to "Тёмная").forEach {(value,name)->
                        FilterChip(selected=theme==value,onClick={onTheme(value)},label={Text(name)})
                    }
                }
                HorizontalDivider(color=colors.outlineVariant)
                Text("Акцент",fontWeight=FontWeight.SemiBold)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    accents.forEach{(key,color)-> FilterChip(selected=accent==key,onClick={onAccent(key)},leadingIcon={Box(Modifier.size(16.dp).clip(CircleShape).background(color))},label={Text(when(key){"teal"->"Мята";"berry"->"Ягодный";else->"Индиго"})}) }
                }
                HorizontalDivider(color=colors.outlineVariant)
                SettingSwitch("Плавные переходы","Отключите для более быстрого переключения",motion,onMotion)
            }
        }
        Text("Обновления",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=colors.surface)){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){Text("Версия ${BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold);Text("Сборка ${BuildConfig.GIT_SHA.take(7)}",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)}
                    AssistChip(onClick={if(!busy)check()},enabled=!busy&&validRepo,label={Text(if(update?.available==true)"Обновление"else "Проверить")})
                }
                SettingSwitch("Автоматическая проверка","При запуске приложения",auto){auto=it;prefs.auto=it}
                Text("Если доступно частичное обновление, загружаются только изменённые части APK. Android проверит подпись перед установкой.",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                    if(update?.available==true || ready || downloading) Button(onClick=::downloadOrInstall,enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp)){
                        Text(if(ready) "Установить" else if(downloading) "Скачивание" else "Обновить")
                    }
                    OutlinedButton(onClick=::cleanup,enabled=!busy,modifier=Modifier.weight(1f).heightIn(min=48.dp)) {Text("Удалить лишнее")}
                }
                if(checking || cleaning) LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
                if(downloading) {
                    LinearProgressIndicator(progress={transfer.progress/100f},modifier=Modifier.fillMaxWidth())
                    Text("Загружено ${transfer.progress}% · скачивание продолжится в фоне",style=MaterialTheme.typography.bodySmall)
                }
                if(transfer.message.isNotBlank()) Text(transfer.message,color=if(transfer.phase==DownloadPhase.FAILED)colors.error else colors.primary,style=MaterialTheme.typography.bodyMedium)
                Text("Очистка удаляет старый APK и неполные загрузки. Готовое обновление, чаты, словари и действующая ИИ-модель остаются.",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                if(status.isNotBlank()) Text(status,color=if(failure)colors.error else colors.primary,style=MaterialTheme.typography.bodyMedium)
                TextButton(onClick={advanced=!advanced}){Text(if(advanced)"Скрыть дополнительные параметры" else "Дополнительные параметры")}
                if(advanced){
                    OutlinedTextField(repo,{repo=it;prefs.repo=it.trim();onUpdate(null)},enabled=!downloading,label={Text("GitHub: владелец/репозиторий")},singleLine=true,isError=!validRepo,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(token,{token=it;prefs.token=it.trim();onUpdate(null)},enabled=!downloading,label={Text("Токен (для закрытого репозитория)")},singleLine=true,visualTransformation=if(showToken)VisualTransformation.None else PasswordVisualTransformation(),trailingIcon={TextButton(onClick={showToken=!showToken}){Text(if(showToken)"Скрыть" else "Показать")}},modifier=Modifier.fillMaxWidth())
                    Text("Токен для публичного TeacherHelper не нужен.",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                    update?.commits?.take(10)?.forEach{c->Column(Modifier.padding(vertical=4.dp)){Text(c.msg,style=MaterialTheme.typography.bodyMedium);Text("${c.sha.take(7)} · ${c.date}",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)}}
                }
            }
        }
        Text("Конфиденциальность",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=colors.surface)){
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("Работа на устройстве",fontWeight=FontWeight.SemiBold)
                Text("Фото, словарная проверка и локальный ИИ обрабатываются на телефоне. Интернет нужен для обновлений. Если используется системный голосовой ввод, условия обработки зависят от установленного распознавателя.",style=MaterialTheme.typography.bodyMedium,color=colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SettingSwitch(title:String,subtitle:String,checked:Boolean,set:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Column(Modifier.weight(1f)){Text(title,fontWeight=FontWeight.Medium);Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        Switch(checked=checked,onCheckedChange=set)
    }
}
