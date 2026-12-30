package ru.teacher.helper

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.random.Random

fun main(){
    val e=StudyCorpus.pool("c-y-i",ExamKind.EGE)
    val o=StudyCorpus.pool("c-y-i",ExamKind.OGE)
    check(e.size==105 && o.size==105)
    val old=ByteArrayOutputStream()
    ExamSnapshot.write(e.take(95)+o.take(95),old)
    val hash=MessageDigest.getInstance("SHA-256").digest(old.toByteArray()).joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
    check(hash=="51a0ec922c2d79696b7bb1cbd417667eb63d6ca3e9254343ff433834a1f6afd2")
    val keys=listOf("и","и","и","и","и","ы","ы","ы","ы","ы")
    for((exam,bank) in listOf(ExamKind.EGE to e,ExamKind.OGE to o)){
        val added=bank.drop(95)
        check(added.map{it.answer}==keys)
        check(added.map{it.id}.distinct().size==10 && added.map{it.prompt}.distinct().size==10)
        check(added.all{it.prompt.count{ch->ch=='…'}==1&&it.note.contains('\n')&&it.note.length>40})
        for(q in added) check(StudyCorpus.find(q.id)==q)
        val older=bank.take(95).map{it.id}.toSet()
        val fresh=StudyCorpus.practice("c-y-i",exam,10,older,Random(8))
        check(fresh.map{it.id}.toSet()==added.map{it.id}.toSet())
    }
    println("PASS: 95 existing study records exact for both exams; 10 new explained contexts; 105 each; fresh practice reaches each new task.")
}
