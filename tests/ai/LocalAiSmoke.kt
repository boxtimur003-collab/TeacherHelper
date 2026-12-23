package ru.teacher.helper
import android.content.Context
import java.io.File
fun main(args: Array<String>) {
    val directory = File(args[1]).apply { mkdirs() }
    val ctx = Context(directory, File(args[0]))
    val reply = LocalAi.answer(ctx, "Как пишется: карова или корова? Ответь одним словом.")
    check(!reply.isNullOrBlank() && reply.contains("корова", ignoreCase = true)) { "Reply: $reply" }
    check(directory.resolve("local-ai/qwen-05b-74a4da8c9fdb.gguf").length() == 491400032L)
    println("LocalAi JNI answer: $reply")
    LocalAi.trim()
}
