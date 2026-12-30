package ru.teacher.helper

/** Авторская теория к структуре учебного банка, не официальные КИМ ФИПИ. 2027: fipi.ru/ege/demoversii-specifikacii-kodifikatory и fipi.ru/oge/demoversii-specifikacii-kodifikatory. */
internal object ExamTheory {
    data class Guide(val plan:String,val example:String,val keys:List<String> = emptyList())
    data class Lesson(val topic:ExamTopic,val guide:Guide,val detail:ExamTheoryDetails.Detail,
        val related:List<ExamTheoryDetails.Subtopic>) {
        fun rules()=guide.keys.mapNotNull { key -> LanguageReference.entries.firstOrNull { it.key==key } }
    }
    private fun g(plan:String,example:String,vararg keys:String)=Guide(plan,example,keys.toList())
    private val ege=mapOf(
        1 to g("Определите, какую смысловую связь вводит пропуск: причину, следствие, противопоставление или уточнение. Подставьте средство связи и проверьте весь абзац.","Пошёл дождь, поэтому прогулку отложили: поэтому выражает следствие."),
        2 to g("Прочитайте предложение в контексте. Подставьте каждое предложенное словарное значение и проверьте, не меняется ли смысл.","Корень проблемы — причина, а не часть растения."),
        3 to g("Определите сферу общения, цель автора и языковые признаки. Сверьте каждое утверждение с конкретным фрагментом текста.","Инструкция с предписаниями отличается от рассказа с образными описаниями."),
        4 to g("Сверьте ударение именно в данной форме слова со словником. При нескольких нормативных вариантах учитывайте значение.","звонИт, каталОг, свЁкла.","stress","stressforms"),
        5 to g("Различайте близкие по звучанию слова по значению и совместимости. Подберите пароним, затем поставьте его в нужную грамматическую форму.","Эффективный способ даёт результат; эффектный наряд производит впечатление."),
        6 to g("Проверьте точность значения, сочетание слов и избыточность. При повторе смысла удалите лишнее слово без потери содержания.","Памятный сувенир: сувенир уже означает предмет на память."),
        7 to g("Проверьте падеж, число, род, формы числительных, степень сравнения и глагольные формы. Не полагайтесь только на звучание.","Пара носков, пять помидоров, более красивый."),
        8 to g("Найдите основу, зависимые слова и грамматическую связь. Проверьте согласование, управление, причастный/деепричастный оборот и однородные члены.","Подходя к дому, я увидел свет. Дополнительное действие выполняет тот же субъект."),
        9 to g("Разберите слово. Для проверяемой гласной найдите однокоренную форму с ударением; чередующиеся корни проверяйте по своему правилу, остальные — по словарю.","Вода — во́ды; растение — вырос (чередование).","roots","alternation","rootexceptions","roota","wordspell","yafterc","oesh"),
        10 to g("Установите границу приставки и корня. Проверьте З/С, значение ПРЕ/ПРИ, выбор Ы/И и разделительные знаки; исключения сверяйте по словарю.","Бесшумный перед глухой Ш; приехать — приближение.","zs","prepri","preprilog","yi","hardsoft","prefixconst","double"),
        11 to g("Определите часть речи и суффикс. Примените правило конкретного суффикса, учитывая значение и форму слова.","Замочек — замочка: гласная выпадает; ключик — ключика: сохраняется.","suffixnoun","suffixadjective","suffixverb"),
        12 to g("Восстановите инфинитив, определите спряжение и форму. Учитывайте исключения, суффиксы причастий и гласную основы.","Слышать — слышишь — слышащий.","endings","verbs","participlesuffix","partpast","tsha"),
        13 to g("Определите часть речи и контекст отрицания. Проверьте, возможно ли слово без НЕ, есть ли противопоставление или зависимое слово; одного синонима недостаточно.","Не высокий, а низкий забор; недуг.","ne","neparticles"),
        14 to g("Определите часть речи и значение сочетания. Проверьте, можно ли убрать или переставить частицу; сверяйте устойчивые написания.","Он тоже пришёл. Он сделал то же упражнение.","particles","hyphens"),
        15 to g("Определите часть речи, способ образования и форму. Для отглагольных слов проверьте вид, приставку, зависимые слова и исключения.","Жареная рыба; рыба, жаренная на масле.","nn","nnadj","nnverb","nnadv"),
        16 to g("Найдите основы и однородные члены. Проверьте одиночные/повторяющиеся союзы, а в сложном предложении — общий член.","Шёл снег и дождь. Солнце село, и стало прохладно.","homogeneous","compound","partial"),
        17 to g("Найдите оборот и слово, к которому он относится; проверьте положение, значение и обе границы.","Дом, построенный летом, готов; улыбаясь, он вошёл.","participle","gerund","address","clarify"),
        18 to g("Проверьте, вводное ли слово по значению, или оно является членом предложения. Отметьте границы вводной конструкции.","Наконец, обсудим проект. Он наконец пришёл.","intro","however","finally","nonintro"),
        19 to g("Выделите главную и придаточную части, границы придаточного и его союз (или союзное слово). Запятая может стоять перед всем сочетанием.","Я увидел дом, в котором росли цветы.","subordinate"),
        20 to g("Найдите все грамматические основы, определите типы связи и вложенные придаточные. На стыке союзов проверьте наличие соотносительного то.","Я знал, что, если он придёт, мы поговорим.","compound","subordinate","between","asyndetic"),
        21 to g("Назовите причину каждого выделенного знака и сравните правила, а не внешний вид предложений.","У него были мечты: путешествие, учёба. Двоеточие перед перечислением после обобщения.","generalizing","dash","asyndetic","directspeech"),
        22 to g("Различайте средства выразительности по функции: перенос значения, повтор, противопоставление, синтаксическое построение. Для каждого примера найдите конкретный признак.","Море смеялось — олицетворение; тихо, тихо — повтор."),
        23 to g("Для каждого утверждения найдите место в исходном тексте. Отбрасывайте выводы, которых текст не подтверждает.","Если герой вернулся вечером, утверждение «вернулся утром» неверно."),
        24 to g("Определите, описывает ли фрагмент признаки, передаёт события или обосновывает мысль. Учитывайте сочетание типов речи.","«Сначала он вошёл, потом сел» — повествование; «потому что» часто связывает доводы рассуждения."),
        25 to g("Проверьте лексическое значение слова или устойчивого сочетания в контексте. Сверьте заданный диапазон предложений.","Врасплох — неожиданно, без предварительной подготовки."),
        26 to g("Сопоставьте предложение с предыдущим и найдите формальное средство связи: местоимение, повтор, синоним, союз или другую языковую связь.","На столе лежала книга. Она была открыта: связь через местоимение."),
        27 to g("Сформулируйте позицию автора по заданной проблеме. Приведите и поясните два примера из текста, раскройте их связь, выразите и обоснуйте своё отношение. Проверяйте целостность и грамотность.","Если один герой проявляет заботу, а другой отвечает благодарностью, поясните, как эти эпизоды дополняют друг друга. Это схема комментария, не готовое сочинение.")
    )
    private val oge=mapOf(
        1 to g("При слушании выделите главную мысль и микротемы. Сожмите второстепенные подробности, сохранив смысловые связи и последовательность; затем проверьте текст.","Перечисление «яблоки, груши, сливы» можно обобщить как «фрукты», если подробности несущественны."),
        2 to g("Найдите подлежащее и сказуемое каждой части, учитывая составные и односоставные основы. Не включайте зависимые слова в основу автоматически.","Стало холодно — безличная основа; дети читали — двусоставная."),
        3 to g("Посчитайте грамматические основы и определите строение предложения. Найдите осложняющие конструкции и проверьте каждое утверждение.","Мы пришли и сели — одна основа с однородными сказуемыми; мы пришли, и свет зажёгся — две."),
        4 to g("Для каждого знака установите синтаксическую конструкцию. Сравните с тем правилом, которое предлагается в ответе.","Друзья, послушайте — запятая при обращении.","address","participle","gerund","intro","compound","subordinate","dash","asyndetic"),
        5 to g("Выделите основы, союзы, обращения, вводные конструкции и обороты. Проверьте каждую позицию, в том числе парные знаки.","Мы, уставшие после дороги, остановились.","homogeneous","compound","subordinate","intro","participle","gerund","address","between","clarify"),
        6 to g("Проверьте не только написание, но и правильность его объяснения: часть речи, морфему, применимость правила и исключения.","Цирк — И в корне после Ц, не исключение.","roots","alternation","yafterc","zs","prepri","yi","hardsoft","nn","ne","endings","wordspell"),
        7 to g("Разберите слово и определите, где пропуск. Подберите правило для корня, приставки, суффикса или окончания; неоднозначность снимайте контекстом.","Бе..шумный — С перед глухой Ш.","roots","rootexceptions","prepri","zs","yi","hardsoft","nn","suffixnoun","suffixadjective","suffixverb","endings","wordspell","ne"),
        8 to g("Определите требуемую грамматическую форму: число, падеж, род, степень сравнения или форму глагола. Проверьте норму по словарю.","Пара туфель, обеих сестёр."),
        9 to g("Найдите главное и зависимое слово, определите тип связи. При преобразовании сохраните исходный смысл.","Каменная стена (согласование) — стена из камня (управление)."),
        10 to g("Проверьте утверждение по исходному тексту: найдите подтверждающий фрагмент, проверьте персонажа, событие и оценку автора.","Если герой отказался от поездки, нельзя утверждать, что он поехал."),
        11 to g("Распознайте средство выразительности по его языковому признаку, а не по общему впечатлению.","«Как стрела» — сравнение; «ветер шептал» — олицетворение."),
        12 to g("Найдите значение слова по контексту, требуемый синоним, фразеологизм или другое лексическое явление. Проверьте указанные предложения.","Рука об руку — вместе, согласованно."),
        13 to g("Ответьте на выбранный вопрос связным рассуждением. Сформулируйте тезис, приведите требуемые примеры из текста и поясните, как они подтверждают мысль, затем сделайте вывод. Сверьте вариант 13.1/13.2/13.3 с критериями.","Не просто перескажите поступок героя: объясните, какую черту героя показывает этот поступок. В 2027 пояснение приведённых примеров обязательно.")
    )
    fun lessons(exam:ExamKind):List<Lesson> {
        val topics=ExamBank.topics(exam) + if(exam==ExamKind.EGE)
            listOf(ExamTopic(27,"Сочинение по тексту","Письменная часть"))
        else listOf(ExamTopic(1,"Сжатое изложение","Письменная часть"),ExamTopic(13,"Сочинение-рассуждение","Письменная часть"))
        val guides=if(exam==ExamKind.EGE)ege else oge
        return topics.sortedBy{it.number}.mapNotNull { topic -> guides[topic.number]?.let{Lesson(topic,it,ExamTheoryDetails[exam,topic.number],ExamTheoryDetails.related(exam,topic.number))} }
    }
    fun search(exam:ExamKind,query:String):List<Lesson> {
        val request=ExamTopicSearch.parse(query)
        return lessons(exam).filter{lesson->
            request.matches(exam,lesson.topic,listOf(lesson.guide.plan,lesson.guide.example)+lesson.rules().map{it.title}+lesson.detail.searchable()+
                lesson.related.flatMap { listOf(it.title)+it.detail.searchable() })
        }
    }
}


