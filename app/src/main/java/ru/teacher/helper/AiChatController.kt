package ru.teacher.helper

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

internal data class AiTurn(
    val id: String, val question: String, val answer: String? = null,
    val label: String = "", val error: Boolean = false,
)

internal data class AiConversation(val id: String, val title: String, val turns: List<AiTurn>, val updated: Long)

/** Kept entirely separate from the old multitool chat file; no migration of captured text. */
private class AiHistory(context: Context) {
    companion object { private val io=Executors.newSingleThreadExecutor().asCoroutineDispatcher() }
    private val prefs by lazy { context.getSharedPreferences("offline_ai_conversations", Context.MODE_PRIVATE) }

    suspend fun load(): List<AiConversation> = withContext(io) { runCatching {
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
    }.getOrDefault(emptyList()) }

    suspend fun store(chats: List<AiConversation>):Boolean = withContext(io) { runCatching {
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
        prefs.edit().putString("chat_list_v1", array.toString()).commit()
    }.getOrDefault(false) }
}

internal data class AiOperation(val id:Long,val request:LocalAi.Request,val background:Boolean,val installing:Boolean=false)
internal data class AiCompletion(val id:Long,val chatId:String,val cancelled:Boolean,val success:Boolean)
internal data class AiSnapshot(
    val loaded:Boolean=false,
    val chats:List<AiConversation> = emptyList(),
    val operation:AiOperation?=null,
    val status:String="",
    val notice:String="",
    val modelState:LocalAi.ModelState?=null,
    val completion:AiCompletion?=null,
    val requestedChat:String?=null,
    val openRevision:Long=0
)

/** Process-wide chat state survives recomposition, rotation and navigation.
 * Only actual user Send starts a foreground service. Process death never replays requests silently.
 */
internal object AiChatController {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val mutable=MutableStateFlow(AiSnapshot())
    val state:StateFlow<AiSnapshot> = mutable
    val isBusy get()=mutable.value.operation!=null
    private var storage:AiHistory?=null
    fun initialize(context:Context){
        if(storage!=null)return
        val app=context.applicationContext
        val h=AiHistory(app);storage=h
        scope.launch {
            val chats=h.load()
            val model=withContext(Dispatchers.IO){LocalAi.state(app)}
            mutable.value=mutable.value.copy(loaded=true,chats=chats,modelState=model)
        }
    }
    fun openChatId(id:String?){
        mutable.value=mutable.value.copy(requestedChat=id,openRevision=mutable.value.openRevision+1)
    }
    fun consumeOpenRequest(){mutable.value=mutable.value.copy(requestedChat=null)}
    fun clearNotice(){mutable.value=mutable.value.copy(notice="")}
    private fun setChat(chat:AiConversation){
        mutable.value=mutable.value.copy(chats=(mutable.value.chats.filterNot{it.id==chat.id}+chat).sortedByDescending{it.updated})
    }
    fun deleteChat(id:String){
        if(isBusy)return
        val remaining=mutable.value.chats.filterNot{it.id==id}
        mutable.value=mutable.value.copy(chats=remaining)
        scope.launch { if(storage?.store(remaining)!=true)mutable.value=mutable.value.copy(notice="Не удалось сохранить историю.") }
    }
    private fun setProgress(id:Long,text:String){
        scope.launch { if(mutable.value.operation?.id==id && mutable.value.operation?.request?.cancelled==false)mutable.value=mutable.value.copy(status=text) }
    }
    fun cancel(id:Long?=null){
        val op=mutable.value.operation?:return
        if(id!=null && id!=op.id)return
        op.request.cancel()
        mutable.value=mutable.value.copy(status="Останавливаю…")
    }
    fun cancelForegroundOnly(){
        // Model installation was explicitly requested; keep in process on navigation/rotation.
        mutable.value.operation?.takeIf{!it.background&&!it.installing}?.let{cancel(it.id)}
    }
    fun trim(){ if(!isBusy)LocalAi.trim() }
    fun install(context:Context){
        if(!mutable.value.loaded || isBusy)return
        val request=LocalAi.request();val app=context.applicationContext
        mutable.value=mutable.value.copy(operation=AiOperation(request.id,request,false,true),status="Подготовка модели…",notice="")
        scope.launch{
            val result=withContext(Dispatchers.IO){LocalAi.prepare(app,request,true){setProgress(request.id,it)}}
            val model=withContext(Dispatchers.IO){LocalAi.state(app)}
            if(mutable.value.operation?.id==request.id)mutable.value=mutable.value.copy(operation=null,status="",modelState=model,
                notice=if(result.ready)"Модель установлена. ИИ работает без интернета." else result.error.orEmpty())
        }
    }

