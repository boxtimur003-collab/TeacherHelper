package ru.teacher.helper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
internal val accents = listOf(
    "indigo" to Lavender, "teal" to Teal, "berry" to Berry,
    "blue" to Color(0xFF3B6599), "olive" to Color(0xFF667236),
    "rose" to Color(0xFFA34B4C), "amber" to Color(0xFF92591E), "slate" to Color(0xFF495D71),
)
internal fun accentName(key:String)=when(key){
    "teal"->"Мята";"berry"->"Ягодный";"blue"->"Небо";"olive"->"Оливковый"
    "rose"->"Роза";"amber"->"Песочный";"slate"->"Графит";else->"Индиго"
}

internal data class WallpaperPalette(val id:String,val name:String,val light:Color,val dark:Color)
internal val wallpapers=listOf(
    WallpaperPalette("plain","Спокойный",Color(0xFFF7F7FC),Color(0xFF10121B)),
    WallpaperPalette("paper","Бумага",Color(0xFFFAF5EB),Color(0xFF211E19)),
    WallpaperPalette("grove","Лес",Color(0xFFEAF2EB),Color(0xFF16221B)),
    WallpaperPalette("sea","Море",Color(0xFFE8F2F6),Color(0xFF14232D)),
    WallpaperPalette("mist","Туман",Color(0xFFF1F2F3),Color(0xFF1F252B)),
    WallpaperPalette("lavender","Лаванда",Color(0xFFF1EDF7),Color(0xFF201D2A)),
    WallpaperPalette("peach","Персик",Color(0xFFF9EDE7),Color(0xFF2A201D)),
    WallpaperPalette("night","Ночной город",Color(0xFFE9EDF3),Color(0xFF141B2A)),
)

@Composable
fun TeacherTheme(dark: Boolean, accent: String, wallpaper: String = "plain", fontScale:Float=1f, liveMotion:Boolean=false, content: @Composable () -> Unit) {
    val chosen = accents.firstOrNull { it.first == accent }?.second ?: Lavender
    val darkPrimary = lerp(chosen,Color.White,.57f)
    val primaryContainer=lerp(chosen,Color.White,.84f)
    val bg=wallpapers.firstOrNull{it.id==wallpaper}?.let{ if(dark)it.dark else it.light } ?: if(dark)Color(0xFF10121B) else Color(0xFFF7F7FC)
    val surface=if(dark)lerp(bg,Color.White,.055f) else lerp(bg,Color.White,.82f)
    val surfaceVariant=if(dark)lerp(bg,Color.White,.115f) else lerp(bg,Color(0xFFB5B5C4),.15f)
    val colors = liveTheme(wallpaper)?.scheme() ?: if (dark) darkColorScheme(
        primary=darkPrimary, onPrimary=Color(0xFF14161B), primaryContainer=lerp(bg,darkPrimary,.23f),
        onPrimaryContainer=darkPrimary, secondary=Color(0xFFA7DAD1), secondaryContainer=lerp(bg,Color(0xFFA7DAD1),.18f),
        background=bg, onBackground=Color(0xFFF0EFF8), surface=surface, onSurface=Color(0xFFF0EFF8),
        surfaceVariant=surfaceVariant, onSurfaceVariant=Color(0xFFBFC2D1), outline=Color(0xFF8A8D9F),
        outlineVariant=lerp(bg,Color.White,.16f), tertiary=Color(0xFFFFC48D), error=Color(0xFFFFB4AB)
    ) else lightColorScheme(
        primary=chosen, onPrimary=Color.White, primaryContainer=primaryContainer, onPrimaryContainer=Ink,
        secondary=Teal, secondaryContainer=Color(0xFFD8F2ED), onSecondaryContainer=Color(0xFF123D39),
        background=bg, onBackground=Ink, surface=surface, onSurface=Ink,
        surfaceVariant=surfaceVariant, onSurfaceVariant=Color(0xFF575D73), outline=Color(0xFF85899D),
        outlineVariant=lerp(bg,Color(0xFF8D92A1),.22f), tertiary=Amber, tertiaryContainer=Color(0xFFFFE9CF), error=Color(0xFFBA384B)
    )
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * saneFontScale(fontScale))) {
        MaterialTheme(colorScheme=colors, shapes=Shapes(
            small=RoundedCornerShape(12.dp), medium=RoundedCornerShape(16.dp), large=RoundedCornerShape(20.dp), extraLarge=RoundedCornerShape(24.dp)
        )) {
            Wallpaper(wallpaper,dark,liveMotion,content)
        }
    }
}

@Composable
private fun Wallpaper(id:String,dark:Boolean,liveMotion:Boolean,content:@Composable ()->Unit){
    val ctx=LocalContext.current
    val bg=MaterialTheme.colorScheme.background
    val bitmap by produceState<ImageBitmap?>(null,id){
        value=null
        if(id.startsWith("photo:")) value=withContext(Dispatchers.IO){
            runCatching { PersonalWallpaper.load(ctx)?.asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.fillMaxSize().background(bg)){
        val preset=liveTheme(id)
        val img=bitmap
        if(preset!=null){
            LivingBackdrop(preset,liveMotion,Modifier.matchParentSize())
        } else if(img!=null){
            Image(img,contentDescription=null,modifier=Modifier.matchParentSize(),contentScale=ContentScale.Crop)
            Box(Modifier.matchParentSize().background(bg.copy(alpha=if(dark).78f else .88f)))
        } else if(id!="plain"){
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                lerp(bg,if(dark)Color.Black else Color.White,.25f),bg,lerp(bg,if(dark)Color.White else Color.Black,.04f)
            ))))
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground,content=content)
    }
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
        Surface(shape=RoundedCornerShape(20.dp), color=colors.primaryContainer, modifier=Modifier.fillMaxWidth()) {
            Row(Modifier.padding(18.dp), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("Учёба в твоём ритме", fontSize=22.sp, lineHeight=27.sp, fontWeight=FontWeight.Bold, color=colors.onPrimaryContainer)
                    Text("Сфотографируй задание, проверь себя или составь свой вариант.", fontSize=13.sp, lineHeight=18.sp, color=colors.onPrimaryContainer)
                    Surface(color=colors.surface.copy(alpha=.72f), shape=RoundedCornerShape(16.dp)) {
                        Text(if(ready) "Словари готовы" else if(progress>0) "Подготовка словарей…" else "Словари доступны в мультитуле", Modifier.padding(horizontal=10.dp, vertical=5.dp), color=colors.onSurface, fontSize=11.sp)
                    }
                }
                Box(Modifier.size(58.dp).background(colors.surface.copy(alpha=.7f), RoundedCornerShape(18.dp)), contentAlignment=Alignment.Center) { TeacherIcon(4, Modifier.size(30.dp), tint=colors.primary) }
            }
        }
        if(!ready && progress>0 && error.isBlank()) LinearProgressIndicator(progress={progress.coerceIn(0,100)/100f},modifier=Modifier.fillMaxWidth().height(5.dp).clip(CircleShape))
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
