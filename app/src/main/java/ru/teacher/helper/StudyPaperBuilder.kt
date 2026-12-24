package ru.teacher.helper

/** The teacher chooses quantities, and the bank supplies original stored exercises. */
internal object StudyPaperBuilder {
    fun build(counts:Map<String,Int>,copies:Int):List<List<ExamQuestion>>{
        require(copies in 1..30 && counts.isNotEmpty() && counts.values.sum() in 1..120)
        require(counts.values.all{it>0})
        val pools=counts.mapValues{(id,n)->
            ExamBank.studyPool(id).distinctBy{it.display()}.also{require(it.size>=n){"Не хватает заданий в выбранной теме."}}
        }
        val remaining=pools.mapValues{(_,pool)->pool.shuffled().toMutableList()}
        return List(copies){
            val used=hashSetOf<String>()
            buildList{
                for((id,n)in counts){
                    val all=pools.getValue(id)
                    val available=remaining.getValue(id)
                    repeat(n){
                        var index=available.indexOfFirst{it.display() !in used}
                        if(index==-1){available.clear();available.addAll(all.shuffled());index=available.indexOfFirst{it.display() !in used}}
                        require(index>=0){"Недостаточно разных заданий; уменьшите количество в пересекающихся темах."}
                        val q=available.removeAt(index)
                        used+=q.display()
                        add(q)
                    }
                }
            }
        }
    }
}
