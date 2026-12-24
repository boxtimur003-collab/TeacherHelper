package ru.teacher.helper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

/** Run only from a visible, explicitly submitted user request, never from boot/background. */
internal class AiAnswerService:Service() {
    companion object {
        const val EXTRA_REQUEST_ID="request_id"
        const val EXTRA_CHAT_ID="teacher_ai_chat_id"
        private const val ACTION_CANCEL="ru.teacher.helper.ai.CANCEL"
        private const val CHANNEL="teacher_ai_answers"
        private const val READY_CHANNEL="teacher_ai_ready"
        private const val WORKING_ID=4581
        private const val READY_ID=4582
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var observer:Job?=null
    private var wakeLock:PowerManager.WakeLock?=null
    private var activeId=-1L
    private var foreground=false
    private var latestStartId=0
    private val manager get()=getSystemService(NotificationManager::class.java)
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onCreate(){
        super.onCreate()
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"Локальный ИИ",NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(READY_CHANNEL,"Ответы ИИ",NotificationManager.IMPORTANCE_DEFAULT))
    }
    private fun openApp(chatId:String?=null):PendingIntent {
        val intent=Intent(this,MainActivity::class.java).putExtra("teacher_open_ai",true)
            .putExtra(EXTRA_CHAT_ID,chatId).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this,4584,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    private fun running(id:Long,status:String):Notification {
        val cancel=PendingIntent.getService(this,4583,Intent(this,AiAnswerService::class.java).setAction(ACTION_CANCEL)
            .putExtra(EXTRA_REQUEST_ID,id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("ИИ работает").setContentText(status.ifBlank{"Готовлю ответ…"}).setProgress(0,0,true)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(openApp())
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,"Стоп",cancel)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    }
    private fun complete(value:AiCompletion){
        if(value.cancelled)return
        val note=NotificationCompat.Builder(this,READY_CHANNEL).setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(if(value.success)"ИИ ответил" else "ИИ завершил работу")
            .setContentText(if(value.success)"Ответ сохранён в чате" else "Откройте чат для подробностей")
            .setAutoCancel(true).setContentIntent(openApp(value.chatId)).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        runCatching{manager.notify(READY_ID,note)}
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        latestStartId=startId
        val id=intent?.getLongExtra(EXTRA_REQUEST_ID,-1L)?:-1L
        if(intent?.action==ACTION_CANCEL){
            AiChatController.cancel(id)
            if(activeId<0L)stopSelfResult(startId)
            return START_NOT_STICKY
        }
        activeId=id;observer?.cancel()
        try{
            ServiceCompat.startForeground(this,WORKING_ID,running(id,AiChatController.state.value.status),
                if(Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            foreground=true
            runCatching{
                releaseWake()
                wakeLock=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"TeacherHelper:LocalAi")
                    .apply{setReferenceCounted(false);acquire(360_000L)}
            }
        }catch(_:Exception){
            AiChatController.serviceUnavailable(id);activeId=-1;stopSelfResult(startId);return START_NOT_STICKY
        }
        observer=scope.launch{
            var last=0L
            AiChatController.state.collect{ snapshot->
                if(activeId!=id)return@collect
                if(snapshot.operation?.id==id){
                    val now=android.os.SystemClock.elapsedRealtime()
                    if(now-last>=1000L||snapshot.status.startsWith("Останавливаю")){
                        runCatching{manager.notify(WORKING_ID,running(id,snapshot.status))}
                        last=now
                    }
                } else {
                    snapshot.completion?.takeIf{it.id==id}?.let(::complete)
                    activeId=-1;releaseWake()
                    if(foreground){stopForeground(STOP_FOREGROUND_REMOVE);foreground=false}
                    stopSelfResult(latestStartId);cancel()
                }
            }
        }
        return START_NOT_STICKY
    }
    private fun releaseWake(){runCatching{wakeLock?.let{if(it.isHeld)it.release()}};wakeLock=null}
    override fun onDestroy(){
        if(activeId>=0L)AiChatController.cancel(activeId)
        releaseWake();scope.cancel();super.onDestroy()
    }
}
