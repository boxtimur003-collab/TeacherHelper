package ru.teacher.helper

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * ИИ-агент: получает текст (в том числе распознанный с фото), сам находит в нём задание,
 * проверяет сомнительные слова в интернете (gramota.ru и др.) и возвращает только готовый ответ.
 * Нужен ключ Anthropic API (⚙ Настройки).
 */
object Agent {
    private const val API = "https://api.anthropic.com/v1/messages"
    const val DEFAULT_MODEL = "claude-sonnet-5-5"

    private val SYSTEM = """
Ты — помощник учителя русского языка. Тебе присылают текст задания (часто это распознанный с фото или из PDF текст: бывают лишние слова, номера страниц, обрывки, пропуски обозначены «..», «…», «_»). Найди в нём задание, реши его и выведи ТОЛЬКО готовый ответ.

Правила, на которые нужно опираться:
1. З/С на конце приставок без-/бес-, воз-/вос-, из-/ис-, низ-/нис-, раз-/рас-, роз-/рос-, через-/черес-, чрез-/чрес-: перед звонкими согласными и гласными пишется з, перед глухими (к, п, с, т, ф, х, ц, ч, ш, щ) — с (безвестный, бесшумный, чересчур, чрезмерный, восхождение). Приставка с- всегда с (сдача, сгиб, сгущённое, скрасить). З в корне: здесь, здание, здравница, здоровье. Приставка бли(з): близлежащий, близсидящий. Приставки экс-/экз- — по слову (экспорт, экзамен, экзаменатор, экзотика, экспатриация, экспроприация, эксгибиционизм, экземпляр, экзопланета).
2. Ы/И после приставок на согласную: и меняется на ы (разыграть, безыдейный, предыстория, подытожить, предыдущий, безынициативный). Исключения: приставки меж-, сверх- и иноязычные контр-, транс-, пост-, суб-, дез-, супер-, пан-, анти-, архи-, ультра-, гипер-, интер-, экс-, нео-, псевдо-, де-, дис- — после них пишется и (межинститутский, сверхинтеллектуал, постиндустриальный, дезинфекция, контригра). После приставок двух-, трёх- и т.п. перед корнем на и — и.
3. Ъ после приставок на согласную перед е, ё, ю, я (объект, подъём, двухъярусный, субъект, адъютант, волеизъявление, безъядерный); ь в иноязычных словах перед гласными (павильон, шампиньон, смутьян, протодьякон, батальон, фортепьяно).
4. Пре-/при-: при- — приближение, присоединение, неполнота действия, близость (приморье, приклеить, пришкольный), пре- — «очень» или «пере-» (преинтересный, преградить, пренебрегать); сложные случаи решай по смыслу и по подсказке в скобках. Привратности, привилегия, президент, претендент, препятствие, прерогатива, презумпция, прецедент, прибегать — по словарю.
5. В остальных случаях опирайся на орфографический словарь и справочник «Грамота.ру».

Если слово сомнительное или редкое, проверь его поиском в интернете, предпочитая gramota.ru (не больше 6 поисков за ответ, только для действительно спорных слов).

Это может быть продолжение диалога: учитывай предыдущие сообщения (например, «а теперь следующее задание» или уточнение).

Формат ответа — строго внутри тегов <ответ>…</ответ>, без пояснений, правил и вступлений:
• Задание «Укажите варианты ответов, в которых во всех словах одного ряда пропущена одна и та же буква»: «Ответ: 1, 3, 4». Если в тексте несколько заданий с номерами, по одной строке на задание: «21. 1, 3».
• Задание «Вставьте пропущенные буквы»: слова с вставленными буквами в том же порядке и с той же нумерацией и разбивкой на строки, без объяснений.
• Если не хватает данных — одна короткая строка с причиной.
""".trim()

    /** history — предыдущие пары «сообщение → ответ» этого чата: агент продолжает диалог, а не начинает заново. */
    fun solve(apiKey: String, model: String, history: List<Pair<String, String>>, text: String): String {
        val messages = JSONArray()
        for ((u, a) in history) {
            messages.put(JSONObject().put("role", "user").put("content", u.take(8000)))
            messages.put(JSONObject().put("role", "assistant").put("content", "<ответ>${a.take(8000)}</ответ>"))
        }
        messages.put(JSONObject().put("role", "user").put("content", text.take(30000)))
        var out = ""
        for (round in 0 until 5) {
            val body = JSONObject()
                .put("model", model.ifBlank { DEFAULT_MODEL })
                .put("max_tokens", 4000)
                .put("system", SYSTEM)
                .put("tools", JSONArray().put(JSONObject().put("type", "web_search_20250305").put("name", "web_search").put("max_uses", 6)))
                .put("messages", messages)
            val resp = post(apiKey, body.toString())
            val content = resp.getJSONArray("content")
            out = extract(content)
            if (resp.optString("stop_reason") == "pause_turn") {
                // поиск занял много времени: продолжаем ход с того же места
                messages.put(JSONObject().put("role", "assistant").put("content", content))
                continue
            }
            break
        }
        val m = Regex("<ответ>([\\s\\S]*?)</ответ>").find(out)
        return (m?.groupValues?.get(1) ?: out).trim().ifBlank { throw Exception("Пустой ответ") }
    }

    /** Текст последнего ответа модели: всё, что после последнего результата поиска. */
    private fun extract(content: JSONArray): String {
        val sb = StringBuilder()
        for (i in 0 until content.length()) {
            val b = content.getJSONObject(i)
            when (b.optString("type")) {
                "web_search_tool_result" -> sb.setLength(0)
                "text" -> sb.append(b.optString("text"))
            }
        }
        return sb.toString()
    }

    private fun post(apiKey: String, body: String): JSONObject {
        val c = URL(API).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 20000
        c.readTimeout = 180000
        c.doOutput = true
        c.setRequestProperty("content-type", "application/json")
        c.setRequestProperty("x-api-key", apiKey.trim())
        c.setRequestProperty("anthropic-version", "2023-06-01")
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        if (code != 200) {
            val err = c.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            val msg = runCatching { JSONObject(err).getJSONObject("error").getString("message") }.getOrDefault(err.take(200))
            throw Exception(
                when (code) {
                    401 -> "неверный ключ API (401)"
                    429 -> "слишком много запросов, повторите позже (429)"
                    else -> "$code: $msg"
                },
            )
        }
        return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
    }
}
