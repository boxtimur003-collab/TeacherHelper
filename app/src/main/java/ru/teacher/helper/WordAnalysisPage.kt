package ru.teacher.helper

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One selected word, independent from the text worksheet. No automatic network lookup. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WordAnalysisPage(query:String,onQuery:(String)->Unit,ready:Boolean,modifier:Modifier){
    val context=LocalContext.current
    val focus=LocalFocusManager.current
    val scope=rememberCoroutineScope()
    var mode by rememberSaveable{mutableStateOf(WordTool.MORPHOLOGY)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    val word=Wiktionary.normalizeWord(query)
    // Only the active spelling survives mode changes. Query changes and leaving this page
    // discard the in-memory results; no background requests or persistent cache.
    var results by remember(word){mutableStateOf(WordAnalysisResults(word))}
    fun openLink(url:String?,expectedHost:String){
        if(url==null)return
        val uri=Uri.parse(url)
        if(uri.scheme!="https"||uri.host!=expectedHost){
            message="Недоступная ссылка.";return
        }
        runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,uri))}
            .onFailure{message="Не удалось открыть браузер."}
    }
    fun lookupLocal(){
        val chosen=word ?: return
        if(busy||!ready)return
        busy=true;results=results.copy(local=null,yoAlternative=null);message="";focus.clearFocus()
        scope.launch{
            try{val response=withContext(Dispatchers.IO){Morphology.analyze(chosen)};results=results.copy(local=response)}
            catch(e:CancellationException){throw e}
            catch(_:Exception){message="Локальный разбор недоступен."}
            finally{busy=false}
        }
    }
    fun lookupYo(candidate:String){
        if(busy||!ready||!results.canSelectYo(candidate))return
        // Explicit click only. Keep the original query and local result unchanged.
        busy=true;results=results.copy(yoAlternative=null);message="";focus.clearFocus()
        scope.launch{
            try{
                val response=withContext(Dispatchers.IO){Morphology.analyze(candidate)}
                val updated=results.withYoResult(response)
                if(updated.yoAlternative==null)message="Не удалось открыть выбранное написание с ё."
                else results=updated
            }
            catch(e:CancellationException){throw e}
            catch(_:Exception){message="Локальный разбор выбранного варианта недоступен."}
            finally{busy=false}
        }
    }
    fun lookupOnline(){
        val chosen=word ?: return
        if(busy)return
        busy=true;results=results.copy(online=null);message="";focus.clearFocus()
        scope.launch{
            try{val response=withContext(Dispatchers.IO){Wiktionary.lookup(chosen)};results=results.copy(online=response)}
            catch(e:CancellationException){throw e}
            catch(_:Exception){message="Не удалось получить ответ Викисловаря."}
            finally{busy=false}
        }
    }

    LazyColumn(modifier.fillMaxWidth(),contentPadding=PaddingValues(16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{
            Text("Разбор слова",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            Text("Введите одно слово или выделите его в задании. Черновик задания не изменится.",
                style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(query,{value->
                if(value.length<=128&&!busy){onQuery(value);results=results.forWord(Wiktionary.normalizeWord(value));message=""}
            },modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=!busy,
                label={Text("Одно русское слово")},placeholder={Text("Например, подоконник")},
                isError=query.isNotBlank()&&word==null,shape=RoundedCornerShape(14.dp))
            if(query.isNotBlank()&&word==null)Text("Нужно одно слово, без предложения или ссылки.",
                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        }
        item{
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                WordTool.entries.forEach{option->
                    FilterChip(selected=mode==option,enabled=!busy,onClick={
                        if(mode!=option){mode=option;message=""}
                    },label={Text(option.title)})
                }
            }
        }
        item{
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                when(mode){
                    WordTool.MORPHOLOGY->{
                        Text("Часть речи, начальная форма и грамматические признаки — только те, которые подтверждает источник.",
                            style=MaterialTheme.typography.bodyMedium)
                        Button(onClick={lookupLocal()},enabled=word!=null&&ready&&!busy,
                            modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Разобрать без интернета")}
                        if(!ready)Text("Локальный словарь ещё не готов.",style=MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick={lookupOnline()},enabled=word!=null&&!busy,
                            modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(results.onlineAction("Уточнить в Викисловаре"))}
                        Text("По кнопке Викисловаря отправляется только введённое слово.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    WordTool.MORPHEMES->{
                        Text("Приставка, корень, суффикс и окончание из явного словарного разбора. Если в статье их нет, приложение не выдумывает состав.",
                            style=MaterialTheme.typography.bodyMedium)
                        Button(onClick={lookupOnline()},enabled=word!=null&&!busy,
                            modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(results.onlineAction("Найти разбор в Викисловаре"))}
                        Text("Нужен интернет. В словарь отправляется только введённое слово.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    WordTool.WIKTIONARY->{
                        Text("Проверить наличие русского раздела словарной статьи. Это дополнительный источник, а не окончательная проверка правописания.",
                            style=MaterialTheme.typography.bodyMedium)
                        Button(onClick={lookupOnline()},enabled=word!=null&&!busy,
                            modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(results.onlineAction("Проверить в Викисловаре"))}
                        Text("По нажатию отправляется только введённое слово.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    WordTool.GRAMOTA->{
                        Text("Нормативные словари Грамоты. Откроется официальный результат поиска по этому слову в браузере.",
                            style=MaterialTheme.typography.bodyMedium)
                        Button(onClick={
                            val chosen=word ?: return@Button
                            message=""
                            openLink(ReferenceLookup.url(ReferenceLookup.Source.GRAMOTA,chosen),"gramota.ru")
                        },enabled=word!=null&&!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){
                            Text("Проверить на Грамоте.ру")
                        }
                        Text("Внутри приложения результат не оценивается: сверяйте норму на самой Грамоте.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if(!busy && results.onlineFor(mode)?.status==Wiktionary.Status.FOUND){
                    Text("Ответ уже получен для этого слова. Переключайте виды разбора без повторного запроса.",
                        style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(busy){
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Проверяю…",style=MaterialTheme.typography.bodySmall)
                }
                if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
            }
        }
        results.localFor(mode)?.let{result->
            item{
                OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)){
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("Локальный словарь",fontWeight=FontWeight.SemiBold)
                        SelectionContainer{Text(result.render(),style=MaterialTheme.typography.bodyMedium)}
                        if(result.yoSuggestions.isNotEmpty()){
                            Text("Точной формы в полном словаре нет. Отдельно найдены написания с ё. Если вы имели в виду одно из них, выберите его разбор. Исходное слово и текст задания не изменятся.",
                                style=MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                result.yoSuggestions.forEach{candidate->
                                    SuggestionChip(onClick={lookupYo(candidate)},enabled=ready&&!busy,
                                        label={Text("Разобрать «$candidate»")})
                                }
                            }
                        }
                        if(result.status==Morphology.Status.AVAILABLE){
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                TextButton(onClick={openLink(Morphology.SOURCE_URL,"opencorpora.org")}){Text("OpenCorpora")}
                                TextButton(onClick={openLink(Morphology.LICENSE_URL,"creativecommons.org")}){Text("Лицензия")}
                            }
                        }
                    }
                }
            }
        }
        results.yoFor(mode)?.let{alternative->
            item{
                OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)){
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("Выбранное написание с ё · ${alternative.word}",fontWeight=FontWeight.SemiBold)
                        Text("Разбор относится только к варианту «${alternative.word}». Исходное слово «${results.local?.word.orEmpty()}» оставлено без изменения.",
                            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        SelectionContainer{Text(alternative.render(),style=MaterialTheme.typography.bodyMedium)}
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            TextButton(onClick={openLink(Morphology.SOURCE_URL,"opencorpora.org")}){Text("OpenCorpora")}
                            TextButton(onClick={openLink(Morphology.LICENSE_URL,"creativecommons.org")}){Text("Лицензия")}
                        }
                    }
                }
            }
        }
        results.onlineFor(mode)?.let{result->
            item{
                OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp)){
                    Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text("Викисловарь · ${result.word}",fontWeight=FontWeight.SemiBold)
                        Text(when(result.status){
                            Wiktionary.Status.FOUND->"Русский раздел найден."
                            Wiktionary.Status.NO_RUSSIAN_ENTRY->"Статья есть, русский раздел не найден."
                            Wiktionary.Status.NOT_FOUND->"Статья по этому слову не найдена."
                            Wiktionary.Status.NETWORK_ERROR->"Не удалось проверить Викисловарь."
                            Wiktionary.Status.INVALID_INPUT->"Нужно одно русское слово."
                        },style=MaterialTheme.typography.titleMedium)
                        if(result.diagnostic.isNotBlank())Text(result.diagnostic,style=MaterialTheme.typography.bodySmall)
                        if(result.status==Wiktionary.Status.FOUND&&mode==WordTool.MORPHOLOGY){
                            if(result.morphology.isEmpty())Text("Явные морфологические сведения не найдены в доступном формате. Откройте статью.",style=MaterialTheme.typography.bodyMedium)
                            else result.morphology.forEachIndexed{index,fact->
                                Text("Вариант ${index+1}",style=MaterialTheme.typography.labelLarge)
                                SelectionContainer{Text(fact,style=MaterialTheme.typography.bodyMedium)}
                            }
                        }
                        if(result.status==Wiktionary.Status.FOUND&&mode==WordTool.MORPHEMES&&result.analyses.isEmpty())
                            Text("Явный разбор по составу не найден. Откройте статью и проверьте вручную.",style=MaterialTheme.typography.bodyMedium)
                        if(result.status==Wiktionary.Status.FOUND&&mode==WordTool.MORPHEMES){
                            result.analyses.forEachIndexed{index,analysis->
                                Text("Вариант ${index+1}",style=MaterialTheme.typography.labelLarge)
                                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                    analysis.segments.forEach{segment->
                                        Surface(shape=RoundedCornerShape(8.dp),color=MaterialTheme.colorScheme.secondaryContainer){
                                            Column(Modifier.padding(horizontal=10.dp,vertical=6.dp)){
                                                Text(segment.text, fontWeight=FontWeight.SemiBold)
                                                Text(segment.kind,style=MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                }
                                analysis.sourceNote?.takeIf{it.isNotBlank()}?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
                            }
                        }
                        // A dictionary entry does not prove that the selected inflection is correct in context.
                        Text("Отсутствие статьи не означает ошибку. Викисловарь редактируется сообществом.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        result.articleUrl?.let{url->
                            OutlinedButton(onClick={openLink(url,"ru.wiktionary.org")},modifier=Modifier.fillMaxWidth()){Text("Открыть статью")}
                        }
                        result.revisionUrl?.let{url->
                            TextButton(onClick={openLink(url,"ru.wiktionary.org")}){Text("Версия источника")}
                        }
                        if(result.analyses.isNotEmpty()||result.morphology.isNotEmpty()){
                            Text("Сведения из Викисловаря, авторы статьи · CC BY-SA.",style=MaterialTheme.typography.labelSmall)
                            TextButton(onClick={openLink(Wiktionary.LICENSE_URL,"creativecommons.org")}){Text("Лицензия")}
                        }
                    }
                }
            }
        }
    }
}
