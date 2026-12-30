package ru.teacher.helper

/** Frozen editorial keys from the printed, unkeyed mini-texts, checked through
 * the actual ExamBank, answer matcher, and worksheet export. */
fun main() {
    val expected = "25 146 36 245 13 26 15 34 16 25 356 14 13 246 25 46 15 136 25 14 36 245 16 35".split(' ')
    val matches=ExamEgePunctuationMatchingCorpus.questions
    check(matches.size==24 && ExamBank.pool(ExamKind.EGE,21).size>=50)
    check(ExamBank.questions.size>=2874 && ExamBank.questions.subList(2850,2874)==matches)
    check(matches.map { it.answer }==expected)
    check(matches.flatMap{it.options}.distinct().size==144)
    for((i, question) in matches.withIndex()){
        check(question.exam==ExamKind.EGE && question.number==21 && question.multi && !question.ordered)
        check(question.id=="grammar-ege-21-extra-${i+1}" && ExamBank.find(question.id)==question)
        check(question.options.size==6 && question.note.lines().size==7)
        check(question.options.all { it.length>20 } && question.note.lines().drop(1).all { it.length>24 })
        for(mask in 0 until 64){
            val answer=(1..6).filter { (mask and (1 shl (it-1)))!=0 }.joinToString("")
            check(question.isCorrect(answer)==(answer==expected[i])) { "${question.id}: $answer" }
        }
        check(question.isCorrect(expected[i].reversed().toList().joinToString(", ")))
        check(!question.isCorrect(expected[i]+"0"))
        check(!question.isCorrect(expected[i]+expected[i].last()))
        check(!question.isCorrect(expected[i]+"x"))
    }
    val (paper,key)=ExamBank.worksheet(ExamKind.EGE,matches,"Пунктуационный анализ",true)
    matches.forEachIndexed { index,q ->
        check(paper.contains("${index+1}. [№ 21] ${q.display()}"))
        check(key.contains("${index+1}. ${expected[index]}\n${q.explanation()}"))
        check(!paper.contains(q.note))
    }
    println("EGE21 PASS: 24 exact reviewed keys, 144 unique sentences, 1536 answer subsets, worksheet keys/notes and actual ExamBank pool50.")
}
