package ru.teacher.helper

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Один «ход» диалога: сообщение пользователя и ответ приложения.
 * answer != null — готовый ответ (режим «Ответ» или ИИ-агент); иначе ответ — разбор текста (ударения, орфография),
 * он пересчитывается из input с флагами stress/spell, поэтому хранить его не нужно.
 */
data class Turn(
    val id: String,
    val input: String,
    val answer: String?,
    val details: String?,
    val stress: Boolean,
    val spell: Boolean,
    val ts: Long,
    val brief: String? = null,
)

data class Chat(val id: String, val title: String, val updated: Long, val turns: List<Turn>)

/** Хранение чатов в файле chats.json во внутренней памяти приложения. */
object ChatStore {
    private const val FILE = "chats.json"

    @Synchronized
    fun save(ctx: Context, chats: List<Chat>) {
        runCatching {
            val arr = JSONArray()
            for (c in chats) {
                val turns = JSONArray()
                for (t in c.turns) {
                    turns.put(
                        JSONObject()
                            .put("id", t.id).put("input", t.input)
                            .put("answer", t.answer ?: JSONObject.NULL)
                            .put("details", t.details ?: JSONObject.NULL)
                            .put("stress", t.stress).put("spell", t.spell).put("ts", t.ts)
                            .put("brief", t.brief ?: JSONObject.NULL),
                    )
                }
                arr.put(JSONObject().put("id", c.id).put("title", c.title).put("updated", c.updated).put("turns", turns))
            }
            // сначала во временный файл (имя не заканчивается на .tmp: такие файлы чистит Dict.init), потом подменяем
            val tmp = File(ctx.filesDir, "$FILE.new")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(File(ctx.filesDir, FILE))) {
                File(ctx.filesDir, FILE).writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    @Synchronized
    fun load(ctx: Context): List<Chat> = runCatching {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) return emptyList()
        val arr = JSONArray(f.readText(Charsets.UTF_8))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val ta = o.getJSONArray("turns")
            Chat(
                o.getString("id"), o.getString("title"), o.optLong("updated"),
                (0 until ta.length()).map { j ->
                    val t = ta.getJSONObject(j)
                    Turn(
                        t.getString("id"), t.getString("input"),
                        if (t.isNull("answer")) null else t.getString("answer"),
                        if (t.isNull("details")) null else t.getString("details"),
                        t.optBoolean("stress", true), t.optBoolean("spell", true), t.optLong("ts"),
                        if (t.isNull("brief")) null else t.optString("brief"),
                    )
                },
            )
        }
    }.getOrDefault(emptyList())
}

/** Список чатов и текущий чат; любое изменение сразу сохраняется на диск. */
class ChatsState(private val ctx: Context) {
    val chats = mutableStateListOf<Chat>()
    var currentId by mutableStateOf<String?>(null)

    val current: Chat? get() = chats.firstOrNull { it.id == currentId }

    fun setAll(list: List<Chat>) {
        chats.clear()
        chats.addAll(list)
        currentId = list.maxByOrNull { it.updated }?.id
    }

    fun open(id: String) { currentId = id }

    /** Новый чат создаётся при отправке первого сообщения. */
    fun newChat() { currentId = null }

    fun add(turn: Turn) {
        val i = chats.indexOfFirst { it.id == currentId }
        if (i < 0) {
            val c = Chat(UUID.randomUUID().toString(), titleOf(turn.input), turn.ts, listOf(turn))
            chats.add(c)
            currentId = c.id
        } else {
            val c = chats[i]
            chats[i] = c.copy(turns = c.turns + turn, updated = turn.ts)
        }
        persist()
    }

    /** Дописывает готовый ответ к уже показанному сообщению. */
    fun updateTurn(turnId: String, answer: String, details: String?, brief: String? = null) {
        val i = chats.indexOfFirst { c -> c.turns.any { it.id == turnId } }
        if (i < 0) return
        val c = chats[i]
        chats[i] = c.copy(turns = c.turns.map { if (it.id == turnId) it.copy(answer = answer, details = details, brief = brief) else it })
        persist()
    }

    /** Заменяет слово в сообщении (нажатие на вариант исправления) и сохраняет. */
    fun replaceInput(turnId: String, from: String, to: String) {
        val i = chats.indexOfFirst { c -> c.turns.any { it.id == turnId } }
        if (i < 0) return
        val c = chats[i]
        chats[i] = c.copy(turns = c.turns.map { if (it.id == turnId) it.copy(input = Analyzer.replaceToken(it.input, from, to)) else it })
        persist()
    }

    fun delete(id: String) {
        chats.removeAll { it.id == id }
        if (currentId == id) currentId = null
        persist()
    }

    private fun titleOf(input: String): String {
        val line = input.trim().lineSequence().firstOrNull()?.trim().orEmpty()
        return if (line.isEmpty()) "Новый чат" else line.take(40)
    }

    private fun persist() {
        val snap = chats.toList()
        thread { ChatStore.save(ctx, snap) }
    }
}
