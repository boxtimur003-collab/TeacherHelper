package ru.teacher.helper

/** Independent keys for the eight pre-existing colon mini-texts, reviewed by
 * FIPI syntactic classes after correcting four excess BSP distractors. */
fun main(){
    val expected="15 145 145 15 14 134 145 14".split(' ')
    val corrected=expected.mapIndexed{i,key->
        val q=ExamBank.find("grammar-ege-21-${13+i}")!!
        check(q.exam==ExamKind.EGE && q.number==21 && q.answer==key && q.multi && !q.ordered)
        check(q.note.lines().size==6 && q.options.size==5)
        for(mask in 0 until 32){
            val digits=(1..5).filter{mask and (1 shl (it-1))!=0}.joinToString("")
            check(q.isCorrect(digits)==(digits==key))
        }
        check(q.isCorrect(key.reversed().toList().joinToString(", ")))
        check(!q.isCorrect(key+key.last()))
        q
    }
    check(ExamBank.questions.size>=2874 && ExamBank.pool(ExamKind.EGE,21).size>=50)
    val noColon=corrected.flatMap{q->q.options.withIndex().filter{':' !in it.value}.map{q.id to it.index+1}}
    check(noColon==listOf("grammar-ege-21-13" to 4,"grammar-ege-21-16" to 3,"grammar-ege-21-17" to 5,"grammar-ege-21-20" to 5))
    val (paper,key)=ExamBank.worksheet(ExamKind.EGE,corrected,"Коррекция БСП",true)
    corrected.forEachIndexed{i,q->
        check(paper.contains("${i+1}. [№ 21] ${q.display()}") && !paper.contains(q.note))
        check(key.contains("${i+1}. ${expected[i]}\n${q.explanation()}"))
    }
    println("Legacy EGE21 PASS: 8 exact reviewed keys, 256 answer subsets, four excess BSP distractors removed, worksheet consistency.")
}
