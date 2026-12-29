package ru.teacher.helper

import android.content.Context
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.widget.Toast

/** System print preview supports printers or Save as PDF. HTML is escaped and scripts, storage and network disabled. */
internal fun printWorksheet(context:Context, title:String, text:String) {
    fun esc(s:String)=s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
    val view=WebView(context)
    view.settings.javaScriptEnabled=false
    view.settings.blockNetworkLoads=true
    view.settings.allowFileAccess=false
    view.settings.allowContentAccess=false
    view.webViewClient=object:WebViewClient(){
        private var done=false
        override fun onPageFinished(v:WebView,url:String?){
            if(done)return
            done=true
            val delegate=v.createPrintDocumentAdapter(title)
            val wrapper=object:android.print.PrintDocumentAdapter(){
                override fun onStart()=delegate.onStart()
                override fun onLayout(old:android.print.PrintAttributes?,new:android.print.PrintAttributes?,signal:android.os.CancellationSignal?,callback:LayoutResultCallback?,extras:android.os.Bundle?) {
                    delegate.onLayout(old,new,signal,callback,extras)
                }
                override fun onWrite(pages:Array<android.print.PageRange>?,destination:android.os.ParcelFileDescriptor?,signal:android.os.CancellationSignal?,callback:WriteResultCallback?) {
                    delegate.onWrite(pages,destination,signal,callback)
                }
                override fun onFinish(){delegate.onFinish();v.destroy()}
            }
            runCatching { (context.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(title,wrapper,android.print.PrintAttributes.Builder()
                .setMediaSize(android.print.PrintAttributes.MediaSize.ISO_A4).build()) }
                .onFailure{v.destroy();Toast.makeText(context,"Не удалось открыть печать.",Toast.LENGTH_SHORT).show()}
        }
    }
    view.loadDataWithBaseURL(null,"<!doctype html><meta charset=utf-8><style>body{font-family:sans-serif;color:#111;background:#fff;margin:16px}pre{white-space:pre-wrap;overflow-wrap:anywhere;font-family:inherit;font-size:12pt;line-height:1.55}</style><pre>"+esc(text)+"</pre>","text/html","UTF-8",null)
}

@Composable
internal fun TheoryScreen(state:TheoryNavigation,onState:(TheoryNavigation)->Unit,canPractice:Boolean,onBack:()->Unit,onPractice:(ExamKind,Int)->Unit) {
    val query=state.query
    val mode=state.mode
    val section=state.section
    val opened=state.opened
    val exam=ExamKind.entries.firstOrNull{it.name==mode}
    val lessons=remember(query,exam){exam?.let{ExamTheory.search(it,query)}.orEmpty()}
    val entries=remember(query,section,exam){
        if(exam!=null)emptyList() else LanguageReference.Section.entries.filter{section=="all"||section==it.name}.flatMap{LanguageReference.search(it,query)}
    }
    val listState=rememberLazyListState()
    val selected=exam?.let { kind -> lessons.firstOrNull { opened=="${kind.name}-${it.topic.number}" } }
    val closeLesson={ onState(state.toggle(opened)) }
    BackHandler(onBack=if(selected!=null)closeLesson else onBack)
    if(exam!=null&&selected!=null){
        key(opened) {
            ExamTheoryLessonPage(exam,selected,canPractice,closeLesson,onPractice)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(),state=listState,contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
        item {
            Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick=onBack){Text("‹ Назад")};Text("Теория",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)}
            Text("Выберите задание: правила, исключения и разобранные примеры",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf("EGE" to "ЕГЭ","OGE" to "ОГЭ","rules" to "Правила").forEach{(key,title)->
                FilterChip(selected=mode==key,onClick={onState(state.selectMode(key))},label={Text(title)})
            }
        }}
        item{OutlinedTextField(query,{onState(state.editSearch(it))},label={Text(if(exam!=null)"Номер или тема задания" else "Найти правило")},placeholder={Text(if(exam!=null)"Например, 10 или приставки" else "Например, пре и при")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        if(exam!=null){
            item{Text("${exam.label} · ${exam.grades} · 2027. ${lessons.size} тем. Авторские объяснения по структуре экзамена, а не официальные КИМ.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
            if(lessons.isEmpty())item{Text("Нет подходящего задания в выбранном экзамене.")}
            items(lessons,key={"${exam.name}-${it.topic.number}"}){lesson->
                val key="${exam.name}-${lesson.topic.number}"
                OutlinedCard(onClick={onState(state.toggle(key))},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)){
                    Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                        Text("${exam.label} №${lesson.topic.number} · ${lesson.topic.title}",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Medium)
                        Text(lesson.topic.section,style=MaterialTheme.typography.bodySmall)
                        Text("Правила · исключения · примеры  ›",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }else{
            item{Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                listOf("all" to "Все","SPELLING" to "Орфография","PUNCTUATION" to "Запятые").forEach{(key,title)->
                    FilterChip(selected=section==key,onClick={onState(state.selectSection(key))},label={Text(title)})
                }
            }}
            if(entries.isEmpty())item{Text("Не найдено. Попробуйте другое слово.")}
            items(entries,key={it.key}){rule->
                OutlinedCard(onClick={onState(state.toggle(rule.key))},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)){
                    Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                        Text(rule.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Medium)
                        if(opened==rule.key){Text(rule.rule);Text("Пример",color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold);Text(rule.example)}
                        else Text(if(rule.section==LanguageReference.Section.SPELLING)"Орфография" else "Пунктуация",style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** A full lesson, not an expanded tile. The list keeps its scroll and search on Back. */
@Composable
private fun ExamTheoryLessonPage(exam:ExamKind,lesson:ExamTheory.Lesson,canPractice:Boolean,onBack:()->Unit,
    onPractice:(ExamKind,Int)->Unit) {
    var showReference by rememberSaveable { mutableStateOf(false) }
    var openSubtopic by rememberSaveable { mutableIntStateOf(0) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(onClick=onBack){Text("‹ К списку заданий")}
            Text("${exam.label} №${lesson.topic.number}",style=MaterialTheme.typography.labelLarge,
                color=MaterialTheme.colorScheme.primary)
            Text(lesson.topic.title,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            Text(lesson.topic.section,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { TheoryLessonSection("Как решать",listOf(lesson.guide.plan),numbered=false) }
        item { TheoryLessonSection("Основные правила",lesson.detail.rules,numbered=true) }
        item { TheoryLessonSection("Исключения и частые ошибки",lesson.detail.cautions,numbered=false) }
        item { TheoryLessonSection("Примеры с объяснениями",lesson.detail.examples,numbered=false) }
        if(lesson.topic.section!="Письменная часть") {
            item {
                FilledTonalButton(onClick={onPractice(exam,lesson.topic.number)},enabled=canPractice,
                    modifier=Modifier.fillMaxWidth()) { Text("Потренироваться · до 10 заданий") }
            }
        } else item {
            Text("Письменная часть доступна в полном варианте. Перед экзаменом сверяйте критерии ФИПИ.",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if(lesson.related.isNotEmpty()){
            item{
                Text("Подробные правила по подтемам",style=MaterialTheme.typography.titleMedium,
                    fontWeight=FontWeight.Bold)
            }
            lesson.related.forEach{subtopic->
                item(key="subtopic-${subtopic.id}"){
                    OutlinedCard(onClick={openSubtopic=if(openSubtopic==subtopic.id)0 else subtopic.id},
                        modifier=Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(14.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Text(subtopic.title,modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                            Text(if(openSubtopic==subtopic.id)"−" else "+",color=MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if(openSubtopic==subtopic.id){
                    item(key="subtopic-${subtopic.id}-rules"){TheoryLessonSection("Правила",subtopic.detail.rules,true)}
                    item(key="subtopic-${subtopic.id}-cautions"){TheoryLessonSection("Исключения и частые ошибки",subtopic.detail.cautions,false)}
                    item(key="subtopic-${subtopic.id}-examples"){TheoryLessonSection("Примеры с объяснениями",subtopic.detail.examples,false)}
                }
            }
        }
        val rules=lesson.rules()
        if(rules.isNotEmpty()){
            item {
                OutlinedButton(onClick={showReference=!showReference},modifier=Modifier.fillMaxWidth()) {
                    Text(if(showReference)"Скрыть краткий справочник" else "Ещё правила · ${rules.size}")
                }
            }
            if(showReference)items(rules,key={ "rule-${it.key}" }){rule->
                TheoryLessonSection(rule.title,listOf(rule.rule,rule.example),numbered=false)
            }
        }
        item {
            Text("Авторский учебный материал. Сверяйте редкие словарные случаи с академическим справочником и нормативным словарём; требования экзамена — с ФИПИ.",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TheoryLessonSection(title:String,points:List<String>,numbered:Boolean) {
    OutlinedCard(modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(15.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold,
                color=MaterialTheme.colorScheme.primary)
            points.forEachIndexed { index, point ->
                Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
                    if(points.size>1)Text(if(numbered)"${index+1}." else "•",
                        style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                    Text(point,style=MaterialTheme.typography.bodyLarge,modifier=Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun AssignDialog(title:String,link:String,onClose:()->Unit,onCreated:(CloudHomework)->Unit){
    var email by rememberSaveable{mutableStateOf("")}
    var explain by rememberSaveable{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    AlertDialog(onDismissRequest={if(!busy)onClose()},title={Text("Назначить ученику")},text={
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)){
            Text("Работа: $title. Ответы видит только назначивший её учитель; ключи ученику не показываются.")
            if(!CloudAssignments.signedIn())Text("Для отправки войдите через Google в настройках.",color=MaterialTheme.colorScheme.error)
            OutlinedTextField(email,{email=it.take(221);error=""},enabled=!busy,modifier=Modifier.fillMaxWidth(),
                label={Text("Google-почта ученика")},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email))
            Row(verticalAlignment=Alignment.CenterVertically){
                Checkbox(explain,{explain=it},enabled=!busy)
                Column{Text("Требовать объяснение",fontWeight=FontWeight.Medium);Text("Ученик обосновывает каждый непустой ответ.",style=MaterialTheme.typography.bodySmall)}
            }
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    },confirmButton={TextButton(enabled=email.isNotBlank()&&!busy&&CloudAssignments.signedIn(),onClick={
        busy=true;error=""
        scope.launch{
            val result=runCatching{CloudAssignments.create(title,email.trim().lowercase(java.util.Locale.ROOT),link,explain)}
            result.onSuccess(onCreated).onFailure{error=CloudAssignments.message(it)}
            busy=false
        }
    }){Text("Назначить")}},dismissButton={TextButton(onClick=onClose,enabled=!busy){Text("Отмена")}})
}

@Composable
internal fun HomeworkInbox(asTeacher:Boolean,onBack:()->Unit,onOpen:(CloudHomework)->Unit){
    BackHandler(onBack=onBack)
    val scope=rememberCoroutineScope()
    var revision by remember{mutableIntStateOf(0)}
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var works by remember{mutableStateOf(emptyList<CloudHomework>())}
    var viewing by remember{mutableStateOf<CloudHomework?>(null)}
    LaunchedEffect(revision,asTeacher){
        loading=true;error=""
        runCatching{CloudAssignments.list(asTeacher)}.onSuccess{works=it}.onFailure{error=CloudAssignments.message(it);works=emptyList()}
        loading=false
    }
    val item=viewing
    if(item!=null&&asTeacher){
        HomeworkReview(item,onBack={viewing=null},onReviewed={viewing=null;revision++});return
    }
    if(item!=null&&!asTeacher){
        AlertDialog(onDismissRequest={viewing=null},title={Text(item.title)},text={Text(
            if(item.status=="reviewed")"Отзыв учителя\n\n"+item.feedback else "Работа отправлена. Учитель ещё не завершил проверку."
        )},confirmButton={TextButton(onClick={viewing=null}){Text("Закрыть")}})
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{
            Row(verticalAlignment=Alignment.CenterVertically){
                TextButton(onClick=onBack){Text("‹ Назад")}
                Text(if(asTeacher)"Отправленные работы" else "Мои задания",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                TextButton(onClick={revision++},enabled=!loading){Text("Обновить")}
            }
            Text(if(asTeacher)"Проверяйте ответы, объяснения и письменную часть." else "Откройте назначенную работу или прочитайте отзыв учителя.",style=MaterialTheme.typography.bodyMedium)
        }
        if(loading)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(error.isNotBlank())item{Text(error,color=MaterialTheme.colorScheme.error)}
        if(!loading&&error.isBlank()&&works.isEmpty())item{Text("Пока нет работ.")}
        items(works,key={it.id}){work->
            OutlinedCard(onClick={if(!asTeacher&&work.status=="new")onOpen(work)else viewing=work},modifier=Modifier.fillMaxWidth()){
                Column(Modifier.fillMaxWidth().padding(13.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    Text(work.title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                    if(asTeacher)Text(work.studentEmail,style=MaterialTheme.typography.bodySmall)
                    Text(when(work.status){"new"->"Ожидает решения";"submitted"->"Сдана · ждёт проверки";"reviewed"->"Проверена";else->"Неизвестный статус"},color=MaterialTheme.colorScheme.primary)
                    if(work.explain)Text("С объяснением ответов",style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun HomeworkReview(work:CloudHomework,onBack:()->Unit,onReviewed:()->Unit){
    BackHandler(onBack=onBack)
    val scope=rememberCoroutineScope()
    var feedback by rememberSaveable(work.id){mutableStateOf(work.feedback)}
    var error by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var review by remember{mutableStateOf<Pair<List<ExamQuestion>,HomeworkReport>?>(null)}
    LaunchedEffect(work.id){
        if(work.status!="new")withContext(Dispatchers.Default){runCatching{
            val questions=AssignmentLink.decode(work.link,ExamBank::find).second
            val report=HomeworkReport.parse(work.report)
            require(report.answers.map{it.id}==questions.map{it.id})
            questions to report
        }}.onSuccess{review=it}.onFailure{error="Ответы не совпадают с текущей версией банка или отчёт повреждён. Не выставляйте оценку автоматически."}
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        item{
            TextButton(onClick=onBack){Text("‹ Назад")}
            Text(work.title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Text(work.studentEmail)
            if(work.status=="new")Text("Ученик ещё не отправил ответы.")
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        }
        review?.let{ (questions,report)->
            val presentation=ExamResultPresentation(questions,true)
            val written=presentation.writtenReview(report.written)
            item{Text("Тестовая часть: "+questions.indices.count{questions[it].isCorrect(report.answers[it].answer)}+" из "+questions.size,
                style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                Text("Объяснения учитель оценивает самостоятельно. Это не экзаменационный балл.",style=MaterialTheme.typography.bodySmall)
                if(written.rows.isNotEmpty()||written.malformed)Text("Письменная часть не входит в этот результат и проверяется учителем.",style=MaterialTheme.typography.bodySmall)}
            items(questions.indices.toList(),key={it}){i->
                val q=questions[i];val a=report.answers[i]
                Card(Modifier.fillMaxWidth()){
                    Column(Modifier.padding(13.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text(presentation.detailLabel(i),fontWeight=FontWeight.Bold);Text(q.display())
                        Text("Ответ: "+a.answer.ifBlank{"—"});Text("Ключ: "+q.answer,color=MaterialTheme.colorScheme.primary)
                        Text("Объяснение ученика: "+a.explanation.ifBlank{"—"})
                    }
                }
            }
            if(written.rows.isNotEmpty()||written.malformed)item{
                Text("Письменная часть",fontWeight=FontWeight.Bold)
                written.rows.forEach{row->
                    Text("№ ${row.number} · ${row.title}",fontWeight=FontWeight.SemiBold)
                    Text(row.displayedAnswer())
                }
                if(written.malformed){
                    Text("Число письменных ответов не совпадает с вариантом. Не удалось сопоставить их с заданиями.",color=MaterialTheme.colorScheme.error)
                    if(written.unmatched.isNotEmpty())Text("Полученные ответы без привязки к номеру:",style=MaterialTheme.typography.bodySmall)
                    written.unmatched.forEachIndexed{i,value->Text("Запись ${i+1}: "+value.ifBlank{"—"})}
                }
            }
        }
        if(work.status=="submitted")item{
            OutlinedTextField(feedback,{feedback=it.take(2000)},label={Text("Отзыв и оценка учителя")},modifier=Modifier.fillMaxWidth(),minLines=3,enabled=!busy)
            Button(enabled=feedback.isNotBlank()&&!busy,onClick={
                busy=true;error=""
                scope.launch{runCatching{CloudAssignments.review(work.id,feedback)}.onSuccess{onReviewed()}.onFailure{error=CloudAssignments.message(it)};busy=false}
            },modifier=Modifier.fillMaxWidth()){Text(if(busy)"Отправляем…" else "Завершить проверку")}
        }
        if(work.status=="reviewed")item{Text("Отзыв учителя",fontWeight=FontWeight.Bold);Text(work.feedback)}
    }
}
