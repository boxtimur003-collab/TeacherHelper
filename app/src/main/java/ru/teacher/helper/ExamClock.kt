package ru.teacher.helper

import java.util.Locale

/** Training clock, preserving absolute deadlines through recreation; never relies on frame count. */
internal object ExamClock {
    fun durationMillis(exam:ExamKind):Long = (if(exam==ExamKind.OGE)235L else 210L)*60_000L
    fun remaining(endElapsed:Long, endWall:Long, elapsed:Long, wall:Long):Long =
        minOf(endElapsed-elapsed,endWall-wall).coerceAtLeast(0L)
    fun format(millis:Long):String {
        val seconds=(millis.coerceAtLeast(0L)+999L)/1000L
        return String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60)
    }
}
