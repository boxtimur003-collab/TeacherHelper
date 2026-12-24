package ru.teacher.helper

import kotlin.random.Random

/** Reviewed word forms. Independent example sets; no third-party exercises reproduced. */
internal object ExamWordCorpus {
    private val vowel = "аеёиоуыэюя"
    val stress = """
        аэропОрты бАнты бОроду бухгАлтеров вероисповЕдание водопровОд газопровОд граждАнство дефИс диспансЕр докумЕнт досУг еретИк жалюзИ знАчимость Иконопись Иксы каталОг квартАл киломЕтр кОнусы корЫсть крАны кремЕнь лЕкторов лыжнЯ мЕстностей мусоропровОд намЕрение некролОг ненАвисть нЕнависть нЕдруг недУг нефтепровОд нОвости нОгтя Отзыв отзЫв Отрочество партЕр портфЕль пОручни придАное призЫв свЁкла сирОты срЕдства стАтуя столЯр тамОжня тОрты тУфля цемЕнт цепОчка шАрфы шофЁр экспЕрт
        бЕлая бЫстрый вЕрный вЕсел вклЮченный вЫгодный глУбже глухОнeмой дОбра добрА дОлгий дорогА зАвидно знАчимый красИвее красИвейший крАткий кУхонный ловкА мозаИчный оптОвый прозорлИвый слИвовый украИнский
        баловАть балУю баловАться брАлась взялА взялАсь включИть включИшь включИт влИться влилАсь ворвалАсь воспринЯть воспринялА воссоздалА вручИть вручИт гналА гналАсь добралАсь добралА довезлА дозвонИться дозвонИшься дозвонИтся дождалАсь допИть допилА дотрОнуться ждалА жилА закУпорить закУпорит занЯть занялА заперлА запломбировАть звонИть звонИшь звонИт исчЕрпать клАсть клЕить крАсться крАлась лгалА лилА лилАсь ловИть навралА надорвалАсь назвалАсь налилА нарвАть нарвалА начАть нАчал началА нАчали облегчИть облегчИт облилА обнялА обогналА ободралА ободрИть ободрИт ободрИться обострИть обострИт одолжИть одолжИт озлОбить оклЕить окружИть окружИт опломбировАть опломбировАл осведомИться освЕдомишься отозвалА отозвалАсь отдалА откУпорить откупОрка отперлА отравИть оторвалА Отрочество перезвонИть перезвонИт перелилА пЕрчить плодоносИть плодоносИт повторИть повторИт позвалА полилА положИть полОжишь полОть помирИться понЯть понялА послАть прибЫть прИбыл прИбыли прибылА принЯть прИнял прИняли принялА рвалА сверлИть сверлИт снялА создАл создалА сорвалА сосредотОчить спалА спрАвиться убралА углубИть углубИт укрепИть укрепИт чЕрпать щемИть щемИт
        балОванный вклЮченный довезЁнный загнУтый зАгнутый зАнятый заселЁнный кОрмящий кровоточАщий налИвший набелЁнный недОлитый нАчатый обогнАвший ободрЁнный обострЁнный отключЁнный определЁнный повторЁнный поделЁнный пОнятый прИнятый прожИвший приручЁнный снЯтая согнУтый углублЁнный укреплЁнный
        вОвремя дОверху дОнизу дОсуха дотемнА завИдно зАгодя  затЕмно красИво навЕрх надОлго ненадОлго нАвзничь начистО поневОле пополУдни подОлгу рАно слЕдует срОчно тОтчас чАсто
    """.trimIndent().split(Regex("\\s+"))
        // Remove ambiguous, variant, or incorrectly printed historical entries instead of certifying one norm.
        .filterNot { it in setOf("ненАвисть","добрА","дорогА","глухОнeмой","вклЮченный","загнУтый","кОрмящий","налИвший","недОлитый","навралА","затЕмно","пОручни","откупОрка","осведомИться","пЕрчить","брАлась","создАл","начистО","слЕдует","затЕмно","нЕнависть","бЕлая","бЫстрый","вЕрный","дОлгий","дОбра","дОбра","ловкА","красИво","прОзорливый","назвалАсь","прожИвший","пОнятый","пОрчни","Отзыв","отзЫв","вЕсел","пОтемна","нАвзничь","зАвидно","бЫстрый","согнУтый","сняtАя") }
        .filter { s -> s.count { it.isUpperCase() && it.lowercaseChar() in vowel } == 1 && s.count { it.lowercaseChar() in vowel } >= 2 && s.all { it.lowercaseChar() in 'а'..'я' || it.lowercaseChar()=='ё' } }
        .distinctBy { it.lowercase() }

