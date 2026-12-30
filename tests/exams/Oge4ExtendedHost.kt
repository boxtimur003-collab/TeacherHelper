package ru.teacher.helper

/** Independent editorial answers from unkeyed printed practice; actual matcher and worksheet. */
fun main(){
    val expected="354 452 235 542 524 245 541 135 423 241 254 523 532 421 342 512 325 312 143 231 152 352 415 431 125 234 213 435 453 341 251 145 534 243 345 124 514 351 123 315 521 513 412 451 413 214 153 134 132 324".split(' ')
    val matches=ExamOge4ExtendedCorpus.questions
    check(matches.size==50 && ExamBank.pool(ExamKind.OGE,4).size==100)
    check(ExamBank.questions.size>=2924 && ExamBank.questions.subList(2874,2924)==matches)
    check(matches.map{it.answer}==expected && expected.distinct().size==50)
    check(matches.flatMap{it.options}.distinct().size==250)
    for(letter in 0..2) check(expected.groupingBy{it[letter]}.eachCount().values.toSet()==setOf(10))
    for((i,q) in matches.withIndex()){
        check(q.exam==ExamKind.OGE && q.number==4 && q.ordered && !q.multi)
        check(q.id=="grammar-oge-4-practice-${i+51}" && ExamBank.find(q.id)==q)
        check(q.options.size==5 && q.note.lines().size==6)
        check(q.options.all{it.length>20} && q.note.lines().drop(1).all{it.length>24})
        for(a in 0..6)for(b in 0..6)for(c in 0..6){
            val key="$a$b$c"
            check(q.isCorrect(key)==(key==expected[i])){"${q.id}: $key"}
        }
        check(q.isCorrect(expected[i].toList().joinToString(", ")))
        check(!q.isCorrect(expected[i]+"0"))
        check(!q.isCorrect(expected[i]+"x"))
    }
    val (paper,key)=ExamBank.worksheet(ExamKind.OGE,matches,"Пунктуационные правила",true)
    matches.forEachIndexed{i,q->
        check(paper.contains("${i+1}. [№ 4] ${q.display()}"))
        check(key.contains("${i+1}. ${expected[i]}\n${q.explanation()}"))
        check(!paper.contains(q.note))
    }
    println("OGE4 PASS: 50 independently reviewed ordered keys, 250 unique sentences, 17150 answer triples, worksheet keys/notes and actual OGE4 pool100.")
}
