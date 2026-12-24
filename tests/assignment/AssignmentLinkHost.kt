package ru.teacher.helper

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

private fun rejected(block:()->Unit){check(runCatching(block).isFailure)}
fun main(){
    val exam=ExamKind.EGE
    val questions=(1..120).map{i->ExamQuestion("EGE-share-$i",exam,4,"Тренировочное задание $i",listOf("ответ А","ответ Б"),"1","объяснение")}
    val byId=questions.associateBy{it.id}
    val link=AssignmentLink.encode(exam,questions)
    check(link.length<6000)
    check(link.startsWith("https://boxtimur003-collab.github.io/TeacherHelper/share/#v1/"))
    check(AssignmentLink.looksLikeLink(link))
    check(AssignmentLink.decode(link){byId[it]}==(exam to questions))
    val scheme="teacherhelper://assignment/"+link.substringAfter('#')
    check(AssignmentLink.looksLikeLink(scheme))
    check(AssignmentLink.decode(scheme){byId[it]}==(exam to questions))
    check(!AssignmentLink.looksLikeLink("https://evil.example/TeacherHelper/share/#v1/"+link.substringAfterLast('/')))
    check(!AssignmentLink.looksLikeLink("teacherhelper://assignment/v2/"+link.substringAfterLast('/')))
    check(!AssignmentLink.looksLikeLink(scheme+"?redirect=https://example.com"))
    val cloud="a123456789012345678901234567890c"
    check(AssignmentLink.looksLikeLink("teacherhelper://assignment/v2/"+cloud))
    check(AssignmentLink.looksLikeLink("https://boxtimur003-collab.github.io/TeacherHelper/share/#v2/"+cloud))
    check(!AssignmentLink.looksLikeLink("teacherhelper://assignment/v2/"+cloud+"?query=1"))
    check(!AssignmentLink.looksLikeLink("teacherhelper://assignment/v2/"+cloud.dropLast(1)))
    rejected{AssignmentLink.decode("teacherhelper://assignment/v2/"+cloud){null}}
    rejected{AssignmentLink.decode(link){null}}
    rejected{AssignmentLink.decode(link){byId[it]?.copy(prompt="Изменённый вопрос")}}
    rejected{AssignmentLink.encode(exam,listOf(questions.first(),questions.first()))}
    rejected{AssignmentLink.encode(ExamKind.OGE,questions)}
    rejected{AssignmentLink.encode(exam,questions+questions.first().copy(id="overflow"))}
    val bomb=ByteArrayOutputStream().also{stream->GZIPOutputStream(stream).use{it.write(ByteArray(20_000))}}
    rejected{AssignmentLink.decode("teacherhelper://assignment/v1/"+Base64.getUrlEncoder().withoutPadding().encodeToString(bomb.toByteArray())){byId[it]}}
    // No answer material is in the token; same prompt/options with different key creates same link.
    check(AssignmentLink.encode(exam,questions.map{it.copy(answer="2",note="другой ключ")})==link)
    check(ExamClock.durationMillis(ExamKind.EGE)==12_600_000L)
    check(ExamClock.durationMillis(ExamKind.OGE)==14_100_000L)
    check(ExamClock.remaining(1000L,2000L,200L,1300L)==700L)
    check(ExamClock.remaining(1000L,2000L,1001L,1000L)==0L)
    check(ExamClock.format(12_600_000L)=="03:30:00")
    check(ExamClock.format(1)=="00:00:01")
    val real=ExamBank.practice(ExamKind.EGE,null,1,emptySet())
    val realLink=AssignmentLink.encode(ExamKind.EGE,real)
    check(AssignmentLink.decode(realLink,ExamBank::find).second==real)
    val choices=ExamBank.studyTopics().filter{it.count>=15}.take(3)
    check(choices.size==3)
    val sets=StudyPaperBuilder.build(choices.associate{it.id to 5},3)
    check(sets.size==3&&sets.all{it.size==15&&it.map(ExamQuestion::display).distinct().size==it.size})
    sets.forEach{paper->check(AssignmentLink.decode(AssignmentLink.encode(ExamKind.EGE,paper),ExamBank::find).second==paper)}
    println("Actual bank full variant and thematic work link round-trips passed.")
    println("Assignment link round-trip for 120 items (length "+link.length+"), scheme fallback, validation, bounded decompression and exam clock passed.")
}
