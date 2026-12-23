package ru.teacher.helper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF20233B)
private val Lavender = Color(0xFF6457C2)
private val Teal = Color(0xFF187E79)
private val Berry = Color(0xFFAE4B79)
private val Amber = Color(0xFFA96121)
internal val accents = listOf("indigo" to Lavender, "teal" to Teal, "berry" to Berry)

@Composable
fun TeacherTheme(dark: Boolean, accent: String, content: @Composable () -> Unit) {
    val chosen = accents.firstOrNull { it.first == accent }?.second ?: Lavender
    val darkPrimary = when (accent) { "teal" -> Color(0xFF79D8D0); "berry" -> Color(0xFFFFB2D3); else -> Color(0xFFC9C0FF) }
    val primaryContainer = when (accent) { "teal" -> Color(0xFFD8F4EF); "berry" -> Color(0xFFFFE1ED); else -> Color(0xFFE9E4FF) }
    val colors = if (dark) darkColorScheme(
        primary=darkPrimary, onPrimary=Color(0xFF201B38), primaryContainer=when(accent) { "teal" -> Color(0xFF234441); "berry" -> Color(0xFF512C43); else -> Color(0xFF403566) },
        onPrimaryContainer=darkPrimary, secondary=Color(0xFFA7DAD1), secondaryContainer=Color(0xFF253F40),
        background=Color(0xFF10121B), onBackground=Color(0xFFF0EFF8), surface=Color(0xFF191C28), onSurface=Color(0xFFF0EFF8),
        surfaceVariant=Color(0xFF272B3D), onSurfaceVariant=Color(0xFFB9BCD0), outline=Color(0xFF74788F),
        outlineVariant=Color(0xFF33384A), tertiary=Color(0xFFFFC48D), error=Color(0xFFFFB4AB)
    ) else lightColorScheme(
        primary=chosen, onPrimary=Color.White, primaryContainer=primaryContainer, onPrimaryContainer=Ink,
        secondary=Teal, secondaryContainer=Color(0xFFD8F2ED), onSecondaryContainer=Color(0xFF123D39),
        background=Color(0xFFF7F7FC), onBackground=Ink, surface=Color.White, onSurface=Ink,
        surfaceVariant=Color(0xFFF0F0F7), onSurfaceVariant=Color(0xFF575D73), outline=Color(0xFF85899D),
        outlineVariant=Color(0xFFDFE1EB), tertiary=Amber, tertiaryContainer=Color(0xFFFFE9CF), error=Color(0xFFBA384B)
    )
    MaterialTheme(colorScheme=colors, shapes=Shapes(
        small=RoundedCornerShape(12.dp), medium=RoundedCornerShape(18.dp), large=RoundedCornerShape(24.dp), extraLarge=RoundedCornerShape(30.dp)
    ), content=content)
}

/** A single consistent hand-drawn vector icon set, never platform emoji. */
@Composable
fun TeacherIcon(id: Int, modifier: Modifier = Modifier.size(24.dp), selected: Boolean = false, tint: Color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun p(x: Float,y: Float)=Offset(x*u,y*u)
        fun line(x1: Float,y1: Float,x2: Float,y2: Float) = drawLine(tint,p(x1,y1),p(x2,y2),1.8f*u,StrokeCap.Round)
        fun rect(x: Float,y: Float,w: Float,h: Float,r: Float=2f) = drawRoundRect(tint,p(x,y),Size(w*u,h*u),CornerRadius(r*u),style=Stroke(1.7f*u))
        when (id) {
            0 -> { line(3f,10f,12f,3.8f);line(12f,3.8f,21f,10f); line(5.5f,9f,5.5f,20f);line(18.5f,9f,18.5f,20f);line(5.5f,20f,10f,20f);line(14f,20f,18.5f,20f);rect(10f,13.5f,4f,6.5f,1f) }
            4 -> { rect(3f,6f,18f,13f,2f);line(8f,6f,9.5f,3.5f);line(9.5f,3.5f,14.5f,3.5f);line(14.5f,3.5f,16f,6f);drawCircle(tint,3.7f*u,p(12f,12.5f),style=Stroke(1.7f*u)) }
            16 -> { rect(5f,3f,14f,18f);line(8f,8f,10f,10f);line(10f,10f,13f,6.5f);line(14.5f,9f,16.5f,9f);line(8f,14f,16.5f,14f);line(8f,17f,14f,17f) }
            17 -> { rect(3f,5f,16f,14f);line(7f,9f,15f,9f);line(7f,13f,11f,13f);line(18f,19f,22f,12f);line(15.5f,20f,18f,19f) }
            18 -> { rect(3.5f,4f,17f,13f,3f);line(7f,17f,7f,21f);line(7f,21f,12f,17f);line(12f,7f,12f,14f);line(8.5f,10.5f,15.5f,10.5f);drawCircle(tint,0.9f*u,p(17f,7.5f)) }
            1 -> { drawCircle(tint,7f*u,p(12f,12f),style=Stroke(1.8f*u));drawCircle(tint,2.7f*u,p(12f,12f),style=Stroke(1.6f*u));line(12f,2f,12f,5f);line(12f,19f,12f,22f);line(2f,12f,5f,12f);line(19f,12f,22f,12f) }
            else -> { line(14f,5f,7f,12f);line(7f,12f,14f,19f) }
        }
    }
}

