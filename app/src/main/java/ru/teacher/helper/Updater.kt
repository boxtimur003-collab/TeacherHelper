package ru.teacher.helper

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Commit(val sha: String, val msg: String, val date: String)

data class UpdateInfo(
    val commits: List<Commit>,
    val newCount: Int,
    val releaseSha: String?,
    val assetUrl: String?,
    val available: Boolean,
    val building: Boolean,
)

/** Проверка новых коммитов и сборок в GitHub, скачивание и установка APK. */
object Updater {
    private fun open(url: String, token: String, accept: String): HttpURLConnection {
        var u = url
        var tk = token
        for (i in 0 until 6) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("User-Agent", "TeacherHelper")
            if (tk.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $tk")
            val code = c.responseCode
            if (code in 301..308) {
                u = c.getHeaderField("Location") ?: break
                tk = "" // на другой хост токен не передаём
                c.disconnect()
                continue
            }
            return c
        }
        throw Exception("Слишком много перенаправлений")
    }

    private fun json(url: String, token: String): String {
        val c = open(url, token, "application/vnd.github+json")
        if (c.responseCode != 200) throw Exception("GitHub ответил ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    fun check(repo: String, token: String, current: String): UpdateInfo {
        val arr = JSONArray(json("https://api.github.com/repos/$repo/commits?per_page=30", token))
        val commits = (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            val c = o.getJSONObject("commit")
            Commit(
                o.getString("sha"),
                c.getString("message").lineSequence().first(),
                c.getJSONObject("author").optString("date").take(10),
            )
        }
        var relSha: String? = null
        var asset: String? = null
        try {
            val r = JSONObject(json("https://api.github.com/repos/$repo/releases/latest", token))
            relSha = Regex("sha:\\s*([0-9a-f]{40})").find(r.optString("body"))?.groupValues?.get(1)
            val list = r.getJSONArray("assets")
            for (i in 0 until list.length()) {
                val a = list.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) {
                    asset = if (token.isBlank()) a.getString("browser_download_url") else a.getString("url")
                    break
                }
            }
        } catch (_: Exception) {
        }
        val idx = commits.indexOfFirst { it.sha == current }
        val newCount = when {
            idx >= 0 -> idx
            current == "local" -> 0
            else -> commits.size
        }
        return UpdateInfo(
            commits = commits,
            newCount = newCount,
            releaseSha = relSha,
            assetUrl = asset,
            available = asset != null && relSha != null && relSha != current,
            building = commits.isNotEmpty() && relSha != null && commits[0].sha != relSha,
        )
    }

    fun download(ctx: Context, url: String, token: String, onProgress: (Int) -> Unit): File {
        val c = open(url, token, "application/octet-stream")
        if (c.responseCode != 200) throw Exception("Не удалось скачать: ${c.responseCode}")
        val f = File(ctx.cacheDir, "update.apk")
        val total = c.contentLengthLong
        c.inputStream.use { i ->
            f.outputStream().use { o ->
                val b = ByteArray(65536)
                var sum = 0L
                while (true) {
                    val n = i.read(b)
                    if (n <= 0) break
                    o.write(b, 0, n)
                    sum += n
                    if (total > 0) onProgress((sum * 100 / total).toInt())
                }
            }
        }
        return f
    }

    /** false, если сначала нужно разрешить установку из этого приложения. */
    fun install(ctx: Context, apk: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }
}
