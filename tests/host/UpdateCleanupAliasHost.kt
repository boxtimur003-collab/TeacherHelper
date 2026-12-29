package ru.teacher.helper

import java.nio.file.Files
import java.io.File

fun main() {
    val root=Files.createTempDirectory("teacher-cleanup-alias").toFile()
    try {
        val cache=File(root,"cache").apply{mkdirs()}
        val files=File(root,"files").apply{mkdirs()}
        val outside=File(root,"unrelated").apply{mkdirs()}
        val retained=File(outside,"qwen-05b-74a4da8c9fdb.gguf").apply{writeText("retain outside")}
        val externalPart=File(outside,"update.apk.part").apply{writeText("retain part")}
        val externalApk=File(outside,"update.apk").apply{writeText("retain apk")}
        val aliasRoot=File(root,"linked-cache")
        Files.createSymbolicLink(aliasRoot.toPath(),outside.toPath())
        Files.createSymbolicLink(File(files,"local-ai").toPath(),outside.toPath())
        Files.createSymbolicLink(File(cache,"update.apk.part").toPath(),externalPart.toPath())
        val removed=UpdateFileCleanup.removeObsolete(cache,files,false)
        check(retained.readText()=="retain outside" && externalPart.readText()=="retain part")
        check(removed==0L)
        check(Files.isSymbolicLink(File(files,"local-ai").toPath()) && Files.isSymbolicLink(File(cache,"update.apk.part").toPath()))
        check(UpdateFileCleanup.removeObsolete(aliasRoot,files,false)==0L)
        check(externalApk.readText()=="retain apk" && externalPart.readText()=="retain part")
        check(UpdateFileCleanup.removeObsolete(File(root,"missing-cache"),File(root,"missing-files"),false)==0L)
        println("Cleanup alias: linked root, linked parent, linked leaf and absent paths refused; external bytes unchanged.")
    } finally {
        Files.deleteIfExists(File(root,"linked-cache").toPath())
        Files.deleteIfExists(File(root,"files/local-ai").toPath())
        Files.deleteIfExists(File(root,"cache/update.apk.part").toPath())
        root.deleteRecursively()
    }
}