@Composable
internal fun SectionHeader(title: String, subtitle: String, onBack: ()->Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        FilledTonalIconButton(onClick=onBack, modifier=Modifier.semantics { contentDescription="Назад" }) { TeacherIcon(-1) }
        Column(Modifier.weight(1f)) {
            Text(title, style=MaterialTheme.typography.headlineSmall, fontWeight=FontWeight.Bold)
            if (subtitle.isNotBlank()) Text(subtitle, style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Dashboard(ready: Boolean, progress: Int, error: String, update: Boolean, open: (Int) -> Unit, retry: ()->Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp, vertical=14.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TeacherHelper", fontSize=26.sp, fontWeight=FontWeight.ExtraBold, letterSpacing=(-1).sp)
                Text("РУССКИЙ ЯЗЫК", fontSize=11.sp, fontWeight=FontWeight.SemiBold, letterSpacing=1.6.sp, color=colors.onSurfaceVariant)
            }
            FilledTonalIconButton(onClick={open(1)}, modifier=Modifier.semantics { contentDescription="Настройки" }) { TeacherIcon(1) }
        }
        Surface(shape=RoundedCornerShape(26.dp), color=Color(0xFF302B65), modifier=Modifier.fillMaxWidth()) {
            Row(Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF302B65),Color(0xFF6754B6)))).padding(21.dp), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("Учёба в твоём ритме", fontSize=24.sp, lineHeight=29.sp, fontWeight=FontWeight.Bold, color=Color.White)
                    Text("Сфотографируй задание, проверь себя или составь свой вариант.", fontSize=13.sp, lineHeight=18.sp, color=Color(0xFFE7E0FF))
                    Surface(color=Color.White.copy(alpha=.15f), shape=RoundedCornerShape(20.dp)) {
                        Text(if(ready) "●  Словари готовы" else "Подготовка словарей…", Modifier.padding(horizontal=10.dp, vertical=5.dp), color=Color.White, fontSize=11.sp)
                    }
                }
                Box(Modifier.size(66.dp).background(Color.White.copy(alpha=.12f), RoundedCornerShape(22.dp)), contentAlignment=Alignment.Center) { TeacherIcon(4, Modifier.size(37.dp), tint=Color.White) }
            }
        }
        if(!ready && error.isBlank()) LinearProgressIndicator(progress={progress.coerceIn(0,100)/100f},modifier=Modifier.fillMaxWidth().height(5.dp).clip(CircleShape))
        if(error.isNotBlank()) Card(colors=CardDefaults.cardColors(containerColor=colors.errorContainer)) {
            Column(Modifier.padding(12.dp)) { Text("Словари не загрузились: $error", color=colors.onErrorContainer); TextButton(onClick=retry){Text("Повторить")} }
        }
        if(update) Surface(shape=RoundedCornerShape(16.dp),color=colors.primaryContainer,modifier=Modifier.fillMaxWidth().clickable { open(1) }) {
            Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically) { Text("Доступно обновление",modifier=Modifier.weight(1f),fontWeight=FontWeight.SemiBold);Text("Открыть ›",color=colors.primary) }
        }
        Text("Инструменты",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        FeatureCard(4,"Мультитул","Фото, текст и проверка по словарю", "БЕЗ ИНТЕРНЕТА",Lavender) {open(4)}
        FeatureCard(16,"Подготовка","ОГЭ и ЕГЭ: задания, темы, варианты", "ПРАКТИКА",Teal){open(16)}
        FeatureCard(17,"Конструктор учителя","Соберите вариант и ключ ответов", "МАТЕРИАЛЫ",Amber){open(17)}
        FeatureCard(18,"ИИ-помощник","Отдельный чат, объяснения и идеи", "ЛОКАЛЬНЫЙ ИИ",Berry){open(18)}
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun FeatureCard(id: Int,title: String,description: String,tag: String,accent: Color,onClick: ()->Unit) {
    val colors=MaterialTheme.colorScheme
    OutlinedCard(onClick=onClick,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(21.dp),colors=CardDefaults.outlinedCardColors(containerColor=colors.surface)) {
        Row(Modifier.padding(15.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha=.14f)),contentAlignment=Alignment.Center){ TeacherIcon(id,Modifier.size(27.dp),tint=if (colors.background.red < .3f) colors.onSurface else accent) }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text(tag,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=.9.sp,color=colors.onSurfaceVariant)
                Text(title,fontSize=19.sp,fontWeight=FontWeight.Bold)
                Text(description,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            Text("›",fontSize=27.sp,color=colors.onSurfaceVariant)
        }
    }
}
