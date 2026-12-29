package ru.teacher.helper

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes

internal object UpdateFileCleanup {
    // Exact known filenames only. A symlinked local-ai folder must not turn
    // cleanup into deletion of an unrelated file outside the app directory.
    private fun remove(root: File, childDirectory: String?, name: String): Long = runCatching {
        val rootPath = root.toPath()
        if (!Files.isDirectory(rootPath, NOFOLLOW_LINKS)) return 0L
        val realRoot = rootPath.toRealPath()
        val parent = if (childDirectory == null) realRoot else realRoot.resolve(childDirectory)
        if (!Files.isDirectory(parent, NOFOLLOW_LINKS) || parent.toRealPath() != parent) return 0L
        val candidate = parent.resolve(name)
        val attributes = Files.readAttributes(candidate, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        if (!attributes.isRegularFile) return 0L
        if (Files.deleteIfExists(candidate)) attributes.size() else 0L
    }.getOrDefault(0L)

    fun removeObsolete(cacheDir: File,filesDir: File,keepReady: Boolean): Long {
        var freed = remove(cacheDir, null, "update.apk.part")
        freed += remove(filesDir, "local-ai", "qwen-05b-74a4da8c9fdb.gguf")
        if (!keepReady) freed += remove(cacheDir, null, "update.apk")
        return freed
    }
}
