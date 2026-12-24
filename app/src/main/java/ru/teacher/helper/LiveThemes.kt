package ru.teacher.helper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.*

/** A preset changes the entire reading palette, not merely the wallpaper. */
internal data class LiveTheme(
    val id:String, val title:String, val dark:Boolean,
    val background:Color, val surface:Color, val text:Color, val muted:Color,
    val primary:Color, val onPrimary:Color, val secondary:Color,
    val glowA:Color, val glowB:Color, val detail:Int
) {
    val key get() = "live:$id"
    val primaryContainer get() = lerp(surface,primary,if(dark).17f else .10f)
    val secondaryContainer get() = lerp(surface,secondary,if(dark).18f else .12f)
    val outline get() = lerp(muted,surface,.18f)
    val variant get() = lerp(surface,background,.38f)
    fun scheme():ColorScheme {
        val base=if(dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary=primary,onPrimary=onPrimary,primaryContainer=primaryContainer,onPrimaryContainer=text,
            secondary=secondary,onSecondary=onPrimary,secondaryContainer=secondaryContainer,onSecondaryContainer=text,
            tertiary=secondary,onTertiary=onPrimary,tertiaryContainer=secondaryContainer,onTertiaryContainer=text,
            background=background,onBackground=text,surface=surface,onSurface=text,
            surfaceVariant=variant,onSurfaceVariant=muted,outline=outline,
            outlineVariant=lerp(surface,muted,.25f),surfaceTint=primary,
            inverseSurface=text,inverseOnSurface=surface,inversePrimary=onPrimary,
            surfaceBright=lerp(surface,Color.White,if(dark).10f else .03f),
            surfaceDim=lerp(surface,Color.Black,if(dark).03f else .07f),
            surfaceContainerLowest=background,surfaceContainerLow=lerp(background,surface,.6f),
            surfaceContainer=surface,surfaceContainerHigh=lerp(surface,primary,.05f),
            surfaceContainerHighest=lerp(surface,primary,.09f)
        )
    }
}
private fun hex(rgb:Long)=Color(0xFF000000L or rgb)
private fun preset(id:String,title:String,dark:Boolean,bg:Long,surface:Long,text:Long,muted:Long,primary:Long,on:Long,secondary:Long,a:Long,b:Long,detail:Int)=
    LiveTheme(id,title,dark,hex(bg),hex(surface),hex(text),hex(muted),hex(primary),hex(on),hex(secondary),hex(a),hex(b),detail)

internal val liveThemes = listOf(
    preset("graphite","Графит",true,0x151820,0x222630,0xF1F1F7,0xB9BFCE,0xC9B7FF,0x211B36,0xA6D3CF,0x575783,0x343B56,0),
    preset("snow","Снежная",false,0xEEF4FA,0xFCFEFF,0x202B3F,0x495C75,0x365D91,0xFFFFFF,0x356A75,0xAECDED,0xD5E9F1,1),
    preset("paper","Бумага",false,0xF4EEE0,0xFFFCF5,0x342C23,0x625648,0x5D6A36,0xFFFFFF,0x80552F,0xD5C39B,0xE2DABB,2),
    preset("pine","Сосновая",true,0x13231E,0x1C3229,0xEFF7EF,0xB3C9BB,0xA8D9B6,0x132C20,0xB7D7CA,0x345D49,0x416956,3),
    preset("ocean","Океан",true,0x101F32,0x1B2D43,0xEAF5FF,0xB4C9DD,0x8EDBE7,0x102B38,0xB1C9FF,0x245677,0x286D80,4),
    preset("lavender","Лаванда",false,0xF2EDF8,0xFFF9FF,0x372B46,0x645675,0x765194,0xFFFFFF,0x77547F,0xD6BDEE,0xE9D1E6,5),
    preset("sand","Песчаная",false,0xF7EEE1,0xFFFCF7,0x3E3027,0x6B5547,0x9B4F38,0xFFFFFF,0x815E37,0xE9C0A2,0xEDD1AB,6),
    preset("dusk","Сумерки",true,0x20192D,0x30263E,0xF5EDF9,0xC9B8D3,0xDCB5E4,0x331D3D,0xF2C2B7,0x653F6E,0x51436F,7),
    preset("mint","Мятная",false,0xE8F3ED,0xF9FFF9,0x20382D,0x496456,0x296B58,0xFFFFFF,0x346A68,0xB4DEC7,0xCAEBDB,8)
)
internal fun liveTheme(key:String)=liveThemes.firstOrNull{it.key==key}

/**
 * Only this Canvas observes the animation phase. No page, text or navigation recomposition.
 * A smooth, slow oscillation at 20 fps; the loop is removed in background, battery saver
 * and when Android's animation scale or the app's motion preference is turned off.
 */