/** Shared search for the exam chooser and theory. Task numbers are identifiers, not substrings. */
internal object ExamTopicSearch {
    private fun normalize(text:String)=text.lowercase().replace('ё','е')
        .replace('\u00a0',' ').replace('\u202f',' ').trim()
    private val examMarker=Regex("(?<![\\p{L}])(егэ|огэ|ege|oge)(?![\\p{L}])")
    private val numbered=Regex("^(?:(?:задани[ея]|номер)\\s*)?№?\\s*(\\d+)(?:[-–—](?:е|ое|й|ый))?(?:\\s+задани[ея])?(?:(?:\\s*[:.,]\\s*|\\s+)(\\p{L}.*))?[.!?,]?$")
    private val numberLike=Regex("^(?:(?:задани[ея]|номер)\\s*)?№?\\s*[-+]?\\d")
    private val word=Regex("[\\p{L}\\p{N}]+")

    data class Request(val exam:ExamKind?,val number:Int?,val words:List<String>,val valid:Boolean=true) {
        fun matches(kind:ExamKind,topic:ExamTopic,additional:List<String> = emptyList()):Boolean {
            if(!valid || exam!=null&&exam!=kind || number!=null&&number!=topic.number)return false
            val index=normalize((listOf(topic.title,topic.section)+additional).joinToString(" "))
            return words.all{it in index}
        }
    }

