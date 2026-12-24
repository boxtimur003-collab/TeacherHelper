package ru.teacher.helper

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Private-file-only, resumable transfer. A partial is never treated as an installed model. */
internal object ModelTransfer {
    class Source(val input: InputStream, val offset: Long, val closeConnection: () -> Unit = {}) : AutoCloseable {
        override fun close() { try { input.close() } finally { closeConnection() } }
    }
    fun openHttps(url: String, offset: Long, total: Long): Source {
        var current = URL(url)
        repeat(8) {
            if (current.protocol != "https") throw IOException("Разрешены только HTTPS-ссылки модели.")
            val conn = current.openConnection() as HttpURLConnection
            conn.connectTimeout = 20_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
            try {
                when (val code = conn.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        val location = conn.getHeaderField("Location") ?: throw IOException("Переадресация модели без адреса.")
                        current = URL(current, location)
                        conn.disconnect()
                    }
                    200 -> return Source(conn.inputStream, 0) { conn.disconnect() }
                    206 -> {
                        val range = Regex("bytes (\\d+)-(\\d+)/(\\d+)").matchEntire(conn.getHeaderField("Content-Range").orEmpty())
                        val start = range?.groupValues?.get(1)?.toLongOrNull()
                        val end = range?.groupValues?.get(2)?.toLongOrNull()
                        val size = range?.groupValues?.get(3)?.toLongOrNull()
                        if (start != offset || end != total - 1 || size != total)
                            throw IOException("Сервер вернул неверный диапазон модели.")
                        return Source(conn.inputStream, offset) { conn.disconnect() }
                    }
                    else -> throw IOException("Не удалось скачать модель: HTTP $code.")
                }
            } catch (e: Exception) { conn.disconnect(); throw e }
        }
        throw IOException("Слишком много переадресаций модели.")
    }

    fun verify(file: File, total: Long, sha: String, cancelled: () -> Boolean): Boolean {
        if (file.length() != total) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1024 * 1024)
        file.inputStream().buffered().use { input ->
            while (true) {
                if (cancelled()) return false
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return !cancelled() && digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == sha
    }

    fun receive(target: File, partial: File, total: Long, sha: String,
                cancelled: () -> Boolean, status: (String) -> Unit, connect: (Long) -> Source): Boolean {
        target.parentFile?.mkdirs()
        if (partial.length() > total) partial.delete()
        if (cancelled()) return false
        val offset = partial.length()
        // Check already-finished partial first. It may have been interrupted just before verification.
        if (offset < total) {
            if ((target.parentFile?.usableSpace ?: 0) < total - offset + 64L * 1024 * 1024)
                throw IOException("Недостаточно места для скачивания модели.")
            connect(offset).use { source ->
                if (source.offset != 0L && source.offset != offset) throw IOException("Нельзя продолжить с этого смещения.")
                var done = source.offset
                var pct = -1
                val buffer = ByteArray(1024 * 1024)
                java.io.FileOutputStream(partial, source.offset > 0).buffered().use { output ->
                    while (true) {
                        if (cancelled()) return false
                        val n = source.input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        done += n
                        if (done > total) { partial.delete(); throw IOException("Размер модели больше ожидаемого.") }
                        output.write(buffer, 0, n)
                        val p = (done * 100 / total).toInt()
                        if (p != pct) { pct = p; status("Загрузка модели · $pct% (${done / 1_000_000} / ${total / 1_000_000} МБ)") }
                    }
                }
            }
        }
        if (cancelled()) return false
        if (partial.length() != total) throw IOException("Загрузка прервалась. Частичный файл сохранён.")
        status("Проверяю целостность модели…")
        if (!verify(partial, total, sha, cancelled)) {
            if (cancelled()) return false
            partial.delete()
            throw IOException("Контрольная сумма модели не совпала. Повторите загрузку.")
        }
        if (cancelled()) return false
        if (!partial.renameTo(target)) throw IOException("Не удалось сохранить модель.")
        return true
    }
}