@Composable
internal fun LivingBackdrop(theme:LiveTheme, animated:Boolean, modifier:Modifier=Modifier, preview:Boolean=false) {
    val phase=remember(theme.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(theme.id,animated,preview){
        if(!animated || preview){phase.floatValue=0f;return@LaunchedEffect}
        val start=android.os.SystemClock.elapsedRealtime()
        while(true){
            phase.floatValue=((android.os.SystemClock.elapsedRealtime()-start)%24000L)/24000f
            delay(50L)
        }
    }
    Canvas(modifier){
        val w=size.width; val h=size.height
        if(w<=0f || h<=0f)return@Canvas
        val t=phase.floatValue*2f*PI.toFloat()
        val radius=max(w,h)
        val a=Offset(w*(.18f+.13f*sin(t)),h*(.12f+.10f*cos(t)))
        val b=Offset(w*(.85f+.12f*cos(t)),h*(.85f+.09f*sin(t)))
        val strength=if(theme.dark).34f else .46f
        drawRect(theme.background)
        drawRect(Brush.radialGradient(listOf(theme.glowA.copy(alpha=strength),Color.Transparent),a,radius*.69f))
        drawRect(Brush.radialGradient(listOf(theme.glowB.copy(alpha=strength*.80f),Color.Transparent),b,radius*.64f))
        val tint=theme.primary.copy(alpha=if(theme.dark).085f else .075f)
        // Quiet corner ornaments: no busy pattern behind important text.
        val drift=sin(t)*w*.024f
        when(theme.detail){
            0,1,7 -> repeat(4){i->
                drawCircle(tint,w*(.006f+i*.001f).coerceAtLeast(.004f),Offset(w*(.81f+i*.043f)+drift,h*(.085f+i*.018f)))
                drawCircle(tint,w*.0038f,Offset(w*(.10f+i*.03f),h*(.89f-i*.013f)+drift))
            }
            2,6 -> repeat(4){i->
                drawLine(tint,Offset(w*.87f+i*w*.026f,h*.05f),Offset(w*.99f+i*w*.026f,h*.16f),strokeWidth=(w*.002f).coerceAtLeast(1f))
            }
            3,8 -> repeat(3){i->
                val center=Offset(w*(.89f-i*.036f)+drift,h*(.09f+i*.037f))
                drawOval(tint,topLeft=center,size=androidx.compose.ui.geometry.Size(w*.07f,w*.024f))
            }
            else -> repeat(3){i->
                val p=androidx.compose.ui.graphics.Path().apply{
                    moveTo(w*.68f,h*(.09f+i*.025f))
                    quadraticBezierTo(w*.84f,h*(.01f+i*.025f)+drift,w*1.04f,h*(.07f+i*.025f))
                }
                drawPath(p,tint,style=androidx.compose.ui.graphics.drawscope.Stroke((w*.002f).coerceAtLeast(1f)))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveThemePicker(selected:String,onSelect:(String)->Unit) {
    val colors=MaterialTheme.colorScheme
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Готовые темы",fontWeight=FontWeight.SemiBold)
        Text("Цвета всего интерфейса и живой фон в одном стиле.",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
        // Two or three columns depending on readable space and system font scale.
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val columns=if(maxWidth>=310.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale<=1.2f)3 else 2
            val cell=(maxWidth-8.dp*(columns-1))/columns
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp),maxItemsInEachRow=columns){
                liveThemes.forEach{p->
                    val active=selected==p.key
                    val shape=RoundedCornerShape(14.dp)
                    Column(
                        Modifier.width(cell).clip(shape).border(if(active)2.dp else 1.dp,if(active)colors.primary else colors.outlineVariant,shape)
                            .selectable(selected=active,role=Role.RadioButton,onClick={onSelect(p.key)})
                            .background(colors.surface),
                        horizontalAlignment=Alignment.CenterHorizontally
                    ){
                        Box(Modifier.fillMaxWidth().height(62.dp)){
                            LivingBackdrop(p,false,Modifier.matchParentSize(),preview=true)
                            Column(Modifier.align(Alignment.Center).fillMaxWidth(.7f).height(43.dp)
                                .background(p.surface,RoundedCornerShape(8.dp)).padding(6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Box(Modifier.width(28.dp).height(4.dp).background(p.text,RoundedCornerShape(4.dp)))
                                Box(Modifier.fillMaxWidth(.90f).height(3.dp).background(p.muted.copy(alpha=.65f),RoundedCornerShape(4.dp)))
                                Box(Modifier.fillMaxWidth(.55f).height(9.dp).background(p.primary,RoundedCornerShape(4.dp)))
                            }
                            if(active) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).background(p.primary,RoundedCornerShape(10.dp)).padding(horizontal=5.dp,vertical=1.dp)){
                                Text("✓",fontSize=12.sp,color=p.onPrimary,fontWeight=FontWeight.Bold)
                            }
                        }
                        Text(p.title,Modifier.padding(horizontal=2.dp,vertical=8.dp),style=MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        FilterChip(selected=liveTheme(selected)==null,onClick={if(liveTheme(selected)!=null)onSelect("plain")},label={Text("Свой стиль")})
    }
}
