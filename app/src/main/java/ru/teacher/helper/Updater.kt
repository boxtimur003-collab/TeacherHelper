package ru.teacher.helper

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.DigestOutputStream
import java.security.MessageDigest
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
    private data class Asset(val url: String, val size: Long, val sha: String?)
    private data class Release(val apk: Asset, val patches: Map<String, Asset>)
    @Volatile private var release: Release? = null
    private val deltaName = Regex("TeacherHelper-([0-9a-f]{64})\\.thdelta")
    private val shaPattern = Regex("sha256:([0-9a-fA-F]{64})")

    private fun parseAsset(o: JSONObject, token: String): Asset = Asset(
        if (token.isBlank()) o.getString("browser_download_url") else o.getString("url"),
        o.optLong("size", -1L),
        shaPattern.matchEntire(o.optString("digest"))?.groupValues?.get(1)?.lowercase(),
    )

    private fun open(url: String, token: String, accept: String): HttpURLConnection {
        var u = url
        var tk = token
        for (i in 0 until 6) {
            val target = URL(u)
            require(target.protocol == "https") { "Обновление доступно только по HTTPS" }
            val c = target.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("User-Agent", "TeacherHelper")
            if (tk.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $tk")
            val code = c.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val redirect = c.getHeaderField("Location")
                c.disconnect()
                if (redirect == null) break
                u = URL(target, redirect).toString()
                tk = "" // не передаём токен по перенаправлению
                continue
            }
            return c
        }
        throw Exception("Слишком много перенаправлений")
    }

    private fun json(url: String, token: String): String {
        val c = open(url, token, "application/vnd.github+json")
        try {
            if (c.responseCode != 200) throw Exception("GitHub ответил ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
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
            var apk: Asset? = null
            val patches = mutableMapOf<String, Asset>()
            for (i in 0 until list.length()) {
                val a = list.getJSONObject(i)
                val name = a.getString("name")
                if (name.endsWith(".apk") && apk == null) {
                    apk = parseAsset(a, token)
                }
                deltaName.matchEntire(name)?.groupValues?.get(1)?.let { base ->
                    patches[base] = parseAsset(a, token)
                }
            }
            asset = apk?.url
            release = apk?.let { Release(it, patches.toMap()) }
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

    /** Prefer a verified binary delta; a missing/invalid patch always falls back to the full APK. */
    @Synchronized
    fun download(ctx: Context, url: String, token: String, onProgress: (Int) -> Unit): File {
        val record = release?.takeIf { it.apk.url == url }
        val finished = File(ctx.cacheDir, "update.apk")
        val temp = File(ctx.cacheDir, "update.apk.part")
        temp.delete()

        // Avoid downloading twice after granting Android's install-from-unknown-sources permission.
        if (finished.isFile && record?.apk?.sha != null &&
            finished.length() == record.apk.size && ApkDelta.sha256(finished) == record.apk.sha) {
            onProgress(100)
            return finished
        }
        finished.delete()

        // Android applicationInfo.sourceDir points to the exact APK installed by PackageInstaller.
        // On split installations or any different build, the hash won't match and we use the full APK.
        val apkSha = record?.apk?.sha
        if (record != null && apkSha != null && record.patches.isNotEmpty()) {
            try {
                val installed = File(ctx.applicationInfo.sourceDir)
                if (installed.isFile) {
                    val baseSha = ApkDelta.sha256(installed)
                    val patch = record.patches[baseSha]
                    if (patch != null && patch.size in 1 until record.apk.size) {
                        val c = open(patch.url, token, "application/octet-stream")
                        try {
                            if (c.responseCode != 200) throw IOException("Не удалось скачать изменения")
                            c.inputStream.use {
                                ApkDelta.apply(installed, it, temp, baseSha, apkSha, record.apk.size, onProgress)
                            }
                            if (temp.length() != record.apk.size) throw IOException("Неверный размер APK")
                            if (!temp.renameTo(finished)) throw IOException("Не удалось сохранить обновление")
                            return finished
                        } finally {
                            c.disconnect()
                        }
                    }
                }
            } catch (_: Exception) {
                temp.delete()
                onProgress(0)
            }
        }

        val c = open(url, token, "application/octet-stream")
        try {
            if (c.responseCode != 200) throw Exception("Не удалось скачать: ${c.responseCode}")
            val total = record?.apk?.size?.takeIf { it > 0 } ?: c.contentLengthLong
            val hash = MessageDigest.getInstance("SHA-256")
            var sum = 0L
            c.inputStream.use { input ->
                DigestOutputStream(temp.outputStream().buffered(), hash).use { output ->
                    val b = ByteArray(1024 * 1024)
                    var last = -1
                    while (true) {
                        val n = input.read(b)
                        if (n < 0) break
                        sum += n
                        if (total > 0 && sum > total) throw IOException("Некорректный размер APK")
                        output.write(b, 0, n)
                        if (total > 0) {
                            val now = (sum * 100 / total).toInt().coerceAtMost(99)
                            if (now != last) { last = now; onProgress(now) }
                        }
                    }
                }
            }
            if (total > 0 && sum != total) throw IOException("APK скачан не полностью")
            val actual = hash.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            if (apkSha != null && actual != apkSha) throw IOException("Контрольная сумма APK не совпадает")
            if (!temp.renameTo(finished)) throw IOException("Не удалось сохранить обновление")
            onProgress(100)
            return finished
        } finally {
            c.disconnect()
            temp.delete()
        }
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
