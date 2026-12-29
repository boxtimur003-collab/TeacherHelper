package ru.teacher.helper

import java.io.File

fun main(args:Array<String>){
    require(args.size==2)
    val before=File(args[0]).inputStream().use(ExamSnapshot::read)
    val after=File(args[1]).inputStream().use(ExamSnapshot::read)
    val byId=after.associateBy{it.id}
    check(before.size==2790 && after.size in listOf(2830,2850))
    check(before.all{byId[it.id]==it}) { "An existing record changed" }
    val oldIds=before.map{it.id}.toSet()
    check(after.filter{it.id in oldIds}==before) { "Existing record order changed" }
    val added=after.filter{it.id !in oldIds}
    val expected=mapOf((ExamKind.EGE to 5) to 3,(ExamKind.EGE to 6) to 4,(ExamKind.OGE to 9) to 5,(ExamKind.OGE to 8) to 28) +
        if(after.size==2850) mapOf((ExamKind.OGE to 4) to 20) else emptyMap()
    check(added.size==expected.values.sum())
    check(added.groupingBy{it.exam to it.number}.eachCount()==expected)
    fun normalize(s:String)=s.lowercase().replace('ё','е').trim().replace(Regex("\\s+")," ")
    val previousPrompts=before.map{normalize(it.prompt)}.toSet()
    check(added.map{normalize(it.prompt)}.distinct().size==added.size && added.none{normalize(it.prompt) in previousPrompts})
    check(added.all{it.answer.isNotBlank()&&it.note.isNotBlank()&&it.isCorrect(it.answer)})
    val counts=after.groupingBy{it.exam to it.number}.eachCount()
    check(counts.size==37 && counts.values.count{it>=100}==23)
    println("Snapshot parity: all 2790 old records and order unchanged; ${added.size} unique new records, ${after.size} total, 23/37 categories >=100")
}
