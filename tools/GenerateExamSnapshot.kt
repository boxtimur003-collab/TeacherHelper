package ru.teacher.helper

import java.io.File

fun main(args:Array<String>){
    require(args.size==1)
    val file=File(args[0])
    val questions=ExamBank.questions
    file.parentFile?.mkdirs()
    file.outputStream().use{ExamSnapshot.write(questions,it)}
    val decoded=file.inputStream().use(ExamSnapshot::read)
    check(decoded==questions)
    println("Prepared ${questions.size} questions, ${file.length()} bytes, exact snapshot parity")
}
