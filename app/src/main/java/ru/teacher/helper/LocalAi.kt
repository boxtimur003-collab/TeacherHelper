package ru.teacher.helper

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Genuine on-device Qwen model. Prompts and chat history are never sent to a server. */
internal object LocalAi {
    const val MODEL_NAME = "Qwen 2.5 · 1,5 млрд параметров"
    const val MODEL_BYTES = 1117320736L
    const val MODEL_SHA256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e"
    private const val ASSET = "local-ai/qwen2.5-1.5b-instruct-q4_k_m.gguf"
    private const val MiB = 1024L * 1024
    private val requestIds = AtomicLong()
    private val nativeLoader = lazy {
        try {
            System.loadLibrary("teacher_ai")
            true
        } catch (_: LinkageError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private val loaded get() = nativeLoader.value
    private val inference = lazy { Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "teacher-ai-inference").apply { isDaemon = true }
    } }
    private val trimPending = AtomicBoolean()
    private const val MODEL_URL = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf?download=true"

    internal class Request internal constructor(val id: Long) {
        @Volatile var cancelled = false
            private set
        fun cancel() {
            cancelled = true
            if (nativeLoader.isInitialized() && loaded) runCatching { cancelNative(id) }
        }
    }
    fun request() = Request(requestIds.incrementAndGet())

    data class Message(val role: String, val text: String)
    data class Reply(val text: String? = null, val error: String? = null)

    private val system = """
Ты локальный помощник ученика и учителя по русскому языку и учёбе.
Отвечай на русском, спокойно и понятно. Решай задания пошагово, объясняй правило.
Для составления тестов и ключей применяется проверенный банк приложения, а не твоя память. Не придумывай задания и ключи.
Учитывай предыдущие сообщения диалога. Если чего-то не знаешь, сообщи об этом.
Не выдумывай факты. Не утверждай, что пользовался Интернетом: доступа к нему нет.
""".trimIndent()

    enum class ModelState { READY, BUNDLED, DOWNLOAD_REQUIRED, UNSUPPORTED }
    data class Preparation(val ready:Boolean, val error:String?=null)
    private fun directory(ctx:Context) = File(ctx.filesDir,"local-ai")
    private fun modelFile(ctx:Context) = File(directory(ctx),"qwen-15b-"+MODEL_SHA256.take(12)+".gguf")
    private fun marker(ctx:Context) = File(directory(ctx),"qwen-15b-"+MODEL_SHA256.take(12)+".verified")
    private fun stamp(model:File) = "${model.length()}:${model.lastModified()}:$MODEL_SHA256"
    private fun recorded(ctx:Context) = runCatching { marker(ctx).readText() }.getOrNull()
    private fun bundled(ctx:Context) = runCatching { ctx.assets.list("local-ai")?.contains(ASSET.substringAfterLast('/')) == true }.getOrDefault(false)
    fun state(ctx:Context):ModelState = when {
        !loaded -> ModelState.UNSUPPORTED
        modelFile(ctx).let { it.length()==MODEL_BYTES && recorded(ctx)!="bad:"+stamp(it) } -> ModelState.READY
        bundled(ctx) -> ModelState.BUNDLED
        else -> ModelState.DOWNLOAD_REQUIRED
    }

    @Synchronized fun prepare(ctx:Context, request:Request, allowDownload:Boolean=false, status:(String)->Unit={}):Preparation {
        if(request.cancelled)return Preparation(false,"Остановлено")
        if(!loaded)return Preparation(false,"Для локального ИИ нужен 64-битный процессор.")
        val model=modelFile(ctx)
        val isBundled=bundled(ctx)
        return try{
            if(model.length()==MODEL_BYTES){
                if(recorded(ctx)=="ok:"+stamp(model))return Preparation(true)
                status("Проверяю сохранённую модель…")
                if(ModelTransfer.verify(model,MODEL_BYTES,MODEL_SHA256){request.cancelled}){
                    runCatching { marker(ctx).writeText("ok:"+stamp(model)) }
                    return Preparation(true)
                }
                if(request.cancelled)return Preparation(false,"Остановлено")
                runCatching { marker(ctx).writeText("bad:"+stamp(model)) }
                if(!allowDownload)return Preparation(false,"Модель повреждена. Установите её повторно в панели ИИ.")
                if(!model.delete())return Preparation(false,"Не удалось заменить повреждённую модель.")
            }
            if(!isBundled && !allowDownload)return Preparation(false,"Установите локальную модель в верхней панели ИИ. Словари и банк заданий уже работают без сети.")
            val partial=File(directory(ctx),"qwen-15b-"+MODEL_SHA256.take(12)+".part")
            val ok=ModelTransfer.receive(model,partial,MODEL_BYTES,MODEL_SHA256,{request.cancelled},status){offset->
                if(isBundled)ModelTransfer.Source(ctx.assets.open(ASSET),0) else ModelTransfer.openHttps(MODEL_URL,offset,MODEL_BYTES)
            }
            if(ok)runCatching { marker(ctx).writeText("ok:"+stamp(model)) }
            Preparation(ok,if(ok)null else "Остановлено. Частичная загрузка сохранена.")
        }catch(e:IOException){Preparation(false,e.message?:"Не удалось подготовить модель.")}
        catch(_:Exception){Preparation(false,"Не удалось подготовить модель. Проверьте подключение и свободную память.")}
    }