    fun parse(query:String):Request {
        val normalized=normalize(query)
        if(normalized.isEmpty())return Request(null,null,emptyList())
        val exams=examMarker.findAll(normalized).map{
            if(it.value=="огэ"||it.value=="oge")ExamKind.OGE else ExamKind.EGE
        }.toSet()
        if(exams.size>1)return Request(null,null,emptyList(),false)
        val exam=exams.singleOrNull()
        val withoutExam=examMarker.replace(normalized," ").replace(Regex("\\s+")," ").trim()
        // A qualifier may be separated from an exact task query by a colon or comma.
        // Keep signs, number ranges and interior separators intact so ambiguous numbers stay invalid.
        val q=if(exam!=null)withoutExam.trim(' ',':',',') else withoutExam
        if(q.isEmpty())return Request(exam,null,emptyList(),exam!=null)
        fun words(text:String)=word.findAll(text).map{it.value}.toList()
        val match=numbered.matchEntire(q)
        if(match!=null){
            val number=match.groupValues[1].toIntOrNull()?.takeIf{it in 1..27}
            return Request(exam,number,words(match.groupValues[2]),number!=null)
        }
        if(q.startsWith('№')||numberLike.containsMatchIn(q))return Request(exam,null,emptyList(),false)
        val terms=words(q)
        return Request(exam,null,terms,terms.isNotEmpty())
    }

