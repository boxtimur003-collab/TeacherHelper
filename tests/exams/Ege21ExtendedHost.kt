package ru.teacher.helper

/** Frozen editorial keys from the unkeyed mini-texts, checked through actual
 * ExamBank, answer matcher and worksheet export. */
fun main(){
    val expected="13 245 15 135 24 13 13 15 13 256 14 15 13 145 25 23 25 136 13 25 135 12 15 146 13 13 245 15 245 25 13 36 34 256 14 13 24 24 15 14 156 15 34 15 25 25 146 14 23 35".split(' ')
    val matches=ExamEge21ExtendedCorpus.questions
    check(matches.size==50 && ExamBank.pool(ExamKind.EGE,21).size==100)
    check(ExamBank.questions.size>=2992 && ExamBank.questions.subList(2942,2992)==matches)
    check(matches.map{it.answer}==expected)
    check(matches.flatMap{it.options}.distinct().size==268)
    var checks=0
    for((i,q) in matches.withIndex()){
        check(q.exam==ExamKind.EGE && q.number==21 && q.multi && !q.ordered)
        check(q.id=="grammar-ege-21-practice-${i+51}" && ExamBank.find(q.id)==q)
        check(q.options.size in 5..6 && q.note.lines().size==q.options.size+1)
        check(q.options.all{it.length>20} && q.note.lines().drop(1).all{it.length>24})
        for(mask in 0 until (1 shl q.options.size)){
            val answer=(1..q.options.size).filter{mask and (1 shl(it-1))!=0}.joinToString("")
            check(q.isCorrect(answer)==(answer==expected[i])){"${q.id}: $answer"}
            checks++
        }
        check(q.isCorrect(expected[i].reversed().toList().joinToString(", ")))
        check(!q.isCorrect(expected[i]+"0"))
        check(!q.isCorrect(expected[i]+expected[i].last()))
        check(!q.isCorrect(expected[i]+"x"))
    }
    val (paper,key)=ExamBank.worksheet(ExamKind.EGE,matches,"Пунктуационный анализ",true)
    matches.forEachIndexed{i,q->
        check(paper.contains("${i+1}. [№ 21] ${q.display()}"))
        check(key.contains("${i+1}. ${expected[i]}\n${q.explanation()}"))
        check(!paper.contains(q.note))
    }
    check(checks==2176)
    println("EGE21 extended PASS: 50 independently reviewed keys, 268 unique sentences, $checks answer subsets, worksheet keys/notes and actual EGE21 pool100.")
}