    /**
     * Native context is bounded. Preserve newest complete actual turns, rather than concatenating
     * artificial chat roles into one user message. Strip role delimiters from all user/assistant text.
     */
    internal fun boundedHistory(history: List<Message>, question: String, essayMode: Boolean = false): List<Message> {
        fun safe(text: String) = text.replace("<|", "‹|").replace("|>", "|›").trim()
        val latest = safe(question).take(if (essayMode) 7200 else 4500)
        var remaining = 9000 - latest.length
        val pairs = mutableListOf<Message>()
        // Chat history is chronological and made of completed pairs. Neither omit half a pair nor
        // accidentally treat an error/status message as an assistant utterance.
        val complete = history.filter { it.role == "user" || it.role == "assistant" }
        for (pair in complete.chunked(2).takeLast(6).asReversed()) {
            if (pair.size != 2 || pair[0].role != "user" || pair[1].role != "assistant") continue
            val u = safe(pair[0].text).takeLast(1800)
            val a = safe(pair[1].text).take(2200)
            if (u.length + a.length > remaining) break
            pairs.add(0, Message("assistant", a))
            pairs.add(0, Message("user", u))
            remaining -= u.length + a.length
        }
        return listOf(Message("system", system)) + pairs + Message("user", latest)
    }

    /** Legacy API preserved for callers; the dedicated chat uses rich errors and conversation. */
    fun answer(ctx: Context, question: String, status: (String) -> Unit = {}): String? =
        reply(ctx, question, emptyList(), request(), status = status).text

    /** Runs only on a worker; one local model at once, memory-mapped weights and bounded context. */
    @Synchronized
    fun reply(ctx: Context, question: String, history: List<Message>, request: Request,
              essayMode:Boolean=false, status: (String) -> Unit = {}): Reply {
        if (request.cancelled) return Reply(error = "Остановлено")
        if (question.isBlank()) return Reply(error = "Введите вопрос.")
        if (!loaded) return Reply(error = "Для локального ИИ нужен 64-битный процессор. Словари и тренировки доступны.")
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            if (info.lowMemory || info.availMem < 1400 * MiB)
                return Reply(error = "Недостаточно свободной оперативной памяти (нужно около 1,4 ГБ). Закройте другие приложения и повторите.")
        }
        return try {
            val prepared = prepare(ctx, request, status = status)
            if(!prepared.ready)return Reply(error=prepared.error)
            val file=modelFile(ctx)
            if(request.cancelled)return Reply(error="Остановлено")
            status("Локальный ИИ думает…")
            val messages=boundedHistory(history,question,essayMode)
            val cpuCount=Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            val threads=if(cpuCount<=2)cpuCount else (cpuCount-2).coerceIn(2,3)
            val generated=inference.value.submit<String?> {
                if(request.cancelled)null else generateNative(
                    file.absolutePath.toByteArray(Charsets.UTF_8),
                    messages.map{it.role.toByteArray(Charsets.UTF_8)}.toTypedArray(),
                    messages.map{it.text.toByteArray(Charsets.UTF_8)}.toTypedArray(),
                    threads,if(essayMode) 896 else 512,request.id,NativeProgress{tokens->
                        if(!request.cancelled)status(if(tokens<0)"Контекст · обработано ${-tokens} токенов" else "Ответ · $tokens токенов")
                    }
                )?.toString(Charsets.UTF_8)?.trim()?.takeIf{it.isNotBlank()}
            }.get()
            when {
                request.cancelled -> Reply(error = "Остановлено")
                generated != null -> Reply(text = generated)
                else -> Reply(error = "Не удалось получить ответ. Попробуйте сократить вопрос или повторить позже.")
            }
        } catch (_: LinkageError) {
            Reply(error = "Модуль локальной модели недоступен на этом устройстве.")
        } catch (_: Exception) {
            Reply(error = "Локальная модель не смогла завершить ответ. Проверьте свободную память.")
        }
    }

    fun trim() {
        if(nativeLoader.isInitialized() && loaded && trimPending.compareAndSet(false,true)){
            inference.value.submit { try { releaseNative() } finally { trimPending.set(false) } }
        }
    }

    fun interface NativeProgress { fun onTokens(count: Int) }

    private external fun generateNative(path: ByteArray, roles: Array<ByteArray>, messages: Array<ByteArray>,
                                        threads: Int, maxTokens: Int, requestId: Long, progress:NativeProgress): ByteArray?
    private external fun cancelNative(requestId: Long)
    private external fun releaseNative()
}
