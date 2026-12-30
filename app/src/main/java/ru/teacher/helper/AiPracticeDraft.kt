package ru.teacher.helper

/** Select existing exercises, preserving the original questions, keys and explanations. */
internal object AiPracticeDraft {
    data class Result(val text:String,val label:String="Проверенный банк приложения")
    private val boundary="(?:(?<![\\p{L}\\p{N}_])(?=[\\p{L}\\p{N}_])|(?<=[\\p{L}\\p{N}_])(?![\\p{L}\\p{N}_]))"
    private fun has(s:String,p:String)=Regex(p.replace("\\b",boundary),RegexOption.IGNORE_CASE).containsMatchIn(s)
    fun isCollectionRequest(question:String):Boolean{
        val q=question.lowercase().replace('ё','е')
        return !AiEssay.looksLikeRequest(question) && has(q,"\\b(состав[а-я]*|придум[а-я]*|созда[а-я]*|сгенер[а-я]*|дай|подбери|сдела[а-я]*)\\b") &&
            has(q,"(задач|задани|упражнени|вариант|вопрос|тест|слов[ао]?\\b|пример[а-я]*\\b)")
    }
    // Only clearly generic requests may fall back to a mixed exam bank. If the
    // topic is unrecognized, never disguise arbitrary questions as a match.
    private val genericWord=Regex("состав[а-я]*|придум[а-я]*|созда[а-я]*|сгенер[а-я]*|дай|подбери|сдела[а-я]*|мне|пожалуйста|[0-9]+|задач[а-я]*|задани[а-я]*|упражнени[а-я]*|вариант[а-я]*|вопрос[а-я]*|тест[а-я]*|егэ|огэ|тренировочн[а-я]*|пробн[а-я]*|учебн[а-я]*|полный|полное|полную|разн[а-я]*|тип[а-я]*|с|без|ответ[а-я]*|ключ[а-я]*|пояснени[а-я]*|решени[а-я]*|и|для|подготовк[а-я]*|по|русск[а-я]*|язык[а-я]*|коротк[а-я]*|кратк[а-я]*|объяснени[а-я]*|на|к|экзамен[а-я]*|один|одну|одно")
    private fun genericRequest(q:String)=q.split(Regex("[^\\p{L}\\p{N}]+")).filter{it.isNotBlank()}.all{genericWord.matches(it)}
    fun build(question:String):Result?{
        if(!isCollectionRequest(question))return null
        val q=question.lowercase().replace('ё','е')
        val quantity="(?<![0-9,.])([+−-]?[0-9]+(?:[,.][0-9]+)?)"
        val variants=Regex("$quantity\\s+вариант").find(q)?.groupValues?.get(1)
        if(variants!=null&&variants.toLongOrNull()!=1L)return Result("Здесь можно составить один вариант за запрос. Для нескольких вариантов воспользуйтесь конструктором учителя.")
        val count=Regex("$quantity\\s+(?:[а-я]+\\s+){0,2}?(?:задач|задани|вопрос|пример|упражнен|слов[ао]?(?![а-я]))").find(q)?.groupValues?.get(1)
        val asked=count?.toLongOrNull()
        if(count!=null&&(asked==null||asked<1L))return Result("Укажите положительное число заданий. За один запрос можно подобрать до 120.")
        val want=(asked?:5L).coerceAtMost(120L).toInt()
        val oge=has(q,"\\bогэ\\b")
        val ege=has(q,"\\bегэ\\b")
        if(oge&&ege)return Result("Выберите один экзамен: ОГЭ или ЕГЭ. Номера и форматы этих экзаменов различаются.")
        val exam=if(oge)ExamKind.OGE else ExamKind.EGE
        val numberMatches=Regex("(?:№\\s*|номер\\s+|задани[еяйю]\\s+)([+−-]?[0-9]+)").findAll(q).toList()
        // Numbered lists must repeat their marker. A bare range/list following
        // a marker is ambiguous; ask instead of silently choosing its first item.
        if(numberMatches.any{Regex("^\\s*(?:[,;.–—-]|и)\\s*[0-9]").containsMatchIn(q.substring(it.range.last+1))})
            return Result("Укажите каждый номер отдельно, например №4 и №5.")
        val requestedNumbers=numberMatches.map{it.groupValues[1].toIntOrNull()}
        val availableNumbers=ExamBank.topics(exam).map{it.number}.toSet()
        if(requestedNumbers.any{it==null||it !in availableNumbers})return Result("Укажите номер задания тестовой части ${exam.label}. Для письменных заданий есть отдельный раздел.")
        val themeIds=mutableListOf<String>()
        val nums=mutableListOf<Int>()
        if(requestedNumbers.isNotEmpty())nums+=requestedNumbers.filterNotNull() else{
            val afterC=has(q,"после\\s+ц\\b|\\bц\\s*[-–—:/]\\s*[иы]|и[ /]+ы[ /]+после ц")
            if(afterC)themeIds+="c-y-i"
            if(has(q,"пре\\s*[/–—-]\\s*при|пре\\s+и\\s+при|пре\\s+или\\s+при"))themeIds+="pre-pri"
            if(!afterC&&has(q,"\\b(?:ы\\s*(?:/|и|или)\\s*и|и\\s*(?:/|и|или)\\s*ы)\\b|взимат"))themeIds+="y-i"
            if(has(q,"\\bз\\s*(?:/|и|или)\\s*с\\b"))themeIds+="z-s"
            if(has(q,"\\bъ\\s*(?:/|и|или)\\s*ь\\b"))themeIds+="hard-soft"
            if(has(q,"\\bн\\s*(?:/|и|или)\\s*нн\\b|\\bнн\\s*(?:/|и|или)\\s*н\\b"))themeIds+="n-nn"
            if(has(q,"словарн[а-я]+\\s+слов"))themeIds+="dictionary"
            if(has(q,"исключени"))themeIds+="exceptions"
            if(has(q,"ударени|орфоэпи"))themeIds+="stress"
            if(has(q,"безударн|корн"))themeIds+="roots"
            if(has(q,"суффикс")&&"n-nn" !in themeIds)themeIds+="suffixes"
            if(has(q,"окончани|спряжен"))themeIds+="verbs"
            if(has(q,"пароним"))themeIds+="paronyms"
            if(has(q,"запят|пунктуаци|знаки препинан"))nums+=if(exam==ExamKind.OGE)listOf(4,5) else (16..21).toList()
            if(has(q,"пристав")&&themeIds.none{it in listOf("pre-pri","y-i","z-s","hard-soft")})nums+=if(exam==ExamKind.EGE)10 else 7
            if(has(q,"орфограф|правопис")&&themeIds.isEmpty())nums+=if(exam==ExamKind.EGE)(9..15).toList()else listOf(6,7)
            if(has(q,"форм[а-я]*\\s+слов"))nums+=if(exam==ExamKind.OGE)8 else 7
            if(has(q,"грамматическ[а-я]*\\s+основ")&&exam==ExamKind.OGE)nums+=2
            if(has(q,"лексик|значени[а-я]*\\s+слов"))nums+=if(exam==ExamKind.OGE)listOf(12)else listOf(2,25)
            if(has(q,"выразительн"))nums+=if(exam==ExamKind.OGE)11 else 22
        }
        val selection:List<ExamQuestion>
        val names:List<String>
        if(themeIds.isNotEmpty() || nums.isNotEmpty()){
            val groups=themeIds.distinct().map{StudyCorpus.pool(it,exam)}+nums.distinct().map{ExamBank.pool(exam,it)}
            val queues=groups.map{it.distinctBy{q->q.display()}.shuffled().toMutableList()}
            val used=mutableSetOf<String>();val out=mutableListOf<ExamQuestion>()
            while(out.size<want&&queues.any{it.isNotEmpty()}){
                for(queue in queues){
                    if(out.size>=want)break
                    while(queue.isNotEmpty()){
                        val task=queue.removeAt(queue.lastIndex)
                        if(used.add(task.display())){out+=task;break}
                    }
                }
            }
            selection=out
            val topics=StudyCorpus.topics("")
            names=themeIds.distinct().mapNotNull{key->topics.firstOrNull{it.id==key}?.title}+nums.distinct().mapNotNull{n->ExamBank.topics(exam).firstOrNull{it.number==n}?.title}
        }else if((oge||ege)&&has(q,"вариант|тест|задани|задач|упражнени|вопрос")&&genericRequest(q)){
            selection=if(asked==null)ExamBank.practice(exam,null,1,emptySet())else ExamBank.questions.filter{it.exam==exam}.distinctBy{it.display()}.shuffled().take(want)
            names=listOf("Разные типы ${exam.label}")
        }else return null
        if(selection.isEmpty())return null
        val title=names.joinToString(" / ").ifBlank{"Тренировка"}
        val (paper,key)=ExamBank.worksheet(exam,selection,title,includeNotes=true)
        return Result(buildString{
            appendLine("Подобрано ${selection.size} заданий из базы приложения.")
            if(asked!=null&&selection.size.toLong()<asked)appendLine("Показано ${selection.size} из запрошенных $asked. Повторы не добавлялись.")
            appendLine("Темы: $title.")
            append("\n").append(paper)
            if(!has(q,"без (ключ|ответ)"))append("\n\n").append(key)
            append("\n\nЭто авторские тренировочные задания, не официальный КИМ ФИПИ.")
        })
    }
}
