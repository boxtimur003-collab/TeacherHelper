package ru.teacher.helper

import java.io.File
import java.nio.file.Files

fun main() {
    val root=Files.createTempDirectory("teacher-cleanup").toFile()
    try {
        val cache=File(root,"cache").apply{mkdirs()}
        val files=File(root,"files").apply{mkdirs()}
        val ai=File(files,"local-ai").apply{mkdirs()}
        fun fixture(dir:File,name:String,size:Int)=File(dir,name).apply{writeBytes(ByteArray(size))}
        val apk=fixture(cache,"update.apk",123)
        val part=fixture(cache,"update.apk.part",41)
        val obsolete=fixture(ai,"qwen-05b-74a4da8c9fdb.gguf",13)
        val active=fixture(ai,"qwen-15b-active.gguf",170)
        val chat=fixture(files,"chats.json",17)
        val export=fixture(cache,"teacher-works-abc.txt",9)
        val image=fixture(cache,"camera.jpg",28)
        check(UpdateFileCleanup.removeObsolete(cache,files,true)==54L)
        check(apk.exists()&&!part.exists()&&!obsolete.exists())
        check(UpdateFileCleanup.removeObsolete(cache,files,false)==123L)
        check(!apk.exists()&&active.exists()&&chat.exists()&&export.exists()&&image.exists())
        check(UpdateFileCleanup.removeObsolete(cache,files,false)==0L)
        println("Update cleanup: preserves pending APK, other files, active model and chats; removes stale APK/part/old model; idempotent.")
    } finally {root.deleteRecursively()}
}
