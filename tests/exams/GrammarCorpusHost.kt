package ru.teacher.helper

/** Independent structural, key and diversity checks; human editorial review still desirable. */
fun main() {
    val all=ExamGrammarCorpus.questions
    check(all.size==156){all.groupingBy{it.exam to it.number}.eachCount().toString()}
    check(all.map{it.id}.distinct().size==all.size)
    val grammar=all.filter{it.exam==ExamKind.EGE&&it.number==8}
    val punctuation=all.filter{it.exam==ExamKind.EGE&&it.number==21}
    val oge=all.filter{it.exam==ExamKind.OGE&&it.number==4}
    check(grammar.size==100&&punctuation.size==26&&oge.size==30)
    for(q in all){
        check(q.options.size==q.options.distinct().size){q.id}
        check(q.answer.all{it.digitToInt() in 1..q.options.size})
        check(q.answer.toList().distinct().size==q.answer.length)
        check(q.isCorrect(q.answer))
        check(q.isCorrect(q.answer.toList().joinToString(" ")))
        check(!q.isCorrect("0"+q.answer))
        check(!q.isCorrect(q.answer+"x"))
        check(q.note.isNotBlank())
        if(q.ordered){
            check(q.answer.reversed()!=q.answer)
            check(!q.isCorrect(q.answer.reversed()))
        }else{
            check(q.multi)
            check(q.isCorrect(q.answer.reversed()))
        }
    }
    check(grammar.all{it.options.size==9&&it.answer.length==5&&it.ordered})
    check(oge.all{it.options.size==5&&it.answer.length==3&&it.ordered})
    check(punctuation.all{it.answer.length>=2&&it.multi&&!it.ordered})
    // Equal sentence sets in different option ordering would count as duplicates.
    for(group in listOf(grammar,punctuation,oge))check(group.map{it.options.sorted()}.distinct().size==group.size)
    check(grammar.flatMap{it.options}.distinct().size>=160)
    println("Grammar corpus PASS: EGE8 ${grammar.size}, EGE21 ${punctuation.size}, OGE4 ${oge.size}, ${grammar.flatMap{it.options}.distinct().size} distinct grammar sentences; order and key checks passed.")
}
