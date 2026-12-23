package ru.teacher.helper

import java.io.File

internal object UpdateFileCleanup {
    fun removeObsolete(cacheDir: File,filesDir: File,keepReady: Boolean): Long {
        // Exact known filenames only. Cache may also contain camera images, exports and chat attachments.
        val candidates=mutableListOf(File(cacheDir,"update.apk.part"),File(filesDir,"local-ai/qwen-05b-74a4da8c9fdb.gguf"))
        if (!keepReady) candidates.add(File(cacheDir,"update.apk"))
        var freed=0L
        candidates.forEach { f -> if(f.isFile && !java.nio.file.Files.isSymbolicLink(f.toPath())) { val length=f.length();if(f.delete())freed+=length } }
        return freed
    }
}
