package ru.teacher.helper

internal enum class WordTool(val title:String){
    MORPHOLOGY("Морфологический"),
    MORPHEMES("Морфемный"),
    WIKTIONARY("Викисловарь"),
    GRAMOTA("Грамота.ру")
}

/** Results from one explicit lookup session; never persisted, fetched or reused for another spelling. */
internal data class WordAnalysisResults(
    val word:String?,
    val local:Morphology.Result?=null,
    val online:Wiktionary.Result?=null,
    val yoAlternative:Morphology.Result?=null,
){
    fun forWord(chosen:String?):WordAnalysisResults = if(chosen==word)this else WordAnalysisResults(chosen)
    fun localFor(tool:WordTool):Morphology.Result? = local.takeIf{tool==WordTool.MORPHOLOGY}
    fun canSelectYo(candidate:String):Boolean = local?.yoSuggestions?.contains(candidate)==true
    fun withYoResult(response:Morphology.Result):WordAnalysisResults =
        if(canSelectYo(response.word)&&response.status==Morphology.Status.AVAILABLE)copy(yoAlternative=response) else this
    fun yoFor(tool:WordTool):Morphology.Result? = yoAlternative.takeIf{tool==WordTool.MORPHOLOGY}

    fun onlineFor(tool:WordTool):Wiktionary.Result? = online.takeIf{tool!=WordTool.GRAMOTA}
    fun onlineAction(default:String):String = when(online?.status){
        null -> default
        Wiktionary.Status.NETWORK_ERROR, Wiktionary.Status.INVALID_INPUT -> "Повторить запрос Викисловаря"
        else -> "Обновить ответ Викисловаря"
    }
}
