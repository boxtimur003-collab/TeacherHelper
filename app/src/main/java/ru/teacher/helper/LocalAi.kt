package ru.teacher.helper

import android.app.ActivityManager
import android.content.Context
import java.io.File
import java.security.MessageDigest

/** Genuine on-device Qwen model. No prompt, response or student data is sent over the network. */
internal object LocalAi {
    private const val ASSET = "local-ai/qwen2.5-0.5b-instruct-q4_k_m.gguf"
    private const val SIZE = 491400032L
    private const val SHA256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db"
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

    private val system = """
Ты локальный помощник по русскому языку и учёбе. Отвечай на русском, кратко и понятно.
Объясняй правило или ход решения; если не уверен, прямо скажи об этом. Не выдумывай факты,
не выдавай свой черновик за проверенный ответ. Нельзя пользоваться интернетом.
""".trimIndent()

    private fun modelFile(ctx: Context, status: (String) -> Unit): File? {
        val dir = File(ctx.filesDir, "local-ai").apply { mkdirs() }
        val model = File(dir, "qwen-05b-" + SHA256.take(12) + ".gguf")
        if (model.length() == SIZE) return model
        if (dir.usableSpace < SIZE + 32 * 1024 * 1024L) return null
        status("Подготавливаю локальную модель…")
        val tmp = File(dir, "model.part")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            ctx.assets.open(ASSET).use { input ->
                tmp.outputStream().buffered(1024 * 1024).use { out ->
                    val buffer = ByteArray(1024 * 1024)
                    var done = 0L
                    var old = -1
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        done += n
                        if (done > SIZE) return null
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                        val pct = (done * 100 / SIZE).toInt()
                        if (pct != old) { old = pct; status("Подготавливаю локальную модель… $pct%") }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            if (tmp.length() != SIZE || hash != SHA256) return null
            if (!tmp.renameTo(model)) return null
            return model
        } finally {
            tmp.delete()
        }
    }

    /** Runs only on a worker; fixed context and four threads at most, small mobile memory budget. */
    @Synchronized
    fun answer(ctx: Context, question: String, status: (String) -> Unit = {}): String? {
        if (!loaded || question.isBlank()) return null
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            if (info.lowMemory || info.availMem < 700L * 1024 * 1024) return null
        }
        return try {
            val file = modelFile(ctx, status) ?: return null
            status("Локальный ИИ думает…")
            // Prevent the task text from injecting chat role markers.
            val safe = question.replace("<|", "‹|").replace("|>", "|›").take(3600)
            val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
            generateNative(file.absolutePath.toByteArray(Charsets.UTF_8), system.toByteArray(Charsets.UTF_8),
                safe.toByteArray(Charsets.UTF_8), threads, 160)
                ?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotBlank() }
        } catch (_: LinkageError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun trim() { if (loaded) runCatching { releaseNative() } }

    private external fun generateNative(path: ByteArray, system: ByteArray, prompt: ByteArray,
                                        threads: Int, maxTokens: Int): ByteArray?
    private external fun releaseNative()
}
