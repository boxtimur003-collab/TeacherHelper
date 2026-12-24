package ru.teacher.helper

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

internal enum class DownloadPhase { IDLE, DOWNLOADING, READY, FAILED, CLEANING }
internal data class DownloadSnapshot(
    val phase: DownloadPhase = DownloadPhase.IDLE,
    val progress: Int = 0,
    val target: String = "",
    val message: String = "",
)

/** A process-wide state independent of Compose, plus durable metadata for a ready APK. */
internal object UpdateDownloads {
    private val flow = MutableStateFlow(DownloadSnapshot())
    private var initialized = false
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("update_download", Context.MODE_PRIVATE)
    private fun file(ctx: Context) = File(ctx.cacheDir,"update.apk")
    private fun validTarget(value: String) = value.matches(Regex("[0-9a-f]{40}")) && value != BuildConfig.GIT_SHA
    private fun restore(ctx: Context) {
        if (initialized) return
        initialized = true
        val p = prefs(ctx)
        val target = p.getString("ready_target", "").orEmpty()
        val apk = file(ctx)
        if (validTarget(target) && apk.isFile && apk.length() == p.getLong("ready_size", -1L) && apk.length() > 0) {
            flow.value = DownloadSnapshot(DownloadPhase.READY, 100, target, "Обновление скачано. Можно установить.")
        } else {
            p.edit().remove("ready_target").remove("ready_size").apply()
            if (p.getBoolean("was_downloading", false)) {
                flow.value = DownloadSnapshot(DownloadPhase.FAILED, message="Предыдущее скачивание прервалось. Нажмите «Обновить», чтобы повторить.")
            }
        }
        p.edit().remove("was_downloading").apply()
    }
    @Synchronized fun observe(ctx: Context): StateFlow<DownloadSnapshot> { restore(ctx.applicationContext); return flow }
    @Synchronized fun begin(ctx: Context, info: UpdateInfo, repo: String): Boolean {
        restore(ctx)
        val target = info.releaseSha ?: return false
        if (!info.available || !validTarget(target) || !repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) return false
        if (flow.value.phase in listOf(DownloadPhase.DOWNLOADING, DownloadPhase.CLEANING)) return false
        if (flow.value.phase == DownloadPhase.READY && flow.value.target == target && readyFile(ctx) != null) return false
        // A visible user gesture starts the foreground service. No Activity/coroutine owns the transfer.
        try {
            downloading(ctx,target)
            ContextCompat.startForegroundService(ctx,Intent(ctx,UpdateDownloadService::class.java)
                .putExtra("repo", repo).putExtra("target", target))
            return true
        } catch (_: Exception) {
            failed(ctx,"Не удалось начать фоновое скачивание. Откройте настройки и попробуйте снова.")
            return false
        }
    }
    @Synchronized fun downloading(ctx: Context,target: String) {
        restore(ctx)
        prefs(ctx).edit().remove("ready_target").remove("ready_size").putBoolean("was_downloading",true).apply()
        flow.value = DownloadSnapshot(DownloadPhase.DOWNLOADING,0,target,"Загрузка обновления в фоне")
    }
    @Synchronized fun progress(target: String,percent: Int) {
        if (flow.value.phase == DownloadPhase.DOWNLOADING && flow.value.target == target) {
            flow.value=flow.value.copy(progress=percent.coerceIn(0,100))
        }
    }
    @Synchronized fun ready(ctx: Context,target: String,apk: File) {
        prefs(ctx).edit().putString("ready_target",target).putLong("ready_size",apk.length()).remove("was_downloading").commit()
        flow.value=DownloadSnapshot(DownloadPhase.READY,100,target,"Обновление скачано. Можно установить.")
    }
    @Synchronized fun failed(ctx: Context,message: String) {
        prefs(ctx).edit().remove("was_downloading").remove("ready_target").remove("ready_size").apply()
        flow.value=DownloadSnapshot(DownloadPhase.FAILED,message=message)
    }
    @Synchronized fun readyFile(ctx: Context): File? {
        restore(ctx)
        val apk=file(ctx)
        if (flow.value.phase != DownloadPhase.READY) return null
        if (validTarget(flow.value.target) && apk.isFile && apk.length() > 0 && apk.length()==prefs(ctx).getLong("ready_size",-1L)) return apk
        failed(ctx,"Файл обновления больше недоступен. Скачайте его снова.")
        return null
    }
    /** Remove only a cached installer proven byte-identical to the installed APK.
     * Call on IO. On interrupted downloads or a different staged update, retain the file. */
    @Synchronized fun pruneInstalled(ctx: Context): Long {
        restore(ctx)
        if(flow.value.phase in listOf(DownloadPhase.DOWNLOADING,DownloadPhase.CLEANING,DownloadPhase.READY))return 0
        val cached=file(ctx);val installed=File(ctx.applicationInfo.sourceDir)
        if(!cached.isFile || !installed.isFile || cached.length()!=installed.length() ||
            java.nio.file.Files.isSymbolicLink(cached.toPath())) return 0
        fun digest(f:File):ByteArray {
            val sha=java.security.MessageDigest.getInstance("SHA-256")
            f.inputStream().buffered().use { input ->
                val buffer=ByteArray(128*1024)
                while(true){val n=input.read(buffer);if(n<0)break;if(n>0)sha.update(buffer,0,n)}
            }
            return sha.digest()
        }
        val identical=runCatching{java.security.MessageDigest.isEqual(digest(cached),digest(installed))}.getOrDefault(false)
        val len=cached.length()
        return if(identical && cached.delete())len else 0
    }