    private fun wrong(s:String,index:Int):String {
        val choices=s.indices.filter{ s[it].isLowerCase() && s[it] in vowel && s[it]!='ё' }
        val lower=s.lowercase()
        val x=choices[index%choices.size]
        return lower.replaceRange(x,x+1, lower[x].uppercase())
    }
    fun stressQuestions():List<ExamQuestion> {
        val forms=stress.filter{ 'Ё' !in it && 'ё' !in it }
        require(forms.size>=100)
        return List(180){i->
            val source=List(5){j->forms[(i+j*37)%forms.size]}
            val mask=(i%29)+1 // varying number and position of correct forms
            val options=source.mapIndexed{j,s-> if(mask and (1 shl j)!=0) s else wrong(s,i+j) }
            val key=(1..5).filter{mask and (1 shl (it-1))!=0}.joinToString("")
            ExamQuestion("EGE-4-new-$i",ExamKind.EGE,4,
                "Укажите номера слов, в которых верно выделена ударная гласная.",options,key,
                "Нормативные формы: "+source.joinToString(", ")+".",multi=true)
        }
    }

    private fun uniqueRows(rows:List<TrainingQuestion>)=rows.distinctBy{it.prompt.lowercase()}
    private fun rowsFor(topic:String)=uniqueRows(TrainingBank.questions(topic))
    private data class GapOption(val words:List<TrainingQuestion>) {
        val text=words.joinToString(", "){it.prompt}
        val same=words.map{it.answer}.distinct().size==1
        val note=words.joinToString(", "){it.full}
    }

    /** Each complete option contains different words. The correct answer follows from explicit spellings. */
    fun prefixQuestions():List<ExamQuestion>{
        val classes=listOf("пре/при","з/с","ы/и","ъ/ь")
        return sameLetterQuestions(10,classes.flatMap(::rowsFor),"приставках или на границе приставки и корня",180)
    }
    fun sameLetterQuestions(n:Int,all:List<TrainingQuestion>,where:String,count:Int):List<ExamQuestion> {
        val grouped=uniqueRows(all).filter{it.answer.length==1}.groupBy{it.answer}
            .filterValues{it.size>=15}.values.toList()
        require(grouped.size>=2)
        return List(count){i->
            val used=mutableSetOf<String>()
            fun take(group:Int, seed:Int):TrainingQuestion {
                val g=grouped[group%grouped.size]
                return (g.indices.map{g[(seed+it)%g.size]}.first{used.add(it.prompt.lowercase())})
            }
            val mask=(i%29)+1
            val opts=(0..4).map{j ->
                val g=(i*3+j)%grouped.size
                val good=mask and(1 shl j)!=0
                val groups=if(n==10){if(good)listOf(g,g,g)else listOf(g,(g+1)%grouped.size,g)}else{if(good)listOf(g,g)else listOf(g,(g+1)%grouped.size)}
                GapOption(groups.mapIndexed{k,group->take(group,i*7+j*11+k*13+i/grouped[group].size*(j+1)*(k+1))})
            }
            val key=opts.indices.filter{opts[it].same}.joinToString(""){(it+1).toString()}
            check(key.isNotBlank())
            ExamQuestion("EGE-$n-new-$i",ExamKind.EGE,n,
                "Укажите ряды, во всех словах которых пропущена одна и та же буква ($where).",
                opts.map{it.text},key,"Правильное написание: "+opts.mapIndexed{j,o->"${j+1}) ${o.note}"}.joinToString("; ")+".",multi=true)
        }
    }

