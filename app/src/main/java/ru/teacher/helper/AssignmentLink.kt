package ru.teacher.helper

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** A portable, offline link. Only ordered bank IDs and a paper fingerprint travel.
 * No student's name, teacher account, title, source text, answers or notes are exported. */
internal object AssignmentLink {
    private const val SCHEME = "teacherhelper"
    private const val HOST = "assignment"
    private const val VERSION = "v1"
    private const val MAX_LINK = 6_000
    private const val MAX_PAYLOAD_BYTES = 16_384
    private const val MAX_QUESTIONS = 120
    private val ID = Regex("[A-Za-z0-9._:-]{1,120}")

    fun looksLikeLink(value: String): Boolean = token(value) != null || validCloudLink(value)

    private fun validCloudLink(value:String):Boolean {
        val text=value.trim()
        val prefix=when {
            text.startsWith("teacherhelper://assignment/v2/")->"teacherhelper://assignment/v2/"
            text.startsWith("https://boxtimur003-collab.github.io/TeacherHelper/share/#v2/")->"https://boxtimur003-collab.github.io/TeacherHelper/share/#v2/"
            else -> return false
        }
        return text.removePrefix(prefix).matches(Regex("[a-f0-9]{32}"))
    }

    private fun token(value: String): String? {
        val text = value.trim()
        if (text.length > MAX_LINK) return null
        return runCatching {
            val uri = URI(text)
            if (uri.userInfo != null || uri.port != -1 || uri.query != null) return@runCatching null
            val data = when {
                uri.scheme == SCHEME && uri.host == HOST && uri.fragment == null -> {
                    val parts = uri.rawPath.orEmpty().split('/')
                    if (parts.size != 3 || parts[0] != "" || parts[1] != VERSION) return@runCatching null
                    parts[2]
                }
                uri.scheme == "https" && uri.host == "boxtimur003-collab.github.io" &&
                    uri.rawPath == "/TeacherHelper/share/" -> uri.rawFragment?.takeIf{it.startsWith("$VERSION/")}?.removePrefix("$VERSION/")
                else -> null
            }
            data?.takeIf { it.isNotBlank() && it.all { c -> c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '-' } }
        }.getOrNull()
    }

    private fun fingerprint(exam: ExamKind, questions: List<ExamQuestion>): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(s: String) {
            val bytes = s.toByteArray(Charsets.UTF_8)
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        add(exam.name)
        for (q in questions) {
            // Validate the exercise's visible content, never expose a hash of short answers.
            add(q.id); add(q.number.toString()); add(q.prompt); add(q.options.size.toString())
            q.options.forEach(::add)
            add(q.multi.toString()); add(q.ordered.toString()); add(q.passageId.orEmpty())
        }
        return digest.digest().copyOf(12)
    }

    private fun validate(exam: ExamKind, questions: List<ExamQuestion>) {
        require(questions.size in 1..MAX_QUESTIONS) { "В ссылке должно быть от 1 до 120 заданий." }
        require(questions.all { it.exam == exam && ID.matches(it.id) }) { "В варианте есть несовместимые задания." }
        require(questions.map { it.id }.distinct().size == questions.size) { "Задания в ссылке повторяются." }
    }

    fun encode(exam: ExamKind, questions: List<ExamQuestion>): String {
        validate(exam, questions)
        val raw = ByteArrayOutputStream()
        DataOutputStream(raw).use { out ->
            out.writeByte(if (exam == ExamKind.EGE) 1 else 2)
            out.writeShort(questions.size)
            questions.forEach { out.writeUTF(it.id) }
            out.write(fingerprint(exam, questions))
        }
        require(raw.size() <= MAX_PAYLOAD_BYTES) { "Ссылка слишком длинная; отправьте вариант по частям." }
        val compact = ByteArrayOutputStream()
        GZIPOutputStream(compact).use { it.write(raw.toByteArray()) }
        val link = "https://boxtimur003-collab.github.io/TeacherHelper/share/#$VERSION/" + Base64.getUrlEncoder().withoutPadding().encodeToString(compact.toByteArray())
        require(link.length <= MAX_LINK) { "Ссылка слишком длинная; отправьте вариант по частям." }
        return link
    }

    /** Resolver is the installed, trusted bank rather than a network request. */
    fun decode(value: String, resolve: (String) -> ExamQuestion?): Pair<ExamKind, List<ExamQuestion>> {
        val payload = token(value) ?: throw IllegalArgumentException("Неверная или неподдерживаемая ссылка TeacherHelper.")
        val compressed = Base64.getUrlDecoder().decode(payload)
        val raw = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(compressed)).use { input ->
            val buffer = ByteArray(1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(raw.size() + n <= MAX_PAYLOAD_BYTES) { "Ссылка слишком длинная." }
                raw.write(buffer, 0, n)
            }
        }
        return DataInputStream(ByteArrayInputStream(raw.toByteArray())).use { input ->
            val exam = when (input.readUnsignedByte()) {
                1 -> ExamKind.EGE
                2 -> ExamKind.OGE
                else -> throw IllegalArgumentException("Неподдерживаемый тип экзамена.")
            }
            val count = input.readUnsignedShort()
            require(count in 1..MAX_QUESTIONS) { "Некорректное количество заданий." }
            val ids = List(count) { input.readUTF().also { id -> require(ID.matches(id)) } }
            require(ids.distinct().size == count) { "В ссылке повторяются задания." }
            val expected = ByteArray(12)
            input.readFully(expected)
            require(input.read() == -1) { "В ссылке есть лишние данные." }
            val questions = ids.map { resolve(it) ?: throw IllegalArgumentException("Задания из ссылки отсутствуют в этой версии. Обновите приложение.") }
            validate(exam, questions)
            require(MessageDigest.isEqual(expected, fingerprint(exam, questions))) { "Содержание задания изменилось. Попросите учителя отправить новую ссылку." }
            exam to questions
        }
    }
}