    /** A numbered or exam-qualified query belongs to the exam catalog, not the broad thematic bank. */
    fun allowStudy(query:String):Boolean {
        val request=parse(query)
        return request.valid&&request.exam==null&&request.number==null
    }

    fun catalog(query:String,selectedCatalog:String):List<Pair<ExamKind,ExamTopic>> {
        val request=parse(query)
        val kinds=if(query.isNotBlank())ExamKind.entries.toList() else ExamKind.entries.filter{it.name==selectedCatalog}
        return kinds.flatMap{kind->ExamBank.topics(kind).filter{request.matches(kind,it)}.map{kind to it}}
    }
}


/** Parent-owned navigation state, independent of the question bank's content and active attempts. */
internal data class TheoryNavigation(
    val mode:String=ExamKind.EGE.name,
    val query:String="",
    val section:String="all",
    val opened:String="",
    val anchorCatalog:String="",
    val anchorQuery:String=""
){
    /** Returning to an unchanged chooser retains the previous theory state.
     * A new intentional chooser query or exam selection becomes the new entry context. */
    fun enter(catalog:String,exam:ExamKind,search:String):TheoryNavigation {
        val phrase=search.take(100)
        if(anchorCatalog==catalog&&anchorQuery==phrase)return this
        val request=ExamTopicSearch.parse(phrase)
        val chosen=request.exam?.takeIf{request.valid} ?: ExamKind.entries.firstOrNull{it.name==catalog} ?: exam
        return TheoryNavigation(chosen.name,phrase,anchorCatalog=catalog,anchorQuery=phrase)
    }
    fun selectMode(value:String):TheoryNavigation =
        if(value==mode||value !in setOf("EGE","OGE","rules"))this else copy(mode=value,query="",opened="")
    fun editSearch(value:String):TheoryNavigation =
        if(value.take(100)==query)this else copy(query=value.take(100),opened="")
    fun selectSection(value:String):TheoryNavigation =
        if(value==section||value !in setOf("all","SPELLING","PUNCTUATION"))this else copy(section=value,opened="")
    fun toggle(key:String):TheoryNavigation=copy(opened=if(opened==key)"" else key)

    data class Practice(val kind:ExamKind,val number:Int,val chooserQuery:String,val next:TheoryNavigation)
    fun practice(kind:ExamKind,number:Int):Practice? {
        // Written tasks are accessible in full variants, not from numeric practice.
        if(mode!=kind.name||ExamBank.topics(kind).none{it.number==number})return null
        val target="${kind.label} №$number"
        return Practice(kind,number,target,copy(anchorCatalog=kind.name,anchorQuery=target))
    }
    fun saved():List<String> = listOf(mode,query,section,opened,anchorCatalog,anchorQuery)
    companion object {
        fun restore(saved:List<String>):TheoryNavigation? {
            if(saved.size!=6||saved[0] !in setOf("EGE","OGE","rules")||
                saved[2] !in setOf("all","SPELLING","PUNCTUATION")||
                saved[4] !in setOf("","EGE","OGE","STUDY")||
                saved[1].length>100||saved[5].length>100)return null
            return TheoryNavigation(saved[0],saved[1],saved[2],saved[3],saved[4],saved[5])
        }
    }
}
