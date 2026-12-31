package ru.teacher.helper

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.delay
import android.speech.tts.TextToSpeech
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val SheetShape = RoundedCornerShape(14.dp)

@Composable
private fun ExamTop(title: String, subtitle: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        IconButton(onClick=onBack, modifier=Modifier.size(48.dp).semantics{contentDescription="Назад"}) {TeacherIcon(-1)}
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.onBackground)
            if(subtitle.isNotBlank())Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExamSwitcher(exam: ExamKind, onChange: (ExamKind) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ExamKind.entries.forEach { e ->
            val selected = e == exam
            Card(
                onClick = { onChange(e) },
                shape = SheetShape,
                modifier = Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(e.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(e.grades, style = MaterialTheme.typography.bodySmall)
                    if (selected) Text("Выбрано", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
}

@Composable
private fun ExamTopicRow(topic: ExamTopic, count: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Text("${topic.number}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(topic.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(count, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun readSeen(context: Context, exam: ExamKind): Set<String> =
    context.getSharedPreferences("exam_progress_v1", Context.MODE_PRIVATE).getStringSet(exam.name, emptySet()).orEmpty().toSet()

private fun writeSeen(context: Context, exam: ExamKind, studyId:String, questions: List<ExamQuestion>) {
    if(questions.isEmpty())return
    val prefs=context.getSharedPreferences("exam_progress_v1",Context.MODE_PRIVATE)
    val key=if(studyId.isBlank())exam.name else "study"
    ExamProgress.recordCompleted(exam,studyId,questions,
        read={prefs.getStringSet(key,emptySet()).orEmpty().toSet()},
        publish={prefs.edit().putStringSet(key,it).apply()})
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExamPracticeScreen(
    onBack: () -> Unit, onLegacy: () -> Unit = {},
    incomingAssignment: String? = null, onAssignmentConsumed: () -> Unit = {},
    onSession: (Boolean) -> Unit = {}, onOpenAi: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var examName by rememberSaveable { mutableStateOf(ExamKind.EGE.name) }
    val exam = ExamKind.valueOf(examName)
    var catalog by rememberSaveable { mutableStateOf("EGE") }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("") }
    var questionIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var studyId by rememberSaveable { mutableStateOf("") }
    var studyTitle by rememberSaveable { mutableStateOf("") }
    var isVariant by rememberSaveable { mutableStateOf(false) }
    var timed by rememberSaveable { mutableStateOf(false) }
    var sessionId by rememberSaveable { mutableIntStateOf(0) }
    var endElapsed by rememberSaveable { mutableStateOf(0L) }
    var endWall by rememberSaveable { mutableStateOf(0L) }
    var revision by rememberSaveable { mutableIntStateOf(0) }
    var leave by remember { mutableStateOf(false) }
    var complete by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var bankReady by remember { mutableStateOf(false) }
    var loadingSession by remember { mutableStateOf(false) }
    var prepError by remember { mutableStateOf("") }
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var link by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<ExamKind,List<ExamQuestion>>?>(null) }
    var imported by rememberSaveable { mutableStateOf(false) }
    var cloudId by rememberSaveable { mutableStateOf("") }
    var cloudExplain by rememberSaveable { mutableStateOf(false) }
    var pendingCloud by remember { mutableStateOf<CloudHomework?>(null) }
    var theoryOpen by rememberSaveable{mutableStateOf(false)}
    var theoryState by rememberSaveable(stateSaver=listSaver<TheoryNavigation,String>(
        save={it.saved()},restore={TheoryNavigation.restore(it)}
    )){mutableStateOf(TheoryNavigation())}
    var selfBuilder by rememberSaveable{mutableStateOf(false)}
    var inboxOpen by rememberSaveable{mutableStateOf(false)}
    var receivedFeedback by remember{mutableStateOf<String?>(null)}
    var selectedQuestions by remember { mutableStateOf<List<ExamQuestion>>(emptyList()) }
    var studyList by remember { mutableStateOf<List<StudyTopic>>(emptyList()) }
    var studyLoading by remember { mutableStateOf(false) }
    val seenOge = remember(revision) { readSeen(context, ExamKind.OGE) }
    val seenEge = remember(revision) { readSeen(context, ExamKind.EGE) }
    val seenStudy = remember(revision) { context.getSharedPreferences("exam_progress_v1",Context.MODE_PRIVATE).getStringSet("study", emptySet()).orEmpty().toSet() }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ExamAssets.prepare(context.applicationContext)
            ExamBank.questions.size
            ExamBank.pool(ExamKind.EGE, 4)
            ExamBank.questions.firstOrNull()?.let { ExamBank.find(it.id) }
        }
        bankReady = true
    }
    LaunchedEffect(bankReady, questionIds) {
        if (!bankReady) return@LaunchedEffect
        if(questionIds.isEmpty()) { selectedQuestions=emptyList(); return@LaunchedEffect }
        if(selectedQuestions.map { it.id } == questionIds) return@LaunchedEffect
        val restored=withContext(Dispatchers.Default) { questionIds.mapNotNull(ExamBank::find) }
        if(restored.size != questionIds.size) {
            questionIds=arrayListOf();selectedQuestions=emptyList()
            prepError="Не удалось восстановить задания. Откройте новую тренировку."
        }else selectedQuestions=restored
    }
    LaunchedEffect(bankReady, query, catalog) {
        if(!bankReady) return@LaunchedEffect
        if((query.isNotBlank() || catalog=="STUDY")&&ExamTopicSearch.allowStudy(query)) {
            studyLoading=true;studyList=emptyList()
            studyList=withContext(Dispatchers.Default){ ExamBank.studyTopics(query) }
            studyLoading=false
        }else{studyList=emptyList();studyLoading=false}
    }
    LaunchedEffect(incomingAssignment) {
        if(incomingAssignment!=null) {
            link=incomingAssignment.take(6000); importOpen=true;onAssignmentConsumed()
        }
    }

    fun beginResolved(kind:ExamKind, questions:List<ExamQuestion>, variant:Boolean, clock:Boolean, shared:Boolean=false, topicId:String="", topicTitle:String="", cloud:CloudHomework?=null) {
        if(questions.isEmpty()) { prepError="В этой теме пока нет заданий.";return }
        examName=kind.name;studyId=topicId;studyTitle=topicTitle
        selectedQuestions=questions;questionIds=ArrayList(questions.map{it.id})
        isVariant=variant;timed=clock;imported=shared;cloudId=cloud?.id.orEmpty();cloudExplain=cloud?.explain==true
        val duration=ExamClock.durationMillis(kind)
        endElapsed=if(clock) android.os.SystemClock.elapsedRealtime()+duration else 0L
        endWall=if(clock) System.currentTimeMillis()+duration else 0L
        reviewing=false;complete=false;selected="";sessionId++
        leave=false;prepError=""
    }
    fun begin(kind:ExamKind, number:Int?, size:Int, clock:Boolean=false) {
        if(loadingSession)return
        prepError="";loadingSession=true
        scope.launch {
            val result=withContext(Dispatchers.Default){ runCatching {
                val questions=ExamBank.practice(kind,number,size,if(kind==ExamKind.OGE)seenOge else seenEge)
                if(number==null)ExamBank.writingTasks(kind,questions)
                questions
            } }
            result.onSuccess{ beginResolved(kind,it,number==null,clock) }
                .onFailure{prepError="Не удалось открыть задания. Попробуйте ещё раз."}
            loadingSession=false
        }
    }
    fun beginStudy(id:String,title:String,size:Int) {
        if(loadingSession)return
        prepError="";loadingSession=true
        scope.launch {
            val result=withContext(Dispatchers.Default){ runCatching { ExamBank.studyPractice(id,size,seenStudy) } }
            result.onSuccess{beginResolved(ExamKind.EGE,it,false,false,topicId=id,topicTitle=title)}
                .onFailure{prepError="Не удалось открыть тему. Попробуйте ещё раз."}
            loadingSession=false
        }
    }
    fun parseLink() {
        if(loadingSession || link.isBlank()) return
        loadingSession=true;prepError="";pendingCloud=null
        val input=link.trim()
        scope.launch {
            val result=runCatching {
                val cloud=CloudAssignments.idFromLink(input)?.let{CloudAssignments.read(it)}
                if(cloud!=null&&cloud.status!="new"){
                    receivedFeedback=if(cloud.status=="reviewed")cloud.feedback else "Работа уже отправлена. Учитель ещё не завершил проверку."
                    importOpen=false
                    null
                }else {
                    val decoded=withContext(Dispatchers.Default){AssignmentLink.decode(cloud?.link?:input,ExamBank::find)}
                    pendingCloud=cloud;decoded
                }
            }
            result.onSuccess{if(it!=null){pending=it;importOpen=false}}
                .onFailure{prepError=if(CloudAssignments.idFromLink(input)!=null)CloudAssignments.message(it)
                    else it.localizedMessage?.takeIf{msg->msg.contains("ссылк",true)||msg.contains("задани",true)} ?: "Не удалось открыть ссылку TeacherHelper. Проверьте её целиком."}
            loadingSession=false
        }
    }
    fun openExternal(url:String){runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)))}}
    fun returnToChoose() {
        questionIds=arrayListOf();selectedQuestions=emptyList();selected="";complete=false;leave=false
        studyId="";studyTitle="";imported=false;timed=false;cloudId="";cloudExplain=false;revision++
    }
    LaunchedEffect(questionIds.isNotEmpty()) {onSession(questionIds.isNotEmpty())}
    DisposableEffect(Unit){onDispose{onSession(false)}}
    BackHandler(enabled=questionIds.isNotEmpty()||selected.isNotBlank()) {
        if(questionIds.isNotEmpty()&&!complete)leave=true else returnToChoose()
    }

    val noActiveAttempt=questionIds.isEmpty()&&selectedQuestions.isEmpty()
    LaunchedEffect(theoryOpen,noActiveAttempt){if(theoryOpen&&!noActiveAttempt)theoryOpen=false}
    if(theoryOpen&&noActiveAttempt){
        TheoryScreen(theoryState,{theoryState=it},canPractice=bankReady&&!loadingSession&&noActiveAttempt,onBack={theoryOpen=false},onPractice={kind,number->
            // Theory and chooser share an exact numeric destination but retain their own search states.
            val target=theoryState.practice(kind,number)
            if(target!=null&&bankReady&&!loadingSession&&questionIds.isEmpty()&&selectedQuestions.isEmpty()){
                theoryState=target.next;theoryOpen=false;catalog=target.kind.name;query=target.chooserQuery
                begin(target.kind,target.number,10)
            }
        });return
    }
    if(selfBuilder){
        ExamBuilderScreen(onBack={selfBuilder=false},personal=true,onPractice={kind,paper->
            selfBuilder=false;beginResolved(kind,paper,true,false)
        });return
    }
    if(inboxOpen){
        HomeworkInbox(false,onBack={inboxOpen=false},onOpen={work->
            link=CloudAssignments.url(work.id);inboxOpen=false;importOpen=true;parseLink()
        });return
    }
    receivedFeedback?.let{feedback->AlertDialog(onDismissRequest={receivedFeedback=null},title={Text("Моя работа")},text={Text(feedback)},
        confirmButton={TextButton(onClick={receivedFeedback=null}){Text("Закрыть")}})}
    if(importOpen) AlertDialog(
        onDismissRequest={if(!loadingSession){importOpen=false;prepError=""}},
        title={Text("Открыть работу по ссылке")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Вставьте ссылку, присланную учителем. Обычные ссылки работают офлайн. Для личного задания войдите через назначенный Google-аккаунт и подключитесь к интернету.")
            OutlinedTextField(link,{link=it.take(6000);prepError=""},modifier=Modifier.fillMaxWidth(),label={Text("Ссылка TeacherHelper")}, minLines=2,maxLines=4,
                enabled=!loadingSession)
            if(prepError.isNotBlank())Text(prepError,color=MaterialTheme.colorScheme.error)
            if(loadingSession)LinearProgressIndicator(Modifier.fillMaxWidth())
        }},
        confirmButton={TextButton(onClick=::parseLink,enabled=link.isNotBlank()&&!loadingSession&&bankReady){Text("Проверить ссылку")}},
        dismissButton={TextButton(onClick={importOpen=false;prepError=""},enabled=!loadingSession){Text("Отмена")}}
    )
    pending?.let{ (kind,questions)->
        AlertDialog(onDismissRequest={pending=null;pendingCloud=null},title={Text(pendingCloud?.title?:"Работа учителя")},
            text={Text(kind.label+" · "+questions.size+" заданий. "+(if(pendingCloud!=null)"Ответы отправляются учителю. "+(if(pendingCloud?.explain==true)"Нужно объяснить каждый непустой ответ. " else "") else "Ответы проверяются после завершения. ")+
                if(questionIds.isNotEmpty()&&!complete)"Текущая попытка будет закрыта." else "Открыть полученную работу?")},
            confirmButton={TextButton(onClick={val cloud=pendingCloud;pending=null;pendingCloud=null;link="";beginResolved(kind,questions,true,false,true,cloud=cloud)}){Text("Начать")}},
            dismissButton={TextButton(onClick={pending=null;pendingCloud=null}){Text("Отмена")}})
    }
    if(leave)AlertDialog(onDismissRequest={leave=false},title={Text(if(timed)"Прервать экзамен?" else "Выйти из тренировки?")},
        text={Text("Текущие ответы не будут сохранены.")},
        confirmButton={TextButton(onClick=::returnToChoose){Text("Выйти")}},
        dismissButton={TextButton(onClick={leave=false}){Text("Продолжить")}})

    if(!bankReady || questionIds.isNotEmpty()&&selectedQuestions.map{it.id}!=questionIds){
        Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            ExamTop("Подготовка","Загружаем задания",onBack)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        return
    }

    if(selectedQuestions.isNotEmpty()){
        key(sessionId){
            PracticeSession(selectedQuestions,isVariant,timed,endElapsed,endWall,studyTitle,imported,cloudId,cloudExplain,
                onBack={if(complete)returnToChoose()else leave=true},
                onFinish={answered->if(!complete){
                    if(!reviewing){
                        // apply() publishes preferences in memory now and writes disk asynchronously.
                        // Do this before marking completion; a screen-scoped job could be cancelled
                        // on Back/tab navigation and silently lose all completed answers.
                        writeSeen(context,exam,studyId,answered)
                        revision++
                    }
                    complete=true;leave=false
                }},
                onRetry={retry->reviewing=true;complete=false;timed=false;isVariant=false;imported=false;selectedQuestions=retry
                    questionIds=ArrayList(retry.map{it.id});sessionId++;revision++},onOpenAi=onOpenAi)
        }
        return
    }

    val colors=MaterialTheme.colorScheme
    val searching=query.isNotBlank()
    val exams=remember(query,catalog){ExamTopicSearch.catalog(query,catalog)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
        item{ ExamTop("Подготовка","Русский язык",onBack) }
        if(loadingSession)item{Text("Подбираем задания…",style=MaterialTheme.typography.bodySmall);LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(prepError.isNotBlank()&&!importOpen)item{Text(prepError,color=colors.error)}
        item{
            OutlinedTextField(query,{query=it;selected=""},modifier=Modifier.fillMaxWidth(),singleLine=true,
                label={Text("Поиск по всем темам")},placeholder={Text("Ударения, Н/НН, № 5")},
                trailingIcon=if(query.isNotBlank()){{TextButton(onClick={query="";selected=""}){Text("×")}}}else null)
        }
        item{
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("OGE" to "ОГЭ","EGE" to "ЕГЭ","STUDY" to "Темы").forEach{(id,title)->
                    FilterChip(selected=!searching&&catalog==id,onClick={catalog=id;query="";selected="";if(id!="STUDY")examName=id},
                        label={Text(title,maxLines=1)},modifier=Modifier.weight(1f))
                }
            }
        }
        item{
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilledTonalButton(onClick={if(!loadingSession&&questionIds.isEmpty()&&selectedQuestions.isEmpty()){theoryState=theoryState.enter(catalog,exam,query);theoryOpen=true}},enabled=!loadingSession&&noActiveAttempt,modifier=Modifier.weight(1f)){Text("Теория")}
                FilledTonalButton(onClick={selfBuilder=true},modifier=Modifier.weight(1f)){Text("Свой вариант")}
            }
            OutlinedButton(onClick={inboxOpen=true},modifier=Modifier.fillMaxWidth()){Text("Мои задания от учителя")}
        }
        item{ OutlinedButton(onClick={link="";prepError="";importOpen=true},modifier=Modifier.fillMaxWidth(),enabled=!loadingSession){Text("Открыть работу по ссылке")} }
        if(!searching&&catalog!="STUDY"){
            val kind=ExamKind.valueOf(catalog)
            val count=ExamBank.topics(kind).size
            item{
                OutlinedCard(modifier=Modifier.fillMaxWidth(),shape=SheetShape,colors=CardDefaults.outlinedCardColors(containerColor=colors.surface)){
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text("Вариант целиком",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold,color=colors.onSurface)
                        Text(kind.label+" · $count заданий тестовой части",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                        Button(onClick={begin(kind,null,1)}, modifier=Modifier.fillMaxWidth(),enabled=!loadingSession){Text("Тренировка без таймера")}
                        FilledTonalButton(onClick={begin(kind,null,1,true)},modifier=Modifier.fillMaxWidth(),enabled=!loadingSession){
                            Text("Экзамен · "+(ExamClock.durationMillis(kind)/60_000)+" мин")
                        }
                        Text("Ответы после завершения · бланк и отметки",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                    }
                }
                Text("Авторские задания по структуре экзамена. Письменная часть проверяется отдельно.",
                    modifier=Modifier.padding(top=6.dp),style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            item{
                val seen=if(kind==ExamKind.OGE)seenOge else seenEge
                val total=remember(kind){ExamBank.questions.count{it.exam==kind}}
                val shown=remember(kind,revision){ExamBank.questions.count{it.exam==kind&&it.id in seen}}
                Text("Новых в текущем круге: "+(total-shown).coerceAtLeast(0)+" из $total",style=MaterialTheme.typography.labelMedium,color=colors.onSurfaceVariant)
            }
        }
        if(catalog=="STUDY"||searching){
            if(studyList.isNotEmpty()) item{SectionLabel("Тематический тренажёр")}
            items(studyList,key={"study:"+it.id}){t->
                val key="study:"+t.id
                val available=remember(t.id,seenStudy){StudyCorpus.availability(t.id,ExamKind.EGE,seenStudy)}
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                    OutlinedCard(onClick={selected=if(selected==key)"" else key},modifier=Modifier.fillMaxWidth(),shape=SheetShape){
                        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            Column(Modifier.weight(1f)){
                                Text(t.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Medium)
                                Text(t.count.toString()+" заданий · "+t.description,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,maxLines=2)
                                Text(if(available.fresh>0)"Новых ${available.fresh} из ${available.total}" else "Новых 0 · начнётся новый круг (${available.total})",
                                    style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
                            }
                            Text("›",color=colors.primary)
                        }
                    }
                    if(selected==key){
                        PracticeSizes(available.nextSize,!loadingSession){beginStudy(t.id,t.title,it)}
                        val source=when(t.id) {
                            "n-nn" -> "https://rus-ege.sdamgia.ru/test?theme=214"
                            "pre-pri","y-i","z-s","hard-soft" -> "https://rus-ege.sdamgia.ru/test?category_id=381&filter=all&ttest=true"
                            else -> null
                        }
                        if(source!=null)TextButton(onClick={openExternal(source)}){Text("Другие задания и ответы на РЕШУ ЕГЭ")}
                    }
                }
            }
            if(!searching)item{OutlinedButton(onClick=onLegacy,modifier=Modifier.fillMaxWidth()){Text("Дополнительные словарные тренировки")}}
        }
        exams.groupBy{(kind,t)->kind.label+" · "+t.section}.forEach{(section,sectionTopics)->
            item{SectionLabel(section)}
            items(sectionTopics,key={it.first.name+":"+it.second.number}){(kind,topic)->
                val key=kind.name+":"+topic.number
                val pool=remember(kind,topic.number){ExamBank.pool(kind,topic.number)}
                val seen=if(kind==ExamKind.OGE)seenOge else seenEge
                val left=remember(pool,seen){pool.count{it.id !in seen}}
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                    ExamTopicRow(topic,kind.label+" · "+pool.size+" заданий · новых $left"){selected=if(selected==key)"" else key}
                    if(selected==key){
                        PracticeSizes(if(left>0)left else pool.size,!loadingSession){begin(kind,topic.number,it)}
                        if(kind==ExamKind.EGE){
                            val source=when(topic.number){
                                15->"https://rus-ege.sdamgia.ru/test?theme=214"
                                10->"https://rus-ege.sdamgia.ru/test?category_id=381&filter=all&ttest=true"
                                else->null
                            }
                            if(source!=null)TextButton(onClick={openExternal(source)}){Text("Другие задания и ответы на РЕШУ ЕГЭ")}
                        }
                    }
                }
            }
        }
        if(studyLoading)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(searching&&exams.isEmpty()&&studyList.isEmpty()&&!studyLoading)item{Text("Ничего не найдено. Попробуйте другое слово или номер задания.")}
        item{
            HorizontalDivider()
            Text("Дополнительная практика в интернете",style=MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                TextButton(onClick={runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://rus-oge.sdamgia.ru/")))}}){Text("РЕШУ ОГЭ")}
                TextButton(onClick={openExternal("https://rus-ege.sdamgia.ru/")}){Text("РЕШУ ЕГЭ")}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(3.dp)){
                TextButton(onClick={openExternal("https://rus-ege.sdamgia.ru/test?theme=214")}){Text("Н/НН")}
                TextButton(onClick={openExternal("https://rus-ege.sdamgia.ru/test?category_id=381&filter=all&ttest=true")}){Text("Приставки · И/Ы")}
            }
            Text("Встроенные упражнения авторские и работают офлайн. Ссылки открываются в браузере.",style=MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeSizes(max:Int,enabled:Boolean,begin:(Int)->Unit){
    if(max<=0) return
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        listOf(5,10,20,50,max).filter{it<=max}.distinct().forEach{n->
            FilledTonalButton(onClick={begin(n)},enabled=enabled,contentPadding=PaddingValues(horizontal=11.dp)){Text(if(n==max)"Все ($n)" else "$n")}
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeSession(
    questions: List<ExamQuestion>, variant: Boolean, timed:Boolean, endElapsed:Long, endWall:Long,
    studyTitle:String, imported:Boolean, cloudId:String, cloudExplain:Boolean, onBack: () -> Unit,
    onFinish: (List<ExamQuestion>) -> Unit, onRetry: (List<ExamQuestion>) -> Unit, onOpenAi:()->Unit,
) {
    val context=LocalContext.current
    var index by rememberSaveable { mutableIntStateOf(0) }
    var drafts by rememberSaveable { mutableStateOf(ArrayList(List(questions.size) { "" })) }
    var checked by rememberSaveable { mutableStateOf(ArrayList(List(questions.size) { false })) }
    var explanations by rememberSaveable{mutableStateOf(ArrayList(List(questions.size){""}))}
    val cloud=cloudId.isNotBlank()
    val scope=rememberCoroutineScope()
    var submitting by remember{mutableStateOf(false)}
    var submitError by remember{mutableStateOf("")}
    var flagged by rememberSaveable { mutableStateOf(ArrayList(List(questions.size) { false })) }
    var result by rememberSaveable { mutableStateOf(false) }
    var timeExpired by rememberSaveable { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }
    var showSheet by rememberSaveable { mutableStateOf(false) }
    var showWriting by rememberSaveable { mutableStateOf(false) }
    var writing by remember { mutableStateOf<List<ExamWritingTask>>(emptyList()) }
    var writingDrafts by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var writingReady by remember { mutableStateOf(false) }
    LaunchedEffect(questions,variant) {
        writing=withContext(Dispatchers.Default){if(variant)ExamBank.writingTasks(questions.first().exam,questions)else emptyList()}
        if(writingDrafts.size!=writing.size) writingDrafts=ArrayList(List(writing.size){""})
        writingReady=true
    }
    fun remaining()=ExamClock.remaining(endElapsed,endWall,android.os.SystemClock.elapsedRealtime(),System.currentTimeMillis())
    var remainingMs by remember { mutableStateOf(if(timed)remaining() else 0L) }
    val presentation=remember(questions,variant){ExamResultPresentation(questions,variant)}
    val q = questions[index.coerceIn(0,questions.lastIndex)]
    val answers = remember(result,questions,drafts){if(result) questions.indices.filter{questions[it].isCorrect(drafts.getOrElse(it){""})}.toSet()else emptySet()}
    val wrong = remember(result,answers){if(result)questions.indices.filterNot{it in answers}else emptyList()}
    val colors = MaterialTheme.colorScheme
    val current = drafts[index]
    val locked = !variant && checked[index]

    fun update(value: String) {
        if(result||submitting||timed&&remaining()==0L)return
        drafts = ArrayList(drafts).apply { set(index, value.take(500)) }
    }
    fun finish() {
        if(result||submitting)return
        if(cloud&&!writingReady){submitError="Письменная часть ещё загружается. Повторите.";return}
        if(cloud){
            if(cloudExplain&&questions.indices.any{drafts[it].isNotBlank()&&explanations[it].isBlank()}){
                index=questions.indices.first{drafts[it].isNotBlank()&&explanations[it].isBlank()}
                confirmFinish=false;submitError="Объясните непустые ответы перед отправкой.";return
            }
            val report=HomeworkReport(questions.mapIndexed{i,q->HomeworkAnswer(q.id,drafts[i],if(cloudExplain)explanations[i]else "")},writingDrafts.toList())
            submitting=true;submitError="";confirmFinish=false;showSheet=false;showWriting=false
            scope.launch{
                val outcome=runCatching{CloudAssignments.submit(cloudId,report)}
                outcome.onSuccess{result=true;onFinish(questions.filterIndexed{i,_->drafts[i].isNotBlank()})}
                    .onFailure{submitError=CloudAssignments.message(it)}
                submitting=false
            };return
        }
        result=true;confirmFinish=false;showSheet=false;showWriting=false
        onFinish(questions.filterIndexed { i, _ -> drafts[i].isNotBlank() })
    }
    LaunchedEffect(timed,result,endElapsed,endWall) {
        if(!timed||result)return@LaunchedEffect
        while(!result) {
            remainingMs=remaining()
            if(remainingMs==0L){timeExpired=true;finish();break}
            delay(1000)
        }
    }

    if(showSheet)AlertDialog(
        onDismissRequest={showSheet=false},title={Text("Бланк ответов")},
        text={LazyColumn(Modifier.heightIn(max=450.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
            items(questions.indices.toList(), key={it}){i->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("#"+presentation.number(i),modifier=Modifier.width(38.dp),fontWeight=FontWeight.Bold)
                    Text(drafts[i].ifBlank{"—"},modifier=Modifier.weight(1f),maxLines=1)
                    if(flagged[i])Text("⚑",color=colors.primary)
                    TextButton(onClick={index=i;showSheet=false}){Text("Открыть")}
                }
                HorizontalDivider()
            }
        }},
        confirmButton={TextButton(onClick={showSheet=false}){Text("Закрыть")}},
        dismissButton={Text("Отвечено: "+drafts.count{it.isNotBlank()},style=MaterialTheme.typography.labelSmall)})
    if(showWriting&&writingReady&&writing.isNotEmpty())WritingDialog(writing,writingDrafts,(timed||cloud)&&!result,result,
        onDraft={i,value->if(!result&&!submitting&&(!timed||remaining()>0L))writingDrafts=ArrayList(writingDrafts).apply{set(i,value.take(8_000))}},
        onClose={showWriting=false},onOpenAi=onOpenAi)
    if (confirmFinish) {
        AlertDialog(onDismissRequest = { confirmFinish = false },
            title = { Text(if(cloud)"Отправить учителю?" else if(timed)"Завершить экзамен?" else "Завершить вариант?") },
            text = { Text("Пропущено заданий: "+drafts.count { it.isBlank() }+
                (if(writing.isNotEmpty())". Письменных ответов: "+writingDrafts.count{it.isNotBlank()}+" из "+writing.size else "")+
                (if(cloud)". После отправки правки невозможны." else ". Можно вернуться к ним.")) },
            confirmButton = { TextButton(onClick = ::finish,enabled=!submitting) { Text(if(cloud)"Отправить" else "Завершить") } },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Продолжить") } })
    }
    val compactEditor=LocalConfiguration.current.screenHeightDp<540&&WindowInsets.ime.getBottom(LocalDensity.current)>0
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp,vertical=6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if(!compactEditor || result)ExamTop(if(result)"Результат" else if(variant)q.exam.label+" · "+if(timed)"Экзамен" else if(imported)"Работа учителя" else "Вариант" else studyTitle.ifBlank{"Задание "+q.number},
            if(result)if(cloud)"Отправлено учителю" else "Разбор ответов" else if(timed) "До окончания · "+ExamClock.format(remainingMs) else if(variant)"Тренировочная работа" else (index+1).toString()+" из "+questions.size,onBack)
        if(result&&cloud){
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=colors.primaryContainer)){
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text("Работа отправлена",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge)
                    Text("Учитель получит ваши ответы и объяснения. Отзыв появится в разделе «Мои задания от учителя».")
                }
            }
            Spacer(Modifier.weight(1f))
            Button(onClick=onBack,modifier=Modifier.fillMaxWidth()){Text("К выбору заданий")}
        }else if(result){
            LazyColumn(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(bottom=12.dp)){
                item{
                    Card(shape=SheetShape,modifier=Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=colors.primaryContainer)){
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                            if(timeExpired)Text("Время истекло. Экзамен завершён автоматически.",color=colors.onPrimaryContainer,fontWeight=FontWeight.Bold)
                            Text(answers.size.toString()+" / "+questions.size,style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold)
                            Text("Верно: "+(answers.size*100/questions.size)+"% · результат тестовой части, не экзаменационные баллы")
                            LinearProgressIndicator(progress={answers.size.toFloat()/questions.size},modifier=Modifier.fillMaxWidth())
                        }
                    }
                }
                if(writing.isNotEmpty())item{OutlinedButton(onClick={showWriting=true},modifier=Modifier.fillMaxWidth()){Text("Письменная часть · проверить отдельно")}}
                if(wrong.isNotEmpty())item{Button(onClick={onRetry(wrong.map{questions[it]})},modifier=Modifier.fillMaxWidth()){Text("Повторить ошибки ("+wrong.size+")")}}
                items(questions.indices.toList(),key={it}){i->
                    val question=questions[i]
                    val right=i in answers
                    Card(shape=RoundedCornerShape(14.dp),colors=CardDefaults.cardColors(containerColor=if(right)colors.secondaryContainer else colors.errorContainer)){
                        Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text(presentation.detailLabel(i)+" · "+if(right)"Верно" else "Ошибка",fontWeight=FontWeight.Bold)
                            Text(question.display(),style=MaterialTheme.typography.bodyMedium)
                            Text("Ваш ответ: "+drafts[i].ifBlank{"нет ответа"})
                            Text("Правильно: "+question.answer,fontWeight=FontWeight.SemiBold)
                            Text(question.explanation(),style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Button(onClick=onBack,modifier=Modifier.fillMaxWidth().padding(bottom=6.dp).heightIn(min=46.dp)){Text("К выбору заданий")}
        }else{
            if(submitError.isNotBlank())Text(submitError,color=colors.error,style=MaterialTheme.typography.bodySmall)
            if(submitting)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(timed&&compactEditor)Text("До окончания · "+ExamClock.format(remainingMs),color=if(remainingMs<300_000)colors.error else colors.primary,fontWeight=FontWeight.SemiBold)
            if(!compactEditor)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                Text((index+1).toString()+" из "+questions.size,style=MaterialTheme.typography.labelLarge)
                Text("Отвечено: "+drafts.count{it.isNotBlank()},style=MaterialTheme.typography.labelLarge,color=colors.onSurfaceVariant)
            }
            if(!compactEditor)LinearProgressIndicator(progress={(index+1).toFloat()/questions.size},modifier=Modifier.fillMaxWidth().height(4.dp),trackColor=colors.outlineVariant)
            if(variant&&!compactEditor){
                val questionScroll=rememberLazyListState()
                LaunchedEffect(index){if(index !in questionScroll.firstVisibleItemIndex..(questionScroll.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1))questionScroll.scrollToItem(index)}
                LazyRow(state=questionScroll,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    items(questions.indices.toList(),key={it}){n->
                        FilterChip(selected=n==index,onClick={index=n},label={
                            Text(presentation.number(n).toString()+(if(drafts[n].isNotBlank())" ✓" else "")+(if(flagged[n])" ⚑" else ""),style=MaterialTheme.typography.labelMedium)
                        })
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
                    TextButton(onClick={showSheet=true},modifier=Modifier.weight(1f),contentPadding=PaddingValues(horizontal=1.dp)){Text("Бланк ответов",style=MaterialTheme.typography.labelMedium)}
                    FilterChip(selected=flagged[index],onClick={flagged=ArrayList(flagged).apply{set(index,!get(index))}},
                        label={Text(if(flagged[index])"Отмечено" else "Отметить",style=MaterialTheme.typography.labelMedium)})
                }
                if(writing.isNotEmpty())TextButton(onClick={showWriting=true},contentPadding=PaddingValues(0.dp),modifier=Modifier.heightIn(min=36.dp)){Text("Письменная часть",style=MaterialTheme.typography.labelMedium)}
            }
            Box(Modifier.weight(1f)){key(index){
                val displayed=questions[index]
                val value=drafts[index]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Card(Modifier.fillMaxWidth(),shape=SheetShape,colors=CardDefaults.cardColors(containerColor=colors.surface)){
                        Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Text(studyTitle.ifBlank{"№ "+displayed.number+" · "+ExamBank.title(displayed.exam,displayed.number)},style=MaterialTheme.typography.labelLarge,color=colors.primary,fontWeight=FontWeight.Medium)
                            Text(displayed.prompt,style=MaterialTheme.typography.bodyLarge,color=colors.onSurface)
                        }
                    }
                    if(displayed.ordered){
                        OutlinedTextField(value,{if(!locked)update(it)},label={Text("Ответ в порядке соответствий")},placeholder={Text("Например: 23154")},enabled=!locked,
                            modifier=Modifier.fillMaxWidth(),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                    }else if(displayed.options.isNotEmpty()){
                        displayed.options.forEachIndexed{n,option->
                            val number=(n+1).toString()
                            val selected=if(displayed.multi)number in value else value==number
                            val correct=locked&&(if(displayed.multi)number in displayed.answer else displayed.isCorrect(number))
                            val bg=when{correct->colors.secondaryContainer;locked&&selected->colors.errorContainer;selected->colors.primaryContainer;else->colors.surfaceVariant.copy(alpha=.65f)}
                            Card(onClick={if(!locked)update(if(displayed.multi){if(selected)value.replace(number,"")else(value+number).toList().sorted().joinToString("")}else number)},
                                enabled=!locked,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),
                                colors=CardDefaults.cardColors(containerColor=bg,disabledContainerColor=bg)){
                                Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    if(displayed.multi)Checkbox(checked=selected,onCheckedChange=null,enabled=!locked)else RadioButton(selected=selected,onClick=null,enabled=!locked)
                                    Text(number+". "+option,modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,color=colors.onSurface)
                                    if(correct)Text("✓",color=colors.primary)
                                }
                            }
                        }
                    }else if(displayed.multi){
                        val positions=Regex("\\((\\d+)\\)").findAll(displayed.prompt).map{it.groupValues[1]}.distinct().toList()
                        if(positions.isNotEmpty()&&positions.all{it.length==1}){
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                positions.forEach{pos->FilterChip(selected=value.contains(pos),onClick={if(!locked)update(if(pos in value)value.replace(pos,"")else(value+pos).toList().sorted().joinToString(""))},
                                    enabled=!locked,label={Text(pos)})}
                            }
                            Text("Ответ: "+value.ifBlank{"выберите позиции"},style=MaterialTheme.typography.bodyMedium)
                        }else OutlinedTextField(value,{if(!locked)update(it)},label={Text("Ваш ответ")},modifier=Modifier.fillMaxWidth(),enabled=!locked,singleLine=true)
                    }else OutlinedTextField(value,{if(!locked)update(it)},label={Text("Ваш ответ")},modifier=Modifier.fillMaxWidth(),enabled=!locked,singleLine=true)
                    if(cloudExplain)OutlinedTextField(explanations[index],{value->
                        if(!submitting&&!result)explanations=ArrayList(explanations).apply{set(index,value.take(600))}
                    },label={Text("Объясните ответ")},placeholder={Text("Почему именно этот вариант?")},minLines=2,maxLines=5,
                        modifier=Modifier.fillMaxWidth(),enabled=!submitting)
                    if(locked){
                        Surface(shape=RoundedCornerShape(12.dp),color=if(displayed.isCorrect(value))colors.secondaryContainer else colors.errorContainer){
                            Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                                Text(if(displayed.isCorrect(value))"Верный ответ" else "Правильный ответ: "+displayed.answer,fontWeight=FontWeight.Bold)
                                Text(displayed.explanation())
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }}
            if(variant){
                Row(Modifier.fillMaxWidth().padding(bottom=6.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    OutlinedButton(onClick={index--},enabled=index>0&&!submitting,modifier=Modifier.weight(1f).heightIn(min=46.dp)){Text("Назад")}
                    Button(onClick={if(index==questions.lastIndex)confirmFinish=true else index++},enabled=!submitting,modifier=Modifier.weight(1f).heightIn(min=46.dp)){
                        Text(if(index==questions.lastIndex)"Завершить" else "Далее")
                    }
                }
            }else Button(onClick={if(!locked)checked=ArrayList(checked).apply{set(index,true)}else if(index==questions.lastIndex)finish()else index++},
                enabled=current.isNotBlank(),modifier=Modifier.fillMaxWidth().padding(bottom=6.dp).heightIn(min=46.dp)){
                Text(if(!locked)"Проверить" else if(index==questions.lastIndex)"Результат" else "Следующее задание")
            }
        }
    }
}

@Composable
private fun WritingDialog(tasks:List<ExamWritingTask>,drafts:List<String>,examRunning:Boolean,completed:Boolean,
                          onDraft:(Int,String)->Unit,onClose:()->Unit,onOpenAi:()->Unit){
    val context=LocalContext.current
    var tab by rememberSaveable{mutableIntStateOf(0)}
    var error by remember{mutableStateOf("")}
    val task=tasks[tab.coerceIn(0,tasks.lastIndex)]
    val value=drafts.getOrElse(tab){""}
    val count=if(task.number==27)AiEssay.wordCount(value,task.problem.orEmpty()) else value.trim().split(Regex("\\s+")).count{it.isNotBlank()}
    val words=if(task.number==27)150 else 70
    var tts by remember{mutableStateOf<TextToSpeech?>(null)}
    var ttsReady by remember{mutableStateOf(false)}
    // No original exam audio is embedded. The system can read the original training source offline.
    DisposableEffect(task.number){
        if(task.number==1&&task.sourceText!=null){
            val speech=TextToSpeech(context.applicationContext){status->ttsReady=status==TextToSpeech.SUCCESS}
            tts=speech
        }
        onDispose{ttsReady=false;tts?.stop();tts?.shutdown();tts=null}
    }
    fun essay(check:Boolean){
        val source=task.sourceText
        val problem=task.problem
        if(source.isNullOrBlank()||problem.isNullOrBlank()){error="В этом задании нет исходного текста для проверки.";return}
        if(!AiEssay.Request(source,problem,if(check)value else null).valid()){
            error="Для анализа ИИ: исходный текст до 5000 символов, сочинение до 3500, общий объём до 6000. Сократите текст, не удаляя оригинал."
            return
        }
        val background=context.getSharedPreferences("p",0).getBoolean("ai_background",true)
        val chat=AiChatController.requestEssay(context,source,problem,if(check)value else null,background)
        if(chat==null){error="ИИ занят или ещё не готов. Откройте ИИ и повторите позже.";return}
        AiChatController.openChatId(chat)
        onClose();onOpenAi()
    }
    androidx.compose.ui.window.Dialog(onDismissRequest=onClose,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
        Surface(shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth(.94f).fillMaxHeight(.9f)){
            Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("Письменная часть",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                if(tasks.size>1)Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    tasks.forEachIndexed{i,t->FilterChip(selected=i==tab,onClick={tab=i;error=""},label={Text("№ "+t.number)})}
                }
                Text("Эта часть не оценивается автоматически.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                key(tab){Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text("№ "+task.number+" · "+task.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Text(task.prompt,style=MaterialTheme.typography.bodyMedium)
                    if(task.number==1&&task.sourceText!=null){
                        Button(enabled=ttsReady,onClick={
                            val speech=tts
                            val voice=runCatching{speech?.voices?.firstOrNull{!it.isNetworkConnectionRequired&&it.locale.language=="ru"}}.getOrNull()
                            if(speech!=null&&voice!=null&&speech.setVoice(voice)==TextToSpeech.SUCCESS){
                                speech.speak(task.sourceText,TextToSpeech.QUEUE_FLUSH,null,"teacher-exposition")
                            }else error="Установите локальный русский голос в настройках устройства."
                        }){Text("Прочитать текст")}
                        Text("Озвучивание учебного текста установленным голосом, не экзаменационная аудиозапись.",style=MaterialTheme.typography.bodySmall)
                    }else if(task.sourceText!=null&&!task.prompt.contains(task.sourceText)) Text(task.sourceText,style=MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(value,{onDraft(tab,it)},modifier=Modifier.fillMaxWidth(),minLines=5,maxLines=12,
                        label={Text("Ваш письменный ответ")},readOnly=completed)
                    Text("Примерно слов: $count · ориентир от $words",style=MaterialTheme.typography.labelMedium)
                    if(task.number==27&&!task.sourceText.isNullOrBlank()&&!task.problem.isNullOrBlank()){
                        if(examRunning)Text("Помощь ИИ доступна после окончания экзамена.",style=MaterialTheme.typography.bodySmall)
                        else{
                            Button(onClick={essay(true)},enabled=value.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Проверить сочинение")}
                            OutlinedButton(onClick={essay(false)},modifier=Modifier.fillMaxWidth()){Text("Пример сочинения")}
                            Text("Локальная модель даст тренировочную оценку, не официальный балл.",style=MaterialTheme.typography.bodySmall)
                        }
                    }
                    if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
                }}
                Button(onClick=onClose,modifier=Modifier.fillMaxWidth()){Text("Закрыть")}
            }
        }
    }
}

/** Durable collection, storing full question snapshots as well as IDs. Changes in a later bank do not change a teacher's old works. */
private data class SavedExam(
    val id: String, val title: String, val exam: ExamKind, val created: String,
    val papers: List<List<ExamQuestion>>, val thematic:Boolean=false
)

private object ExamCollection {
    private const val PREF = "teacher_exam_collection_v1"
    fun encode(work: SavedExam): JSONObject = JSONObject().apply {
        put("id", work.id); put("title", work.title); put("exam", work.exam.name); put("created", work.created);put("thematic",work.thematic)
        put("papers", JSONArray().apply {
            work.papers.forEach { paper ->
                put(JSONArray().apply {
                    paper.forEach { q ->
                        put(JSONObject().apply {
                            put("id", q.id); put("number", q.number); put("prompt", q.prompt); put("answer", q.answer)
                            put("note", q.note); put("multi", q.multi);put("ordered",q.ordered);q.passageId?.let{put("passageId",it)}
                            put("options", JSONArray(q.options)); put("alternatives", JSONArray(q.alternatives))
                        })
                    }
                })
            }
        })
    }

    fun decode(j: JSONObject): SavedExam {
        val exam = ExamKind.valueOf(j.getString("exam"))
        val papers = j.getJSONArray("papers")
        val all = List(papers.length()) { n ->
            val a = papers.getJSONArray(n)
            List(a.length()) { i ->
                val q = a.getJSONObject(i)
                fun array(key: String) = q.getJSONArray(key).let { ar -> List(ar.length()) { ar.getString(it) } }
                ExamQuestion(q.getString("id"), exam, q.getInt("number"), q.getString("prompt"), array("options"),
                    q.getString("answer"), q.getString("note"), q.getBoolean("multi"), array("alternatives"),
                    q.optBoolean("ordered",false),q.optString("passageId","").takeIf{it.isNotBlank()})
            }
        }
        require(all.isNotEmpty() && all.all { it.isNotEmpty() })
        return SavedExam(j.getString("id"), j.getString("title"), exam, j.getString("created"), all,j.optBoolean("thematic",false))
    }

    fun load(context: Context): List<SavedExam> {
        val json = runCatching { JSONArray(context.getSharedPreferences(PREF, 0).getString("works", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until json.length()).mapNotNull { i -> runCatching { decode(json.getJSONObject(i)) }.getOrNull() }
    }

    private fun draftFile(context: Context) = File(context.filesDir, "teacher_exam_draft_v1.json")
    fun storeDraft(context: Context, work: SavedExam) { draftFile(context).writeText(encode(work).toString()) }
    fun getDraft(context: Context, id: String): SavedExam? = runCatching {
        decode(JSONObject(draftFile(context).readText())).takeIf { it.id == id }
    }.getOrNull()
    fun clearDraft(context: Context) { draftFile(context).delete() }

    fun put(context: Context, works: List<SavedExam>) {
        val json = JSONArray()
        works.forEach { json.put(encode(it)) }
        context.getSharedPreferences(PREF, 0).edit().putString("works", json.toString()).apply()
    }
}

private fun shareExam(context: Context, text: String, title: String) {
    if (text.isBlank()) return
    // Android Binder has a transaction size limit; large collections are shared as actual text files.
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title)
    if (text.length <= 30_000) {
        intent.putExtra(Intent.EXTRA_TEXT, text)
    } else {
        val file = File.createTempFile("teacher-works-", ".txt", context.cacheDir)
        file.writeText(text, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        intent.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri("Учебный комплект", uri)
    }
    context.startActivity(Intent.createChooser(intent, title))
}

@Composable
private fun QuantityRow(label: String, sub: String? = null, count: Int, max: Int, min: Int = 0, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = { onChange(count - 1) }, enabled = count > min,
            modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Box(Modifier.width(38.dp), contentAlignment = Alignment.Center) { Text("$count", fontWeight = FontWeight.SemiBold) }
        FilledTonalButton(onClick = { onChange(count + 1) }, enabled = count < max,
            modifier = Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
fun ExamBuilderScreen(onBack: () -> Unit,personal:Boolean=false,onPractice:(ExamKind,List<ExamQuestion>)->Unit={_,_->}) {
    val context = LocalContext.current
    var examName by rememberSaveable { mutableStateOf(ExamKind.EGE.name) }
    val exam = ExamKind.valueOf(examName)
    var title by rememberSaveable { mutableStateOf("") }
    var copies by rememberSaveable { mutableIntStateOf(1) }
    var countsEncoded by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val counts = remember(countsEncoded) { countsEncoded.mapNotNull { s ->
        val p = s.split(":"); if (p.size == 2) p[0].toIntOrNull()?.let { n -> p[1].toIntOrNull()?.let { n to it } } else null
    }.toMap() }
    var thematic by rememberSaveable { mutableStateOf(false) }
    var studyQuery by rememberSaveable { mutableStateOf("") }
    var studyCountsEncoded by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val studyCounts=remember(studyCountsEncoded){studyCountsEncoded.mapNotNull{entry->entry.split(":").takeIf{it.size==2}?.let{p->p[1].toIntOrNull()?.let{p[0] to it}}}.toMap()}
    var saved by remember { mutableStateOf<List<SavedExam>>(emptyList()) }
    var collectionReady by remember { mutableStateOf(false) }
    var writingCollection by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf("build") }
    var teacherInbox by rememberSaveable{mutableStateOf(false)}
    var previewId by rememberSaveable { mutableStateOf<String?>(null) }
    // Saved-state bundles have size limits. Store large drafts privately on disk instead of putting worksheet JSON in a Bundle.
    var preview by remember { mutableStateOf<SavedExam?>(null) }
    LaunchedEffect(Unit){
        val loaded=withContext(Dispatchers.IO){
            ExamAssets.prepare(context.applicationContext)
            ExamBank.questions.size;ExamBank.pool(ExamKind.EGE,4)
            val all=ExamCollection.load(context)
            all to previewId?.let{id->all.firstOrNull{it.id==id}?:ExamCollection.getDraft(context,id)}
        }
        saved=loaded.first;preview=loaded.second;collectionReady=true
    }
    var generating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val activePreview = preview
    var delete by remember { mutableStateOf<SavedExam?>(null) }
    var notice by remember { mutableStateOf("") }
    val total = if(thematic)studyCounts.values.sum()else counts.values.sum()
    val topics = ExamBank.topics(exam)
    val color = MaterialTheme.colorScheme

    fun setCounts(value: Map<Int, Int>) { countsEncoded = ArrayList(value.filterValues { it > 0 }.map { "${it.key}:${it.value}" }) }
    fun setStudyCounts(value:Map<String,Int>){studyCountsEncoded=ArrayList(value.filterValues{it>0}.map{it.key+":"+it.value})}
    fun save(work: SavedExam) {
        if (!writingCollection && saved.none { it.id == work.id }) {
            val next=listOf(work)+saved
            writingCollection=true
            scope.launch {
                val outcome=withContext(Dispatchers.IO){runCatching{ExamCollection.put(context,next)}}
                if(outcome.isSuccess){saved=next;notice="Сохранено в сборник"}else notice="Не удалось сохранить работу"
                writingCollection=false
            }
        }
    }
    fun closePreview() { preview = null; previewId = null; scope.launch{withContext(Dispatchers.IO){ExamCollection.clearDraft(context)}} }
    fun createPreview() {
        if (generating || total !in 1..120) return
        generating = true
        notice = ""
        val chosenExam = if(thematic)ExamKind.EGE else exam
        val chooseThemes=thematic
        val chosenStudy=studyCounts.toMap()
        val chosenCounts = counts.toMap()
        val chosenCopies = copies
        val chosenTitle = title.trim().ifBlank { "Работа по русскому языку" }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val papers = if(chooseThemes)StudyPaperBuilder.build(chosenStudy,chosenCopies)else ExamBank.variants(chosenExam, chosenCounts, chosenCopies)
                    val work = SavedExam(UUID.randomUUID().toString(), chosenTitle, chosenExam,
                        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("ru")).format(Date()), papers,chooseThemes)
                    ExamCollection.storeDraft(context, work)
                    work
                }
            }
            result.onSuccess { preview = it; previewId = it.id }
                .onFailure { notice = "Не удалось создать работу: ${it.localizedMessage ?: "проверьте свободное место"}" }
            generating = false
        }
    }
    BackHandler(enabled = activePreview != null || mode == "collection") {
        if (activePreview != null) closePreview() else mode = "build"
    }
    delete?.let { work ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text("Удалить работу?") }, text = { Text(work.title) },
            confirmButton = { TextButton(onClick = {
                val next=saved.filterNot{it.id==work.id};delete=null
                if(!writingCollection){
                    writingCollection=true
                    scope.launch{
                        val result=withContext(Dispatchers.IO){runCatching{ExamCollection.put(context,next)}}
                        if(result.isSuccess)saved=next else notice="Не удалось удалить работу"
                        writingCollection=false
                    }
                }
            }) { Text("Удалить", color = color.error) } }, dismissButton = { TextButton(onClick = { delete = null }) { Text("Отмена") } })
    }
    if(!collectionReady){
        Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            ExamTop("Конструктор","Загружаем сборник",onBack);LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        return
    }
    if(teacherInbox){HomeworkInbox(true,onBack={teacherInbox=false},onOpen={});return}
    if (activePreview != null) {
        ExamPreview(activePreview, activePreview.id in saved.map { it.id }, onBack = ::closePreview,
            onSave = { save(activePreview) },personal=personal,onPractice={paper->onPractice(activePreview.exam,paper)})
        return
    }
    var allStudyTopics by remember{mutableStateOf<List<StudyTopic>>(emptyList())}
    var studyCatalog by remember{mutableStateOf<List<StudyTopic>>(emptyList())}
    var loadingStudy by remember{mutableStateOf(false)}
    LaunchedEffect(thematic,studyQuery){
        if(thematic){
            loadingStudy=true
            val data=withContext(Dispatchers.Default){val all=ExamBank.studyTopics();all to if(studyQuery.isBlank())all else ExamBank.studyTopics(studyQuery)}
            allStudyTopics=data.first;studyCatalog=data.second;loadingStudy=false
        }else{studyCatalog=emptyList();loadingStudy=false}
    }
    Column(Modifier.fillMaxSize()) {
      LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ExamTop(if(personal)"Свой вариант" else "Конструктор", if(personal)"Соберите вариант для себя или распечатайте." else "Соберите задания для урока и сохраните ключи отдельно.", onBack) }
        if(!personal)item{OutlinedButton(onClick={teacherInbox=true},modifier=Modifier.fillMaxWidth()){Text("Отправленные работы и проверка")}}
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(selected = mode == "build", onClick = { mode = "build" }, label = { Text("Новая работа") }, modifier = Modifier.weight(1f))
                FilterChip(selected = mode == "collection", onClick = { mode = "collection" }, label = { Text("Сборник (${saved.size})") }, modifier = Modifier.weight(1f))
            }
        }
        if (mode == "collection") {
            if (saved.isEmpty()) item {
                Card(shape = SheetShape) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Пока пусто", style = MaterialTheme.typography.titleLarge)
                        Text("Работы, сохранённые в конструкторе, появятся здесь.")
                        Button(onClick = { mode = "build" }, modifier = Modifier.fillMaxWidth()) { Text("Создать работу") }
                    }
                }
            }
            items(saved, key = { it.id }) { work ->
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(work.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text("${work.exam.label} · ${work.papers.size} вар. · ${work.papers.first().size} заданий", color = color.onSurfaceVariant)
                        Text(work.created, style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { preview = work; previewId = work.id }) { Text("Открыть") }
                            TextButton(onClick = { delete = work }) { Text("Удалить", color = color.error) }
                        }
                    }
                }
            }
        } else {
            item {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    listOf("OGE" to "ОГЭ","EGE" to "ЕГЭ","STUDY" to "Темы").forEach{(id,label)->
                        FilterChip(selected=if(id=="STUDY")thematic else !thematic&&examName==id,onClick={
                            thematic=id=="STUDY";if(!thematic){examName=id;setCounts(emptyMap())}
                        },label={Text(label)},modifier=Modifier.weight(1f))
                    }
                }
            }
            if(thematic)item{
                OutlinedTextField(studyQuery,{studyQuery=it},label={Text("Поиск по темам")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                TextButton(onClick={setStudyCounts(emptyMap());studyQuery=""}){Text("Сбросить выбор")}
            }else item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { setCounts(topics.associate { it.number to 1 }) }, modifier = Modifier.weight(1f)) { Text("Все типы × 1") }
                    TextButton(onClick = { setCounts(emptyMap()) }, modifier = Modifier.weight(1f)) { Text("Сбросить выбор") }
                }
            }
            item {
                OutlinedTextField(value = title, onValueChange = { title = it.take(100) }, label = { Text("Название работы") },
                    placeholder = { Text("Например: Пунктуация, 9 класс") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                Card(shape = SheetShape, colors = CardDefaults.cardColors(containerColor = color.primaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Учебный комплект", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        QuantityRow("Количество вариантов", "До 30 вариантов", copies, 30, 1) { copies = it }
                        Text("$total заданий × $copies вар.", fontWeight = FontWeight.Bold)
                        Text("Каждый вариант без повторов внутри. Между вариантами без повторов до исчерпания банка.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if(thematic){
                if(loadingStudy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
                else if(studyCatalog.isEmpty())item{Text("Темы не найдены")}
                items(studyCatalog,key={"theme:"+it.id}){topic->
                    val value=studyCounts[topic.id]?:0
                    Surface(shape=RoundedCornerShape(14.dp),color=if(value>0)color.primaryContainer else color.surfaceVariant.copy(alpha=.6f)){
                        Box(Modifier.padding(12.dp)){QuantityRow(topic.title,topic.count.toString()+" в банке",value,minOf(topic.count,value+120-total)){setStudyCounts(studyCounts+(topic.id to it))}}
                    }
                }
            }else topics.groupBy { it.section }.forEach { (section, rows) ->
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(section)
                        TextButton(onClick = {
                            val selected = rows.all { (counts[it.number] ?: 0) > 0 }
                            val next = counts.toMutableMap()
                            rows.forEach { if (selected) next.remove(it.number) else next[it.number] = 1 }
                            if (next.values.sum() <= 120) setCounts(next)
                        }) { Text(if (rows.all { (counts[it.number] ?: 0) > 0 }) "Снять" else "Выбрать все") }
                    }
                }
                items(rows, key = { "${exam.name}:${it.number}" }) { topic ->
                    val max = ExamBank.pool(exam, topic.number).size
                    val value = counts[topic.number] ?: 0
                    Surface(shape = RoundedCornerShape(16.dp), color = if (value > 0) color.primaryContainer else color.surfaceVariant.copy(alpha = .60f)) {
                        Box(Modifier.padding(12.dp)) {
                            QuantityRow("№ ${topic.number}. ${topic.title}", "$max в банке", value,
                                minOf(max, value + 120 - total)) { setCounts(counts + (topic.number to it)) }
                        }
                    }
                }
            }
            item {
                Text(if(thematic)"Тематическая работа: до 120 разных упражнений, ключи отдельно." else "Авторский учебный банк. До 120 заданий в одном варианте. Для полного варианта письменные задания проверяются отдельно.",
                    style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant)
                if (total>0&&(if(thematic)studyCounts.any{(id,n)->allStudyTopics.firstOrNull{it.id==id}?.let{n*copies>it.count}==true}else counts.any{(n,v)->v*copies>ExamBank.pool(exam,n).size})) {
                    Text("В некоторых темах банк меньше запрошенного объёма: упражнения будут повторяться между вариантами после исчерпания банка.",
                        style = MaterialTheme.typography.bodySmall, color = color.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
                Text("Перед сохранением откроется предпросмотр заданий и ключей.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))

            }
        }
        item { if (notice.isNotBlank()) Text(notice, color = color.primary); Spacer(Modifier.height(16.dp)) }
      }
      if (mode == "build") {
          Surface(color = color.surface, tonalElevation = 2.dp) {
              Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                  Button(onClick = ::createPreview, enabled = total in 1..120 && !generating,
                      modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                      if (generating) {
                          CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                          Spacer(Modifier.width(10.dp)); Text("Составляем...")
                      } else Text(if (total == 0) "Выберите задания" else "Составить $copies вар. · $total заданий")
                  }
              }
          }
      }
    }
}

@Composable
private fun ExamPreview(work: SavedExam, isSaved: Boolean, onBack: () -> Unit, onSave: () -> Unit,personal:Boolean=false,onPractice:(List<ExamQuestion>)->Unit={}) {
    val context = LocalContext.current
    var number by rememberSaveable(work.id) { mutableIntStateOf(0) }
    var keys by rememberSaveable(work.id) { mutableStateOf(false) }
    var notes by rememberSaveable(work.id) { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    var content by remember(work) { mutableStateOf<ExamWorksheetPreview?>(null) }
    val showKeys=keys&&!personal
    val currentDocument=content?.documentFor(work.title,work.exam,number,notes,showKeys)
    var linkValue by rememberSaveable { mutableStateOf("") }
    var linkError by remember { mutableStateOf("") }
    var preparingLink by remember{mutableStateOf(false)}
    var assignLink by rememberSaveable{mutableStateOf("")}
    var assigned by remember{mutableStateOf<CloudHomework?>(null)}
    LaunchedEffect(work,number,notes){
        val requestedNumber=number
        val requestedNotes=notes
        val generated=withContext(Dispatchers.Default){
            ExamBank.worksheet(work.exam,work.papers[requestedNumber],work.title+" — вариант "+(requestedNumber+1),requestedNotes)
        }
        content=ExamWorksheetPreview(work.exam,requestedNumber,requestedNotes,generated)
    }
    fun createAssignmentLink(cloud:Boolean=false){
        if(preparingLink)return
        val paper=work.papers[number]
        preparingLink=true;linkError=""
        scope.launch{
            val outcome=withContext(Dispatchers.Default){runCatching {
                val generated=AssignmentLink.encode(work.exam,paper)
                // Sender and receiver use identical validation. Older snapshots still export to text.
                AssignmentLink.decode(generated,ExamBank::find)
                generated
            }}
            outcome.onSuccess{if(cloud)assignLink=it else linkValue=it}.onFailure{linkError=it.localizedMessage?.take(160)?:"Не удалось создать ссылку."}
            preparingLink=false
        }
    }
    if(assignLink.isNotBlank())AssignDialog(work.title+" — вариант "+(number+1),assignLink,onClose={assignLink=""},onCreated={item->assigned=item;assignLink=""})
    assigned?.let{item->AlertDialog(onDismissRequest={assigned=null},title={Text("Работа назначена")},text={Text("Ученик увидит её в «Мои задания от учителя» после входа в аккаунт. Можно также отправить личную ссылку.")},
        confirmButton={TextButton(onClick={shareExam(context,CloudAssignments.url(item.id),"Личная работа");assigned=null}){Text("Поделиться ссылкой")}},
        dismissButton={TextButton(onClick={assigned=null}){Text("Готово")}})}
    if(linkValue.isNotBlank())AlertDialog(onDismissRequest={linkValue=""},title={Text("Ссылка на вариант")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Отправьте ученику только эту ссылку. Она открывает текущий вариант в актуальной версии TeacherHelper. Ключи и личные данные не включены.")
            SelectionContainer{Text(linkValue,style=MaterialTheme.typography.bodySmall,maxLines=5)}
            TextButton(onClick={
                val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Работа TeacherHelper",linkValue))
                linkValue=""
            }){Text("Скопировать ссылку")}
        }},
        confirmButton={TextButton(onClick={shareExam(context,linkValue,"Ссылка на работу");linkValue=""}){Text("Поделиться")}},
        dismissButton={TextButton(onClick={linkValue=""}){Text("Закрыть")}})
    val compactPreview=LocalConfiguration.current.screenHeightDp<620
    Column(Modifier.fillMaxSize().then(if(compactPreview)Modifier.verticalScroll(rememberScrollState())else Modifier).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ExamTop(work.title, "${work.exam.label} · ${work.papers.size} вар. · ${work.papers[number].size} заданий", onBack)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { number-- }, enabled = number > 0) { Text("‹") }
            Text("Вариант ${number + 1} из ${work.papers.size}", fontWeight = FontWeight.Medium)
            OutlinedButton(onClick = { number++ }, enabled = number < work.papers.lastIndex) { Text("›") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showKeys, onClick = { keys = false }, label = { Text("Задания") })
            if(!personal)FilterChip(selected = showKeys, onClick = { keys = true }, label = { Text("Ключи") })
            if (showKeys) FilterChip(selected = notes, onClick = { notes = !notes }, label = { Text("Разбор") })
        }
        Surface(modifier = (if(compactPreview)Modifier.heightIn(min=180.dp,max=350.dp)else Modifier.weight(1f)).fillMaxWidth(), shape = SheetShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                if(currentDocument==null)LinearProgressIndicator(Modifier.fillMaxWidth())else
                    SelectionContainer { Text(currentDocument.text, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        if(personal)Button(onClick={onPractice(work.papers[number])},modifier=Modifier.fillMaxWidth()){Text("Решить этот вариант")}
        else{
            Button(onClick={createAssignmentLink(true)},enabled=!preparingLink,modifier=Modifier.fillMaxWidth().heightIn(min=46.dp)){
                Text("Назначить ученику")
            }
            OutlinedButton(onClick={createAssignmentLink()},enabled=!preparingLink,modifier=Modifier.fillMaxWidth()){
                Text(if(preparingLink)"Создаём ссылку…" else "Отправить вариант по ссылке")
            }
        }
        OutlinedButton(onClick={currentDocument?.let{printWorksheet(context,it.title,it.text)}},enabled=currentDocument!=null,modifier=Modifier.fillMaxWidth()){
            Text("Печать / сохранить PDF")
        }
        if(linkError.isNotBlank())Text(linkError,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        OutlinedButton(onClick = {
            val all = work.papers.mapIndexed { i, paper ->
                val (tasks, answers) = ExamBank.worksheet(work.exam, paper, "${work.title} — вариант ${i + 1}", notes)
                if (showKeys) answers else tasks
            }.joinToString("\n\n")
            shareExam(context, all, "${work.title} — ${work.exam.label} — все варианты — ${if(showKeys)"ключи" else "задания"}")
        }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text(if (showKeys) "Все ключи" else "Все задания")
        }
        OutlinedButton(onClick = onSave, enabled = !isSaved, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text(if (isSaved) "В сборнике ✓" else "Сохранить")
        }}
    }
}