    // Some generated combinations use different independently authored collocations rather than re-orderings of identical words.
    fun nnQuestions():List<ExamQuestion>{
        val rows=rowsFor("н/нн").groupBy{it.answer}.getValue("нн")
        val singles=rowsFor("н/нн").groupBy{it.answer}.getValue("н")
        val phrases=nnPhrases.lines().filter{it.isNotBlank()}.map(::TrainingQuestion)
        val pools=listOf(phrases.filter{it.answer=="н"},phrases.filter{it.answer=="нн"})
        require(pools.all{it.size>=20})
        return List(180){i->
            val mask=(i%30)+1
            val used=mutableSetOf<String>()
            val selected=(0..4).map{j->
                val group=pools[if(mask and(1 shl j)!=0)1 else 0]
                (group.indices.map{group[(i*7+j*13+i/group.size*(j+1)+it)%group.size]}).first{used.add(it.id)}
            }
            val marked=selected.mapIndexed{j,q->q.encoded.replace("[${q.answer}]","(${j+1})")}
            val key=selected.indices.filter{selected[it].answer=="нн"}.joinToString(""){(it+1).toString()}
            ExamQuestion("EGE-15-new-$i",ExamKind.EGE,15,
                "Укажите все позиции, на месте которых пишется НН.\n\n"+marked.joinToString("; ")+".",emptyList(),key,
                "Правильно: "+selected.joinToString("; "){it.full}+".",multi=true)
        }
    }
    private val nnPhrases = """
        стекля[нн]ая ваза
        деревя[нн]ый мост
        оловя[нн]ая ложка
        картин[н]ая галерея
        време[нн]ый пропуск
        пламе[нн]ая речь
        име[нн]ой билет
        семе[нн]ой фонд
        соломе[нн]ая крыша
        торжестве[нн]ая церемония
        обществе[нн]ая организация
        искусстве[нн]ый водоём
        естестве[нн]ое освещение
        тума[нн]ая долина
        лимо[нн]ая цедра
        бараба[нн]ая дробь
        стари[нн]ый сундук
        це[нн]ый совет
        дли[нн]ая дорожка
        весе[нн]ий ручей
        осе[нн]ий лист
        исти[нн]ая причина
        безветре[нн]ая погода
        безымя[нн]ая речка
        маринова[нн]ые огурцы
        рисова[нн]ая открытка
        организова[нн]ая встреча
        построе[нн]ый дом
        прочита[нн]ый рассказ
        написа[нн]ое письмо
        купле[нн]ый билет
        выкраше[нн]ая скамейка
        жаре[нн]ый на масле картофель
        сушё[нн]ые на солнце грибы
        варё[нн]ые в молоке крупы
        околдова[нн]ый герой
        каме[нн]ая ограда
        стриже[нн]ая садовником трава
        плетё[нн]ая мастером корзина
        вяле[нн]ая на ветру рыба
        кожa[н]ый ремень
        серебря[н]ое кольцо
        ветре[н]ый день
        гуси[н]ое перо
        жаре[н]ый картофель
        ране[н]ый боец
        песча[н]ый берег
        льня[н]ая рубаха
        глиня[н]ая чашка
        земля[н]ой вал
        румя[н]ое лицо
        багря[н]ый закат
        ледя[н]ой ветер
        масля[н]ый фильтр
        соловьи[н]ая трель
        лебеди[н]ая песня
        звери[н]ый след
        кури[н]ый бульон
        орли[н]ое гнездо
        журавли[н]ый клин
        мыши[н]ая нора
        муравьи[н]ая тропа
        ржа[н]ой хлеб
        сушё[н]ые грибы
        варё[н]ый рис
        краше[н]ый пол
        некраше[н]ый забор
        кова[н]ый сундук
        плетё[н]ая корзина
        вяле[н]ая рыба
        печё[н]ые яблоки
        мочё[н]ые груши
        тушё[н]ые овощи
        стриже[н]ый газон
        солё[н]ые грибы
        ране[н]ый солдат
    """.trimIndent().replace("кожa","кожа").replace("картин[н]ая","карти[нн]ая")
}
