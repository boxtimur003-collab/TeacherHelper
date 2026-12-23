package ru.teacher.helper

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

/** Genuine on-device Qwen model. Prompts and chat history are never sent to a server. */
internal object LocalAi {
    const val MODEL_NAME = "Qwen 2.5 · 1,5 млрд параметров"
    const val MODEL_BYTES = 1117320736L
    const val MODEL_SHA256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e"
    private const val ASSET = "local-ai/qwen2.5-1.5b-instruct-q4_k_m.gguf"
    private const val MiB = 1024L * 1024
    private val requestIds = AtomicLong()
    private val loaded by lazy {
        try {
            System.loadLibrary("teacher_ai")
            true
        } catch (_: LinkageError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    internal class Request internal constructor(val id: Long) {
        @Volatile var cancelled = false
            private set
        fun cancel() {
            cancelled = true
            if (loaded) runCatching { cancelNative(id) }
        }
    }
    fun request() = Request(requestIds.incrementAndGet())

    data class Message(val role: String, val text: String)
    data class Reply(val text: String? = null, val error: String? = null)

    private val system = """
Ты локальный помощник ученика и учителя по русскому языку и учёбе.
Отвечай на русском, спокойно и понятно. Решай задания пошагово, объясняй правило.
Если просят тест или вариант, составь новые задания и ключ в конце. Не выдавай упражнения за официальные.
Учитывай предыдущие сообщения диалога. Если чего-то не знаешь, сообщи об этом.
Не выдумывай факты. Не утверждай, что пользовался Интернетом: доступа к нему нет.
""".trimIndent()

    private fun modelFile(ctx: Context, request: Request, status: (String) -> Unit): File? {
        val dir = File(ctx.filesDir, "local-ai").apply { mkdirs() }
        val model = File(dir, "qwen-15b-" + MODEL_SHA256.take(12) + ".gguf")
        if (model.length() == MODEL_BYTES) return model
        // Previous 0.5B model cache is reconstructible and no longer used.
        File(dir, "qwen-05b-74a4da8c9fdb.gguf").delete()
        val tmp = File(dir, "model.part")
        tmp.delete()
        if (dir.usableSpace < MODEL_BYTES + 64 * MiB) return null
        status("Подготавливаю модель · 0%")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            ctx.assets.open(ASSET).use { input ->
                tmp.outputStream().buffered(1024 * 1024).use { out ->
                    val buffer = ByteArray(1024 * 1024)
                    var done = 0L
                    var old = -1
                    while (true) {
                        if (request.cancelled) return null
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        done += n
                        if (done > MODEL_BYTES) return null
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        val pct = (done * 100 / MODEL_BYTES).toInt()
                        if (pct != old) { old = pct; status("Подготавливаю модель · $pct%") }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            if (tmp.length() != MODEL_BYTES || hash != MODEL_SHA256 || request.cancelled) return null
            if (!tmp.renameTo(model)) return null
            return model
        } finally {
            tmp.delete()
        }
    }

    /**
     * Native context is bounded. Preserve newest complete actual turns, rather than concatenating
     * artificial chat roles into one user message. Strip role delimiters from all user/assistant text.
     */
    internal fun boundedHistory(history: List<Message>, question: String): List<Message> {
        fun safe(text: String) = text.replace("<|", "‹|").replace("|>", "|›").trim()
        val latest = safe(question).take(4500)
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
        reply(ctx, question, emptyList(), request(), status).text

    /** Runs only on a worker; one local model at once, memory-mapped weights and bounded context. */
    @Synchronized
    fun reply(ctx: Context, question: String, history: List<Message>, request: Request,
              status: (String) -> Unit = {}): Reply {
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
            val file = modelFile(ctx, request, status)
                ?: return Reply(error = if (request.cancelled) "Остановлено" else "Не удалось подготовить модель. Проверьте, что свободно не менее 1,2 ГБ внутренней памяти, или переустановите полную сборку.")
            if (request.cancelled) return Reply(error = "Остановлено")
            status("Локальный ИИ думает…")
            val messages = boundedHistory(history, question)
            val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
            val generated = generateNative(
                file.absolutePath.toByteArray(Charsets.UTF_8),
                messages.map { it.role.toByteArray(Charsets.UTF_8) }.toTypedArray(),
                messages.map { it.text.toByteArray(Charsets.UTF_8) }.toTypedArray(),
                threads, 512, request.id
            )?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotBlank() }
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

    fun trim() { if (loaded) runCatching { releaseNative() } }

    private external fun generateNative(path: ByteArray, roles: Array<ByteArray>, messages: Array<ByteArray>,
                                        threads: Int, maxTokens: Int, requestId: Long): ByteArray?
    private external fun cancelNative(requestId: Long)
    private external fun releaseNative()
}