    /** Only known disposable artifacts. Preserve a READY APK, active model, chats, dictionaries and other app files. */
    @Synchronized fun cleanup(ctx: Context): Long {
        restore(ctx)
        if (flow.value.phase in listOf(DownloadPhase.DOWNLOADING,DownloadPhase.CLEANING)) return 0
        val keep = readyFile(ctx) != null
        return UpdateFileCleanup.removeObsolete(ctx.cacheDir,ctx.filesDir,keep)
    }
}

/** The service keeps HTTP and delta reconstruction running when the Activity rotates, closes or backgrounds. */
internal class UpdateDownloadService : Service() {
    companion object {
        const val OPEN_UPDATES = "teacher_open_updates"
        private const val PROGRESS_CHANNEL = "teacher_update_progress"
        private const val READY_CHANNEL = "teacher_update_ready"
        private const val PROGRESS_ID = 8701
        private const val READY_ID = 8702
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var job: Job?=null
    private val notifications get()=getSystemService(NotificationManager::class.java)
    override fun onBind(intent: Intent?): IBinder?=null
    private fun channels(){
        notifications.createNotificationChannel(NotificationChannel(PROGRESS_CHANNEL,"Скачивание обновлений",NotificationManager.IMPORTANCE_LOW))
        notifications.createNotificationChannel(NotificationChannel(READY_CHANNEL,"Готовые обновления",NotificationManager.IMPORTANCE_DEFAULT))
    }
    private fun openSettings(): PendingIntent=PendingIntent.getActivity(this,8702,
        Intent(this,MainActivity::class.java).putExtra(OPEN_UPDATES,true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun downloading(p:Int): Notification=NotificationCompat.Builder(this,PROGRESS_CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("TeacherHelper: скачивание")
        .setContentText(if(p>=100)"Проверяем файл…" else "Загружено $p% · работает в фоне")
        .setProgress(100,p.coerceIn(0,100),false).setOnlyAlertOnce(true).setOngoing(true)
        .setContentIntent(openSettings()).build()
    private fun completed(message:String,success:Boolean){
        // On Android 13+ the user can decline notification permission. The ready state is still shown in Settings.
        if (!notifications.areNotificationsEnabled()) return
        runCatching { notifications.notify(READY_ID,NotificationCompat.Builder(this,READY_CHANNEL)
            .setSmallIcon(if(success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if(success)"Обновление TeacherHelper скачано" else "Загрузка обновления прервана")
            .setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message)).setAutoCancel(true)
            .setContentIntent(openSettings()).addAction(0,if(success)"Установить" else "Открыть",openSettings()).build()) }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if(job?.isActive==true) return START_REDELIVER_INTENT
        val repo=intent?.getStringExtra("repo").orEmpty()
        val target=intent?.getStringExtra("target").orEmpty()
        if (!repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) || !target.matches(Regex("[0-9a-f]{40}")) || target==BuildConfig.GIT_SHA) {
            stopSelf(startId); return START_NOT_STICKY
        }
        channels()
        ServiceCompat.startForeground(this,PROGRESS_ID,downloading(0),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        notifications.cancel(READY_ID)
        UpdateDownloads.downloading(applicationContext,target)
        val token=Prefs(applicationContext).token
        job=scope.launch {
            try {
                val fresh=Updater.check(repo,token,BuildConfig.GIT_SHA)
                val url=fresh.assetUrl
                require(fresh.available && fresh.releaseSha==target && url!=null) { "Версия обновления изменилась. Проверьте обновления снова." }
                val apk=Updater.download(applicationContext,url,token){p->
                    UpdateDownloads.progress(target,p)
                    runCatching { notifications.notify(PROGRESS_ID,downloading(p)) }
                }
                UpdateDownloads.ready(applicationContext,target,apk)
                completed("Нажмите, чтобы открыть настройки и установить обновление.",true)
            } catch (e: Exception) {
                val message="Ошибка: ${e.message.orEmpty().take(180)}"
                UpdateDownloads.failed(applicationContext,message)
                completed("$message. Откройте настройки, чтобы повторить.",false)
            } finally {
                withContext(NonCancellable + Dispatchers.Main) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
        }
        return START_REDELIVER_INTENT
    }
    override fun onDestroy() { scope.cancel();super.onDestroy() }
}
