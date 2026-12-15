package ru.teacher.helper

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Проверка слова по интернету без ключей: есть ли у слова статья в русском разделе Викисловаря.
 * Результат — только подсказка для спорных слов; при любой ошибке сети возвращается null (неизвестно).
 */
object Web {
    private val memo = HashMap<String, Boolean?>()
    private var budget = 0

    /** Сколько запросов в сети разрешено за один запуск агента (чтобы не зависнуть на медленном интернете). */
    fun reset(maxRequests: Int) {
        budget = maxRequests
        // «неизвестно» (null) не запоминаем: при новом запуске попробуем ещё раз
        memo.entries.removeAll { it.value == null }
    }

    fun exists(word: String): Boolean? {
        val w = word.lowercase()
        if (memo.containsKey(w)) return memo[w]
        if (budget <= 0) return null
        budget--
        val r = runCatching {
            val url = "https://ru.wiktionary.org/w/api.php?action=parse&format=json&redirects=1&prop=sections&page=" +
                URLEncoder.encode(w, "UTF-8")
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 5000
            c.readTimeout = 6000
            c.setRequestProperty("User-Agent", "TeacherHelper/1.0 (школьный помощник; Android)")
            if (c.responseCode != 200) return@runCatching null
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            if (j.has("error")) {
                // страницы нет
                if (j.getJSONObject("error").optString("code") == "missingtitle") false else null
            } else {
                val sec = j.getJSONObject("parse").getJSONArray("sections")
                var ru = false
                for (i in 0 until sec.length()) {
                    if (sec.getJSONObject(i).optString("line").startsWith("Русск")) { ru = true; break }
                }
                ru
            }
        }.getOrNull()
        memo[w] = r
        return r
    }
}
