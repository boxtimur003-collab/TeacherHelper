package ru.teacher.helper

import java.io.File
import kotlin.random.Random

fun main(args:Array<String>){
    if(args.isNotEmpty()){
        val prepared=File(args.single()).inputStream().use{ExamSnapshot.read(it)}
        check(ExamBank.installPrepared(prepared));println("Prepared bank: ${prepared.size} entries")
    }
    val e=ExamTheory.lessons(ExamKind.EGE)
    val o=ExamTheory.lessons(ExamKind.OGE)
    check(e.map{it.topic.number}==(1..27).toList())
    check(o.map{it.topic.number}==(1..13).toList())
    check((e+o).all{it.guide.plan.isNotBlank()&&it.guide.example.isNotBlank()&&it.rules().size==it.guide.keys.size})
    val allLessons=e+o
    check(allLessons.all{it.detail.rules.size>=3&&it.detail.cautions.size>=2&&it.detail.examples.size>=2})
    check(allLessons.flatMap{it.detail.searchable()}.all{it.length>22})
    check(allLessons.map{it.detail}.toSet().size==40)
    check(ExamTheory.search(ExamKind.EGE,"№9 росток").single().detail.cautions.any{"Росток" in it})

    // A stressed -ывать/-ивать form with alternating о/а is not a valid root check.
    val rootCheck=ExamTheory.search(ExamKind.EGE,"№9 опаздывать")
    check(rootCheck.size==1){"Missing о/а root-check caution in EGE9: $rootCheck"}
    val rootDetail=rootCheck.single().detail
    check(rootDetail.cautions.any{listOf("безударное о", "несовершенного вида", "-ывать/-ивать", "корневое о сменилось на а", "опоздать", "по́здно", "опаздывать").all(it::contains)})
    check(rootDetail.examples.any{listOf("бросает", "бро́сить", "набрасывать").all(it::contains)})
    for(word in listOf("опаздывать", "набрасывать")){
        check(ExamTheory.search(ExamKind.EGE,"№9 $word").single().detail==rootDetail)
        for(number in listOf(6,7)){
            check(ExamTheory.search(ExamKind.OGE,"№$number $word").single().related.single{it.id==9}.detail==rootDetail)
        }
    }
    println("THEORY ROOT CHECK PASS: EGE9 and OGE6/7; invalid о/а imperfective checks and original positive contrasts")

    check(ExamTheory.search(ExamKind.EGE,"№10 взимать").single().detail.cautions.any{"взимать" in it})
    check(ExamTheory.search(ExamKind.EGE,"№15 стеклянный").single().topic.number==15)
    // Derived nouns normally retain N/NN of the source; specific derivational patterns do not.
    val nn=ExamTheory.search(ExamKind.EGE,"№15 сгущёнка")
    check(nn.size==1){"Missing derived noun Н/НН caution in EGE 15: $nn"}
    check(nn.single().detail.rules.any{listOf("существительные","воспитанность","путаница").all(it::contains)})
    check(nn.single().detail.cautions.any{listOf("сгущёнка","посланец","совершенство","одна Н").all(it::contains)})
    check(nn.single().detail.examples.any{listOf("воспитанный","воспитанность","сгущённое","сгущёнка").all(it::contains)})
    for(number in listOf(6,7)){
        for(word in listOf("сгущёнка","посланец","воспитанность","путаница")){
            check(ExamTheory.search(ExamKind.OGE,"№$number $word").single().related.single{it.id==15}.detail==nn.single().detail)
        }
    }
    println("THEORY DERIVED N/NN PASS: ordinary noun retention, derivational exceptions, original contrast, EGE15 and OGE6/7 search")
    // Distinguish the non-prefix Ъ cases and the loanword Ь before о.
    val signs=ExamTheory.search(ExamKind.EGE,"№10 изъян")
    check(signs.size==1){"Missing traditional Ъ spelling in EGE 10: $signs"}
    check(signs.single().detail.rules.any{listOf("двух-","трёх-","четырёх-","двухъярусный").all(it::contains)})
    check(signs.single().detail.cautions.any{listOf("изъян","субъект","объект").all(it::contains)})
    check(signs.single().detail.rules.any{"бульон" in it&&"перед о" in it})
    check(signs.single().detail.examples.any{"трёхъязычный" in it&&"вьюга" in it})
    for(number in listOf(6,7)){
        for(word in listOf("изъян","двухъярусный","объект","бульон")){
            check(ExamTheory.search(ExamKind.OGE,"№$number $word").single().related.single{it.id==10}.detail==signs.single().detail)
        }
    }
    println("THEORY SEPARATING SIGNS PASS: ЕГЭ10, ОГЭ6/7; compound and traditional Ъ, loanword Ь before о, original contrast")

    // The full lesson must not apply the infinitive rule to stressed personal endings or omit
    // the rarer I-conjugation exceptions (Gramota answers 308967, 328369, 324379).
    val conjugation=ExamTheory.search(ExamKind.EGE,"№12 зиждиться")
    check(conjugation.size==1){"Missing I-conjugation exception in EGE12: $conjugation"}
    val conjugationDetail=conjugation.single().detail
    check(conjugationDetail.rules.any{listOf("безударные", "брить", "стелить", "зиждиться", "зыбиться", "I спряжение").all(it::contains)})
    check(conjugationDetail.rules.any{listOf("гнать", "держать", "дышать", "слышать", "смотреть", "видеть", "ненавидеть", "зависеть", "терпеть", "обидеть", "вертеть").all(it::contains)})
    check(conjugationDetail.cautions.any{listOf("под ударением", "пьёшь (I спряжение)", "лети́шь (II спряжение)", "стелешь", "стелют").all(it::contains)})
    check(conjugationDetail.examples.any{listOf("зиждется", "зыблются", "незыблемый", "-ем-").all(it::contains)})
    for(word in listOf("зиждиться", "зыбиться", "незыблемый")){
        check(ExamTheory.search(ExamKind.EGE,"№12 $word").single().detail==conjugationDetail)
        for(number in listOf(6,7)){
            check(ExamTheory.search(ExamKind.OGE,"№$number $word").single().related.single{it.id==12}.detail==conjugationDetail)
        }
    }
    println("THEORY CONJUGATION PASS: EGE12 and OGE6/7; unstressed/stressed distinction, rare I exceptions and participle suffix contrast")


    // Academic rule: despite (preposition) and not looking (gerund) differ; the traditional
    // separate НЕ spellings must also be findable in the relevant EGE and mixed OGE lessons.
    val ne=ExamTheory.search(ExamKind.EGE,"№13 преминуть")
    check(ne.size==1){"Missing traditional НЕ exception in EGE 13: $ne"}
    check(ne.single().detail.cautions.any{listOf("не преминуть","не поздоровиться","не обессудьте","не терпится").all(it::contains)})
    val particle=ExamTheory.search(ExamKind.EGE,"№14 невзирая").single()
    check(particle.detail.rules.any{"несмотря на" in it&&"невзирая на" in it&&"слитно" in it})
    check(particle.detail.rules.none{"несмотря на — устойчивые раздельные сочетания" in it})
    check(particle.detail.examples.any{"Несмотря на сильный ветер" in it&&"не смотря на клавиатуру" in it&&"вопреки" in it&&"не глядя" in it})
    check(ne.single().detail.cautions.any{"несмотря на" in it&&"не смотря на" in it})
    for(number in listOf(6,7)){
        check(ExamTheory.search(ExamKind.OGE,"№$number преминуть").single().related.single{it.id==13}.detail==ne.single().detail)
        check(ExamTheory.search(ExamKind.OGE,"№$number невзирая").single().related.single{it.id==14}.detail==particle.detail)
    }
    println("THEORY НЕ/PREPOSITIONS PASS: distinction, traditional exceptions, original contrast, EGE13/14 and OGE6/7 search routes")
    val spp = ExamTheory.search(ExamKind.EGE,"№19").single().detail
    check(spp.rules.any{it.startsWith("Обычно придаточная")}) { "Missing СПП boundary qualification" }
    val sppCases = listOf(
        "усечена" to "Кто-то оставил зонт, но я не выяснил кто.",
        "противопоставлении" to "Начни не когда стемнеет, а утром.",
        "непосредственно" to "Теперь станет понятно и где поставить шкаф.",
        "однородный ряд" to "Я помогу на выходных или когда закончу проект."
    )
    for ((term, example) in sppCases) {
        check(spp.cautions.any{term in it})
        check(spp.examples.any{it.startsWith(example)})
        check(ExamTheory.search(ExamKind.EGE,"№19 $term").single().detail==spp)
        for (number in listOf(4,5)) {
            check(ExamTheory.search(ExamKind.OGE,"№$number $term").single().related.single{it.id==19}.detail==spp)
        }
    }
    check(spp.cautions.any{"логическом выделении" in it && "запятая возможна" in it})
    println("THEORY SPP PASS: four boundary exceptions and original examples, EGE19 / OGE4,5 search")
    check(ExamTheory.search(ExamKind.OGE,"№2 односоставные").single().detail.rules.any{"Односоставные" in it})
    check(ExamTheory.search(ExamKind.OGE,"№9 примыкание").single().topic.number==9)
    check(ExamTheory.search(ExamKind.OGE,"№7 взимать").single().related.any{it.id==10})
    check(ExamTheory.search(ExamKind.OGE,"№5 стыке союзов").single().related.any{it.id==20})
    check(o.filter{it.topic.number in 4..7}.map{it.related.size}==listOf(6,6,7,7))
    check((e+o.filter{it.topic.number !in 4..7}).all{it.related.isEmpty()})
    check(ExamTheory.search(ExamKind.EGE,"№15").single().topic.number==15)
    println("THEORY CONTENT PASS: ${allLessons.size} lessons, ${allLessons.sumOf{it.detail.rules.size}} rule paragraphs, ${allLessons.sumOf{it.detail.cautions.size}} exceptions/cautions, ${allLessons.sumOf{it.detail.examples.size}} explained examples")
    check(ExamTheory.search(ExamKind.OGE,"задание 27").isEmpty())
    check(ExamTheory.search(ExamKind.EGE,"приставки").any{it.topic.number==10})
    check(ExamTheory.search(ExamKind.OGE,"сочинение").any{it.topic.number==13})

    fun catalog(query:String,selected:String="EGE")=ExamTopicSearch.catalog(query,selected).map{(kind,t)->kind to t.number}
    fun checkEge10(query:String){
        check(catalog(query)==listOf(ExamKind.EGE to 10)){"Catalog: $query -> ${catalog(query)}"}
        check(ExamTheory.search(ExamKind.EGE,query).single().topic.number==10){"Theory: $query"}
        check(ExamTheory.search(ExamKind.OGE,query).isEmpty()){ "Mixed exam: $query" }
    }
    val exact=listOf("№5","№ 5","задание №5","5-е задание","номер 5","5.")
    exact.forEach{q->
        check(catalog(q)==listOf(ExamKind.OGE to 5,ExamKind.EGE to 5)){"Exact: $q -> ${catalog(q)}"}
        check(ExamTheory.search(ExamKind.OGE,q).single().topic.number==5)
        check(ExamTheory.search(ExamKind.EGE,q).single().topic.number==5)
    }
    val ege10=listOf("ЕГЭ № 10","ЕГЭ№10","задание №10 ЕГЭ","ЕГЭ задание № 10","EGE 10","ЕГЭ 10-е задание","ЕГЭ №10: приставки","ЕГЭ задание 10 приставки","ЕГЭ\u00a0№\u202f10", "ЕГЭ: №10", "ЕГЭ, задание №10", "№10, ЕГЭ", "ЕГЭ №10, приставки", "ЕГЭ: задание №10, приставки")
    ege10.forEach(::checkEge10)
    check(catalog("задание №10")==listOf(ExamKind.OGE to 10,ExamKind.EGE to 10))
    check(ExamTheory.search(ExamKind.EGE,"задание №10").single().topic.number==10)
    check(catalog("ОГЭ: №10")==listOf(ExamKind.OGE to 10))
    check(ExamTheory.search(ExamKind.OGE,"ОГЭ: №10").single().topic.number==10)
    check(ExamTheory.search(ExamKind.EGE,"ОГЭ: №10").isEmpty())
    check(catalog("ЕГЭ:").size==26&&catalog("ОГЭ,").size==11)
    check(listOf("ЕГЭ: №10", "№10, ЕГЭ", "ЕГЭ №10, приставки").none(ExamTopicSearch::allowStudy))
    check(catalog("ОГЭ №10")==listOf(ExamKind.OGE to 10))
    check(ExamTheory.search(ExamKind.OGE,"ОГЭ №10").single().topic.number==10)
    check(catalog("ОГЭ").size==11&&catalog("ЕГЭ").size==26)
    check(catalog("","OGE").size==11&&catalog("","EGE").size==26&&catalog("","STUDY").isEmpty())
    check(catalog("Н/НН").any{it==ExamKind.EGE to 15})
    check(catalog("ЕГЭ приставки")==listOf(ExamKind.EGE to 10))
    check(ExamTopicSearch.allowStudy("")&&ExamTopicSearch.allowStudy("Н/НН")&&ExamTopicSearch.allowStudy("приставки"))
    check(listOf("№5","задание №10","ЕГЭ приставки","№","№100").none(ExamTopicSearch::allowStudy))
    check(ExamTheory.search(ExamKind.EGE,"Н/НН").any{it.topic.number==15})
    val invalid=listOf("№100","№ 0","№ -5","5–7","№ 5, 6","5 10","ЕГЭ и ОГЭ №5","№10 несуществующая тема","№", "ЕГЭ: №5, 6", "ЕГЭ: 5–7", "ЕГЭ: -5", "ЕГЭ, ОГЭ №5", "ЕГЭ: №10, несуществующая тема", "№10, 11 ЕГЭ")
    invalid.forEach{q->
        check(catalog(q).isEmpty()){ "Unexpected catalog: $q -> ${catalog(q)}" }
        check(ExamTheory.search(ExamKind.EGE,q).isEmpty()){ "Unexpected EGE theory: $q" }
        check(ExamTheory.search(ExamKind.OGE,q).isEmpty()){ "Unexpected OGE theory: $q" }
    }
    check(catalog("ЕГЭ №27").isEmpty()) // Writing not in numeric practice chooser.
    check(ExamTheory.search(ExamKind.EGE,"ЕГЭ №27").single().topic.section=="Письменная часть")
    check(ExamTheory.search(ExamKind.OGE,"ОГЭ №1").single().topic.section=="Письменная часть")
    check(ExamTheory.search(ExamKind.OGE,"ОГЭ №13").single().topic.section=="Письменная часть")

    // Actual parent state and route reducer, exercised with the real theory catalog and bank.
    val explicit=TheoryNavigation().enter("EGE",ExamKind.EGE,"ОГЭ №10")
    check(explicit.mode=="OGE"&&explicit.query=="ОГЭ №10")
    check(ExamTheory.search(ExamKind.valueOf(explicit.mode),explicit.query).single().topic.number==10)
    val opened=explicit.toggle("OGE-10")
    check(opened.selectMode("OGE")==opened) // tapping the already selected tab must not erase search.
    check(opened.enter("EGE",ExamKind.EGE,"ОГЭ №10")==opened) // Back -> reopen unchanged chooser.
    val onOtherTab=opened.selectMode("EGE").editSearch("№15").toggle("EGE-15")
    check(onOtherTab.enter("EGE",ExamKind.EGE,"ОГЭ №10")==onOtherTab)
    check(onOtherTab.mode=="EGE"&&onOtherTab.query=="№15"&&onOtherTab.opened=="EGE-15")
    val newChooser=onOtherTab.enter("OGE",ExamKind.OGE,"ЕГЭ №23")
    check(newChooser.mode=="EGE"&&newChooser.query=="ЕГЭ №23"&&newChooser.opened.isEmpty())
    check(ExamTheory.search(ExamKind.EGE,newChooser.query).single().topic.number==23)
    val changedExam=onOtherTab.enter("OGE",ExamKind.OGE,"")
    check(changedExam.mode=="OGE"&&changedExam.query.isEmpty())
    val route=opened.practice(ExamKind.OGE,10)!!
    check(opened.practice(ExamKind.EGE,10)==null&&opened.practice(ExamKind.OGE,13)==null)
    check(route.kind==ExamKind.OGE&&route.number==10&&route.chooserQuery=="ОГЭ №10")
    check(catalog(route.chooserQuery,route.kind.name)==listOf(ExamKind.OGE to 10))
    val practice=ExamBank.practice(route.kind,route.number,10,emptySet(),Random(3))
    check(practice.size==10&&practice.all{it.exam==ExamKind.OGE&&it.number==10})
    // Reopen after practice: same exact chooser destination but previous theory lesson/search retained.
    check(route.next.enter(route.kind.name,route.kind,route.chooserQuery)==route.next)
    check(route.next.query==opened.query&&route.next.opened==opened.opened)
    val differentTheorySearch=TheoryNavigation().enter("EGE",ExamKind.EGE,"ЕГЭ №15")
        .selectMode("OGE").editSearch("грамматические").toggle("OGE-2")
    val differentRoute=differentTheorySearch.practice(ExamKind.OGE,2)!!
    check(catalog(differentRoute.chooserQuery)==listOf(ExamKind.OGE to 2))
    check(differentRoute.next.enter("OGE",ExamKind.OGE,differentRoute.chooserQuery).query=="грамматические")
    check(differentRoute.next.enter("OGE",ExamKind.OGE,"ОГЭ №3").query=="ОГЭ №3")
    val written=TheoryNavigation().enter("EGE",ExamKind.EGE,"ОГЭ №13")
    check(ExamTheory.search(ExamKind.OGE,written.query).single().topic.number==13&&written.practice(ExamKind.OGE,13)==null)
    val rules=opened.selectMode("rules").selectSection("PUNCTUATION").editSearch("запятая").toggle("participle")
    check(rules.practice(ExamKind.OGE,10)==null&&rules.enter("EGE",ExamKind.EGE,"ОГЭ №10")==rules)
    check(TheoryNavigation.restore(rules.saved())==rules)
    check(TheoryNavigation.restore(differentRoute.next.saved())==differentRoute.next)
    check(TheoryNavigation.restore(listOf("bad"))==null)
    println("THEORY NAVIGATION PASS: exact exam-qualified entry, same-tab search preservation, Back/reopen, intentional new chooser query, numeric practice routing, wrong-exam and writing rejection, save/restore")

    // Exercise the same numeric bank path as the theory card's practice callback.
    var pools=0
    for(kind in ExamKind.entries){
        for(topic in ExamBank.topics(kind)){
            val chosenQuery="${kind.label} задание №${topic.number}"
            check(catalog(chosenQuery)==listOf(kind to topic.number))
            check(ExamTheory.search(kind,chosenQuery).single().topic.number==topic.number)
            val pool=ExamBank.pool(kind,topic.number)
            check(pool.isNotEmpty())
            val first=ExamBank.practice(kind,topic.number,10,emptySet(),Random(100+topic.number))
            check(first.size==minOf(10,pool.size)&&first.all{it.exam==kind&&it.number==topic.number})
            check(first.map{it.id}.toSet().size==first.size&&first.all{ExamBank.find(it.id)==it})
            val seen=first.map{it.id}.toSet()
            val second=ExamBank.practice(kind,topic.number,10,seen,Random(200+topic.number))
            val fresh=pool.count{it.id !in seen}
            if(fresh>0)check(second.size==minOf(10,fresh)&&second.none{it.id in seen})
            check(second.all{it.exam==kind&&it.number==topic.number})
            pools++
        }
    }
    check(pools==37)
    println("Exam theory: 27 EGE / 13 OGE; exact search variants, wrong-exam and invalid-number filtering; 37 bank routes and no-repeat practice passed (${ExamBank.questions.size} exercises)")
}
