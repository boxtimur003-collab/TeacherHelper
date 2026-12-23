package ru.teacher.helper

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.DigestOutputStream
import java.security.MessageDigest

/** Streaming binary delta for complete signed APKs. Does not rebuild ZIP entries or signatures. */
internal object ApkDelta {
    private val MAGIC = "THDELTA1".toByteArray(Charsets.US_ASCII)
    private const val COPY = 1
    private const val DATA = 2
    private const val END = 0
    private const val MAX_BYTES = 2L * 1024 * 1024 * 1024
    private const val BUFFER = 1024 * 1024

    fun sha256(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        val b = ByteArray(BUFFER)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(b)
                if (n < 0) break
                hash.update(b, 0, n)
            }
        }
        return hex(hash.digest())
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /**
     * [baseHash] must have just been calculated on [base]; [targetHash] comes from the
     * independent APK asset digest in the release API (not from the patch), as does [targetSize]. Output is
     * kept only when byte count, base/target header hashes, and computed target hash match.
     */
    fun apply(base: File, patch: InputStream, output: File, baseHash: String,
              targetHash: String, targetSize: Long, onProgress: (Int) -> Unit = {}) {
        try {
            val stream = DataInputStream(patch.buffered(BUFFER))
            val magic = ByteArray(MAGIC.size).also(stream::readFully)
            checkIO(magic.contentEquals(MAGIC), "Неподдерживаемый формат обновления")
            val oldSize = stream.readLong()
            val newSize = stream.readLong()
            val oldDigest = hex(ByteArray(32).also(stream::readFully))
            val newDigest = hex(ByteArray(32).also(stream::readFully))
            checkIO(oldSize in 1..MAX_BYTES && oldSize == base.length() && oldDigest == baseHash,
                "Обновление не подходит к установленной версии")
            checkIO(newSize in 1..MAX_BYTES && newSize == targetSize && newDigest == targetHash, "Некорректная цель обновления")
            val hash = MessageDigest.getInstance("SHA-256")
            val b = ByteArray(BUFFER)
            RandomAccessFile(base, "r").use { old ->
                DigestOutputStream(output.outputStream().buffered(BUFFER), hash).use { out ->
                    var written = 0L
                    var last = -1
                    fun write(read: (ByteArray, Int) -> Unit, size: Long) {
                        checkIO(size in 1..(newSize - written), "Некорректный размер блока")
                        var remain = size
                        while (remain > 0) {
                            val n = minOf(remain, b.size.toLong()).toInt()
                            read(b, n)
                            out.write(b, 0, n)
                            remain -= n
                            written += n
                            val now = (written * 100 / newSize).toInt().coerceAtMost(99)
                            if (now != last) { last = now; onProgress(now) }
                        }
                    }
                    var operations = 0
                    while (true) {
                        val op = stream.readUnsignedByte()
                        if (op == END) break
                        checkIO(++operations <= 2_000_000, "Слишком много блоков обновления")
                        when (op) {
                            COPY -> {
                                val offset = stream.readLong()
                                val length = stream.readLong()
                                checkIO(offset >= 0 && offset <= oldSize && length in 1..(oldSize - offset),
                                    "Некорректный блок исходного APK")
                                old.seek(offset)
                                write({ data, n -> old.readFully(data, 0, n) }, length)
                            }
                            DATA -> write({ data, n -> stream.readFully(data, 0, n) }, stream.readLong())
                            else -> throw IOException("Неизвестный блок обновления")
                        }
                    }
                    checkIO(written == newSize && stream.read() == -1, "Неполное или повреждённое обновление")
                }
            }
            checkIO(hex(hash.digest()) == targetHash, "Контрольная сумма APK не совпадает")
            onProgress(100)
        } catch (e: Exception) {
            output.delete()
            throw e
        }
    }

    private fun checkIO(ok: Boolean, message: String) {
        if (!ok) throw IOException(message)
    }
}
