package ru.teacher.helper

import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files

fun main() {
    val source="Автор рассказа объясняет, почему человеку важно помогать другим. Он вспоминает добрый поступок."
    val problem="Почему важна помощь?"
    check(AiEssay.guard(AiEssay.Request(source,problem,null))==null)
    check(AiEssay.guard(AiEssay.Request(source,problem,"Краткий текст."))?.contains("150")==true)
    check(AiEssay.guard(AiEssay.Request(source,problem,source))?.contains("совпадает")==true)
    check(AiEssay.wordCount("М. Ю. Лермонтов писал о чём-то. 5 лет.") == 5)
    val long="Это мой самостоятельный вывод и пример. ".repeat(27)
    val valid=AiEssay.Request(source,problem,long)
    check(AiEssay.guard(valid)==null)
    val prompt=AiEssay.prompt(valid)
    check(prompt.contains(source)&&prompt.contains(long.trim())&&prompt.contains("К1")&&prompt.contains("К10")&&prompt.contains("Не выставляй баллы"))
    check(!AiEssay.Request("x".repeat(5001),problem,null).valid())
    check(AiEssay.result(AiEssay.Request(source,problem,null),"Недостаточный образец.").contains("короче"))
    val copyText=(source+" ").repeat(3)
    check(AiEssay.hasLongSourceCopy(copyText,copyText))
    check(AiEssay.result(AiEssay.Request(copyText,problem,null),copyText+"English").contains("совпадающих слов"))
    check(AiEssay.result(AiEssay.Request(copyText,problem,null),copyText+"English").contains("латиницей"))
    check(AiEssay.result(valid,"К1: замечание").contains("неполная проверка"))
    val dir=Files.createTempDirectory("teacher-transfer-test").toFile()
    try {
        val bytes=ByteArray(8192){(it*31).toByte()}
        val sha=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt()and 255)}
        val target=File(dir,"model")
        val partial=File(dir,"model.part")
        partial.writeBytes(bytes.copyOfRange(0,2000))
        var offset=-1L
        check(ModelTransfer.receive(target,partial,bytes.size.toLong(),sha,{false},{}) {
            offset=it; ModelTransfer.Source(ByteArrayInputStream(bytes.copyOfRange(it.toInt(),bytes.size)),it)
        })
        check(offset==2000L&&target.readBytes().contentEquals(bytes))
        check(ModelTransfer.verify(target,bytes.size.toLong(),sha){false})
        target.delete()
        partial.writeBytes(bytes.copyOfRange(0,2000))
        check(!ModelTransfer.receive(target,partial,bytes.size.toLong(),sha,{true},{}){error("must not connect")})
        check(partial.length()==2000L)
        partial.writeBytes(ByteArray(bytes.size))
        check(runCatching{ModelTransfer.receive(target,partial,bytes.size.toLong(),sha,{false},{}){error("must not connect")}}.isFailure)
        check(!partial.exists()&&!target.exists())
    }finally{dir.deleteRecursively()}
    println("Essay deterministic guards and resumable SHA transfer passed")
}