    /** Explicitly invoked by EGE writing page, or its own essay form. */
    fun requestEssay(context:Context,source:String,problem:String,essay:String?,background:Boolean):String? {
        val request=AiEssay.Request(source,problem,essay)
        return submit(context,null,request.display(),background,request)
    }
    fun submit(context:Context,chatId:String?,text:String,background:Boolean,essay:AiEssay.Request?=null):String?{
        val s=mutable.value
        if(!s.loaded || s.operation!=null || text.isBlank())return null
        val app=context.applicationContext
        val now=System.currentTimeMillis()
        val base=s.chats.firstOrNull{it.id==chatId}?:AiConversation(UUID.randomUUID().toString(),text.lineSequence().first().take(42),emptyList(),now)
        val history=base.turns.asReversed().asSequence().filter{it.answer!=null&&!it.error}.take(6).toList().asReversed().flatMap{
            val assistant=if(it.label=="Проверенный банк приложения") it.answer.orEmpty().substringBefore("\n\n").take(360)+"\nПолная подборка и ключи доступны в предыдущем сообщении из банка." else it.answer.orEmpty()
            listOf(LocalAi.Message("user",it.question),LocalAi.Message("assistant",assistant))
        }
        val turn=AiTurn(UUID.randomUUID().toString(),text)
        val request=LocalAi.request()
        setChat(base.copy(turns=base.turns+turn,updated=now))
        mutable.value=mutable.value.copy(operation=AiOperation(request.id,request,background),status="Готовлю ответ…",notice="",completion=null)
        if(background){
            val started=runCatching{ContextCompat.startForegroundService(context,Intent(app,AiAnswerService::class.java).putExtra(AiAnswerService.EXTRA_REQUEST_ID,request.id))}.isSuccess
            if(!started)serviceUnavailable(request.id)
        }
        scope.launch {
            storage?.store(mutable.value.chats)
            val result=withContext(Dispatchers.IO){
                if(request.cancelled)Agent.ChatReply("Остановлено",false,true)
                else runCatching {
                    if(essay!=null)Agent.essay(app,essay,request){setProgress(request.id,it)}
                    else {
                        if(AiPracticeDraft.isCollectionRequest(text)) ExamAssets.prepare(app)
                        Agent.chat(app,text,history,request){setProgress(request.id,it)}
                    }
                }.getOrElse{Agent.ChatReply("Не удалось обработать вопрос. Попробуйте ещё раз.",false,true)}
            }
            if(mutable.value.operation?.id!=request.id)return@launch
            val convo=mutable.value.chats.firstOrNull{it.id==base.id}
            if(convo!=null){
                val completed=if(request.cancelled)turn.copy(answer="Остановлено",error=true)else turn.copy(answer=result.text,label=result.label,error=result.error)
                setChat(convo.copy(turns=convo.turns.map{if(it.id==turn.id)completed else it},updated=System.currentTimeMillis()))
            }
            val saved=storage?.store(mutable.value.chats)==true
            val model=withContext(Dispatchers.IO){LocalAi.state(app)}
            if(mutable.value.operation?.id==request.id)mutable.value=mutable.value.copy(operation=null,status="",modelState=model,
                completion=AiCompletion(request.id,base.id,request.cancelled,!result.error && saved && !request.cancelled),
                notice=if(!saved)"Не удалось записать историю. Скопируйте ответ, пока он открыт." else mutable.value.notice)
        }
        return base.id
    }
    fun serviceUnavailable(id:Long){
        val op=mutable.value.operation?.takeIf{it.id==id}?:return
        mutable.value=mutable.value.copy(operation=op.copy(background=false),notice="Не удалось запустить фоновый режим. Оставьте приложение открытым.")
    }
}
