package ru.teacher.helper

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cloud assignment transport. The local bank stays authoritative for questions and keys.
 * The database stores assignments and one immutable student report, not scores or auth tokens. */
internal data class CloudHomework(
    val id:String, val title:String, val teacherUid:String, val studentEmail:String,
    val link:String, val explain:Boolean, val status:String, val report:String, val feedback:String
)
internal data class HomeworkAnswer(val id:String,val answer:String,val explanation:String)
internal data class HomeworkReport(val answers:List<HomeworkAnswer>, val written:List<String>) {
    fun json():String=JSONObject().apply {
        put("answers",JSONArray().apply { answers.forEach { a -> put(JSONObject().apply {
            put("id",a.id);put("answer",a.answer.take(500));put("explanation",a.explanation.take(600))
        }) } })
        put("written",JSONArray(written.map { it.take(8_000) }))
    }.toString().also{require(it.length<=180_000){"Ответы слишком длинные."}}
    companion object {
        fun parse(json:String):HomeworkReport {
            require(json.length<=180_000)
            val root=JSONObject(json)
            val answers=root.getJSONArray("answers")
            val written=root.getJSONArray("written")
            require(answers.length() in 1..120 && written.length() <= 3)
            return HomeworkReport(List(answers.length()){i->
                val a=answers.getJSONObject(i)
                HomeworkAnswer(a.getString("id").also{require(it.length<=120)},a.getString("answer").also{require(it.length<=500)},a.getString("explanation").also{require(it.length<=600)})
            },List(written.length()){i->written.getString(i).also{require(it.length<=8_000)}}).also{
                require(it.answers.map{a->a.id}.distinct().size==it.answers.size)
            }
        }
    }
}

internal object CloudAssignments {
    private const val COLLECTION="teacherAssignments"
    private const val WEB="https://boxtimur003-collab.github.io/TeacherHelper/share/#v2/"
    private const val LOCAL="teacherhelper://assignment/v2/"
    private val ID=Regex("[a-f0-9]{32}")
    private val EMAIL=Regex("[^\\s@]{1,100}@[^\\s@]{1,120}")
    fun url(id:String):String {require(ID.matches(id));return WEB+id}
    fun idFromLink(link:String):String? {
        val s=link.trim()
        val id=when {s.startsWith(WEB)->s.removePrefix(WEB);s.startsWith(LOCAL)->s.removePrefix(LOCAL);else->return null}
        return id.takeIf{ID.matches(it)}
    }
    fun signedIn():Boolean=TeacherAccount.cloudReady() && runCatching{TeacherAccount.auth()?.currentUser?.let{it.isEmailVerified && !it.email.isNullOrBlank()}==true}.getOrDefault(false)
    private fun requirePrivateCache() {
        check(TeacherAccount.cloudReady()) {
            (TeacherAccount.accountIssue(TeacherAccount.auth() != null) ?: TeacherLoginDiagnostics.Issue.CLOUD_UNAVAILABLE).userMessage()
        }
    }
    private fun user():com.google.firebase.auth.FirebaseUser {
        requirePrivateCache()
        return runCatching{TeacherAccount.auth()?.currentUser}.getOrNull()?.takeIf{it.isEmailVerified && !it.email.isNullOrBlank()}
            ?: throw IllegalStateException("Войдите через Google в настройках, затем повторите.")
    }
    private fun db():com.google.firebase.firestore.CollectionReference {
        requirePrivateCache()
        return FirebaseFirestore.getInstance().collection(COLLECTION)
    }
    private suspend fun<T> Task<T>.resultAwait():T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener{if(continuation.isActive)continuation.resume(it)}
        addOnFailureListener{if(continuation.isActive)continuation.resumeWithException(it)}
        addOnCanceledListener{continuation.cancel()}
    }
    private fun com.google.firebase.firestore.DocumentSnapshot.homework():CloudHomework? {
        if(!exists())return null
        return runCatching { CloudHomework(id,getString("title")!!,getString("teacherUid")!!,
            getString("studentEmail")!!,getString("link")!!,getBoolean("explain")!!,
            getString("status")!!,getString("report").orEmpty(),getString("feedback").orEmpty()) }.getOrNull()
    }
    suspend fun create(title:String, recipient:String, link:String, explain:Boolean):CloudHomework {
        val current=user();val email=recipient.trim()
        require(EMAIL.matches(email)){"Введите Google-почту ученика целиком."}
        require(!email.equals(current.email,true)){"Укажите адрес ученика, а не своей учётной записи."}
        require(link.length<=6_000 && AssignmentLink.looksLikeLink(link) && idFromLink(link)==null)
        val id=UUID.randomUUID().toString().replace("-","")
        val item=CloudHomework(id,title.trim().take(100).ifBlank{"Работа по русскому языку"},current.uid,email,link,explain,"new","","")
        db().document(id).set(mapOf("teacherUid" to current.uid,"studentEmail" to email,
            "title" to item.title,"link" to link,"explain" to explain,"status" to "new",
            "report" to "","feedback" to "","createdAt" to FieldValue.serverTimestamp(),
            "submittedAt" to null,"reviewedAt" to null)).resultAwait()
        return item
    }
    suspend fun list(asTeacher:Boolean):List<CloudHomework> {
        val current=user()
        val query=if(asTeacher)db().whereEqualTo("teacherUid",current.uid) else db().whereEqualTo("studentEmail",current.email!!)
        // Source.SERVER avoids stale status and old account's cached assignments.
        return query.limit(100).get(Source.SERVER).resultAwait().documents.sortedByDescending{it.getTimestamp("createdAt")?.seconds?:0L}.mapNotNull{it.homework()}
    }
    suspend fun read(id:String):CloudHomework {
        val current=user();require(ID.matches(id))
        val h=db().document(id).get(Source.SERVER).resultAwait().homework() ?: error("Работа не найдена.")
        require(h.studentEmail==current.email){"Эта работа назначена другому аккаунту."}
        return h
    }
    suspend fun submit(id:String, report:HomeworkReport) {
        val current=user();val homework=read(id);require(homework.studentEmail==current.email)
        // Retry after a lost acknowledgement is idempotent.
        val encoded=report.json()
        if(homework.status!="new"){
            require(homework.report==encoded){"Работа уже отправлена. Изменить ответы нельзя."}
            return
        }
        db().document(id).update(mapOf("status" to "submitted","report" to encoded,"submittedAt" to FieldValue.serverTimestamp())).resultAwait()
    }
    suspend fun review(id:String,feedback:String){
        user();require(ID.matches(id));require(feedback.isNotBlank()&&feedback.length<=2000)
        db().document(id).update(mapOf("status" to "reviewed","feedback" to feedback,"reviewedAt" to FieldValue.serverTimestamp())).resultAwait()
    }
    fun message(error:Throwable):String = when {
        error is IllegalArgumentException || error is IllegalStateException -> error.message?.take(180)?:"Проверьте данные."
        error is com.google.firebase.firestore.FirebaseFirestoreException -> when(error.code){
            com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Нет доступа к работе. Проверьте Google-аккаунт."
            com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE -> "Нет связи с сервером. Повторите при подключении к интернету."
            else -> "Не удалось связаться с сервером работ. Повторите позже."
        }
        else -> "Не удалось выполнить действие. Проверьте интернет и повторите."
    }
}
