package ru.teacher.helper

import android.content.Context

internal object ExamAssets {
    private var attempted=false
    /** Call on a worker before the first access to ExamBank.questions. */
    @Synchronized fun prepare(context:Context){
        if(attempted)return
        attempted=true
        runCatching { context.assets.open("exam-bank-v1.snapshot").use {
            ExamBank.installPrepared(ExamSnapshot.read(it))
        } }.onFailure { android.util.Log.w("TeacherExam","Prepared bank unavailable; using local source",it) }
    }
}
