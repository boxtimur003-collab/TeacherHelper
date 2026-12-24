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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import kotlin.random.Random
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
    // Palette source: launcher src/shared/styles.ts and src/renderer/styles/{styles,tokens}.css
    // Dense reading surfaces stay opaque on Android. Accent foregrounds are accessibility-adjusted.
    preset("classic","Классика",true,0x151517,0x1F1F23,0xF5F5F7,0xB6B6BD,0xE8A33D,0x1A1206,0xEAB96F,0x151517,0x151517,0),
    preset("classic","Классика",false,0xEFF0F3,0xFFFFFF,0x17181C,0x50535B,0x9A5908,0xFFFFFF,0x80521C,0xEFF0F3,0xEFF0F3,0),
    preset("neon","Неоновый",true,0x0C0A1C,0x15112D,0xF4F2ED,0xB9B7C4,0xB395FF,0x1F123E,0x97D6FF,0x7C4DFF,0x29B6FF,1),
    preset("neon","Неоновый",false,0xF3F0FF,0xFFFFFF,0x1B1B22,0x4F4E5A,0x6034CB,0xFFFFFF,0x285A9B,0xD9CCFF,0xBFE6FF,1),
    preset("glass","Стеклянный",true,0x2C3150,0x3F435F,0xF4F2ED,0xDEDCE8,0xCFBAFF,0x1D1530,0xE9C9E9,0x8F7AA8,0x5D78BE,2),
    preset("glass","Стеклянный",false,0xEAE7F4,0xF8F5FC,0x1B1B22,0x4F4E5A,0x6949B6,0xFFFFFF,0x465A96,0xD8CDEA,0xB8C6EC,2),
    preset("cyber","Киберпанк",true,0x0D0614,0x170A21,0xF4F2ED,0xC6C1D0,0xFF75B2,0x250A24,0x75E9FF,0xFF2E88,0x19E6FF,1),
    preset("cyber","Киберпанк",false,0xF7EEF6,0xFFFFFF,0x1B1B22,0x4F4E5A,0xB81261,0xFFFFFF,0x17697A,0xFFD0E8,0xC8F3FF,1),
    preset("autumn","Осенний",true,0x17100A,0x251A11,0xF7EDE0,0xDFD0BD,0xFFA65C,0x1F0D02,0xFFB84D,0xE8762B,0xFFB84D,3),
    preset("autumn","Осенний",false,0xF8EFE4,0xFFFCF7,0x1B1B22,0x4F4E5A,0x903A0F,0xFFFFFF,0x80552F,0xF6C79A,0xEBA87A,3),
    preset("matrix","Матрица",true,0x020A05,0x06160C,0xD6FFE3,0x9DE4B1,0x2BD96A,0x02150A,0x7FD69A,0x0B8F3A,0x43FF7A,4),
    preset("matrix","Матрица",false,0xEAF6EE,0xFAFFFB,0x1B1B22,0x4F4E5A,0x116A37,0xFFFFFF,0x2B6D48,0xB9E6C9,0xA2DBB6,4),
    preset("winter","Зимний",true,0x0A1224,0x111D37,0xEEF5FF,0xC4D4F1,0x78B3FF,0x04122B,0xCFE6FF,0x4A79C8,0x93B5E5,5),
    preset("winter","Зимний",false,0xEAF2FC,0xFFFFFF,0x1B1B22,0x4F4E5A,0x275BB2,0xFFFFFF,0x365C84,0xC9DEFA,0xAECBF3,5),
    preset("anime","Аниме",true,0x1A1226,0x271C3D,0xFBF3FF,0xDBCBEA,0xE6A3FF,0x2A0F3A,0xFFC2E6,0xB07BE0,0xFFC2E6,6),
    preset("anime","Аниме",false,0xFAEEFA,0xFFFFFF,0x1B1B22,0x4F4E5A,0x8D37B0,0xFFFFFF,0xA33269,0xFFD9F0,0xD6D9FF,6),
    preset("minimal","Минимализм",true,0x0B0B0C,0x141415,0xF2F2F2,0xA9A9AD,0xFF9A2E,0x1B0F00,0xFFB85E,0x0B0B0C,0x0B0B0C,0),
    preset("minimal","Минимализм",false,0xF6F6F6,0xFFFFFF,0x1B1B22,0x4F4E5A,0xA44F05,0xFFFFFF,0x8D521F,0xF6F6F6,0xF6F6F6,0),
    preset("gradient","Градиентный",true,0x17122B,0x241C42,0xFBF4FF,0xDFD5EE,0xFFB36B,0x2A1400,0xF6B4D3,0xD7647F,0xFFB36B,7),
    preset("gradient","Градиентный",false,0xFBEFE6,0xFFFDFA,0x1B1B22,0x4F4E5A,0x96450F,0xFFFFFF,0x825790,0xF5C5D8,0xCFC6F4,7)
)

/** Retire old TeacherHelper presets without losing the user's choice on upgrade. */
internal fun canonicalThemeKey(key:String)=when(key){
    "live:graphite" -> "live:classic"
    "live:snow", "live:ocean" -> "live:winter"
    "live:paper" -> "live:minimal"
    "live:pine", "live:mint" -> "live:matrix"
    "live:lavender" -> "live:anime"
    "live:sand" -> "live:autumn"
    "live:dusk" -> "live:gradient"
    else -> key
}
internal fun liveTheme(key:String,dark:Boolean=true)=liveThemes.firstOrNull{it.key==canonicalThemeKey(key)&&it.dark==dark}

/** Decorative layers are drawn once per frame (not full-screen composable recompositions).
 * No blur/readback; static themes, paused app, battery saver and previews use no animation loop.
 */
private data class Spark(val x:Float,val y:Float,val size:Float,val speed:Int,val angle:Float,val seed:Float)
private fun sparks(id:String,count:Int)=Random(id.hashCode()).let{r-> List(count){Spark(r.nextFloat(),r.nextFloat(),r.nextFloat(),1+r.nextInt(2),r.nextFloat()*360f,r.nextFloat())} }

@Composable
internal fun LivingBackdrop(theme:LiveTheme, animated:Boolean, modifier:Modifier=Modifier, preview:Boolean=false) {
    val phase=remember(theme.id) { mutableFloatStateOf(0f) }
    val parts=remember(theme.id,preview){ sparks(theme.id,if(preview)5 else if(theme.detail==5)20 else 12) }
    val glyphPaint=remember{android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{typeface=android.graphics.Typeface.MONOSPACE;textAlign=android.graphics.Paint.Align.CENTER}}
    LaunchedEffect(theme.id,animated,preview){
        if(!animated || preview || theme.detail==0){phase.floatValue=0f;return@LaunchedEffect}
        val start=android.os.SystemClock.elapsedRealtime()
        while(true){
            phase.floatValue=((android.os.SystemClock.elapsedRealtime()-start)%32000L)/32000f
            delay(50L)
        }
    }
    Canvas(modifier){
        val w=size.width; val h=size.height
        if(w<=0f || h<=0f)return@Canvas
        drawRect(theme.background)
        if(theme.detail==0)return@Canvas
        val progress=phase.floatValue
        val t=progress*2f*PI.toFloat()
        val radius=max(w,h)
        val a=Offset(w*(.16f+.13f*sin(t)),h*(.10f+.12f*cos(t)))
        val b=Offset(w*(.85f+.12f*cos(t)),h*(.89f+.09f*sin(t)))
        // Dim effects compared to desktop: worksheets and long reading remain the focus.
        val strength=if(theme.dark).20f else .38f
        drawRect(Brush.radialGradient(listOf(theme.glowA.copy(alpha=strength),Color.Transparent),a,radius*.69f))
        drawRect(Brush.radialGradient(listOf(theme.glowB.copy(alpha=strength*.80f),Color.Transparent),b,radius*.64f))
        val densitySize=if(preview) 2.8.dp.toPx() else 5.5.dp.toPx()
        if(theme.detail in 2..6){
            parts.forEachIndexed{i,p->
                // Keep moving decorations near page edges, not over reading content.
                val edge=if(i%2==0) .02f+.10f*p.x else .88f+.10f*p.x
                val x=(edge+sin(t+p.angle)*.021f)*w
                val v=if(theme.detail==2)1f-((p.y+progress*p.speed)%1f) else (p.y+progress*p.speed)%1f
                val y=v*(h+2*densitySize)-densitySize
                val r=densitySize*(.65f+p.size*.65f)
                val tint=(if(i%2==0)theme.primary else theme.secondary).copy(alpha=if(theme.dark).075f else .08f)
                when(theme.detail){
                    2 -> { // Glass: a restrained bubble/reflective accent, no expensive blur.
                        drawCircle(tint,r*1.25f,Offset(x,y),style=Stroke(max(.7f,r*.13f)))
                        drawCircle(tint.copy(alpha=.10f),r*.16f,Offset(x-r*.44f,y-r*.42f))
                    }
                    3 -> translate(x,y){rotate(p.angle+progress*360f*p.speed,Offset.Zero){leaf(r,tint)}}
                    4 -> drawIntoCanvas{ canvas->
                        glyphPaint.textSize=r*1.7f
                        val glyphs="01ABCDEF"
                        repeat(4){j->
                            glyphPaint.color=tint.copy(alpha=.09f/(j+1)).toArgb()
                            canvas.nativeCanvas.drawText(glyphs[(i+j+(progress*12).toInt())%glyphs.length].toString(),x,y-r*j*2f,glyphPaint)
                        }
                    }
                    5 -> translate(x,y){rotate(p.angle+progress*360f,Offset.Zero){snowflake(r,tint)}}
                    6 -> translate(x,y){rotate(p.angle-progress*360f*p.speed,Offset.Zero){petal(r,tint)}}
                }
            }
        }
    }
}

/** The actual silhouettes include tapered stems, veins and the characteristic sakura notch. */
private fun DrawScope.leaf(r:Float,c:Color){
    val p=Path().apply{
        moveTo(-r*.15f,r); cubicTo(-r*.9f,r*.45f,-r*1.1f,-r*.25f,0f,-r*1.2f)
        cubicTo(r*.8f,-r*.6f,r*.95f,r*.25f,-r*.15f,r);close()
    }
    drawPath(p,c)
    val vein=c.copy(alpha=c.alpha*1.35f)
    val stroke=max(.6f,r*.08f)
    drawLine(vein,Offset(-r*.25f,r*1.2f),Offset(0f,-r*.9f),stroke)
    repeat(3){i->val y=r*(.48f-i*.37f);drawLine(vein,Offset(-r*.05f,y),Offset(-r*.56f,y-r*.34f),stroke);drawLine(vein,Offset(-r*.05f,y-r*.13f),Offset(r*.51f,y-r*.40f),stroke)}
}
private fun DrawScope.snowflake(r:Float,c:Color){
    val stroke=max(.6f,r*.1f)
    repeat(6){i->rotate(i*60f,Offset.Zero){
        drawLine(c,Offset.Zero,Offset(0f,-r),stroke)
        drawLine(c,Offset(0f,-r*.55f),Offset(r*.32f,-r*.82f),stroke)
        drawLine(c,Offset(0f,-r*.55f),Offset(-r*.32f,-r*.82f),stroke)
    }}
}
private fun DrawScope.petal(r:Float,c:Color){
    val p=Path().apply{
        moveTo(0f,r);cubicTo(-r*.95f,r*.17f,-r*.92f,-r*.55f,-r*.37f,-r*.9f)
        quadraticBezierTo(-r*.1f,-r*1.13f,0f,-r*.76f)
        quadraticBezierTo(r*.18f,-r*1.1f,r*.43f,-r*.86f)
        cubicTo(r*.99f,-r*.42f,r*.65f,r*.46f,0f,r);close()
    }
    drawPath(p,c)
    drawLine(c.copy(alpha=c.alpha*1.25f),Offset(0f,r*.75f),Offset(0f,-r*.3f),max(.65f,r*.065f))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveThemePicker(selected:String,onSelect:(String)->Unit,customWallpaper:String="plain") {
    val colors=MaterialTheme.colorScheme
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Готовые темы",fontWeight=FontWeight.SemiBold)
        Text("Стили из Timor Launcher",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
        // Two or three columns depending on readable space and system font scale.
        val dark=colors.background.luminance()<.5f
        BoxWithConstraints(Modifier.fillMaxWidth()){
            val columns=if(maxWidth>=310.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale<=1.2f)3 else 2
            val cell=(maxWidth-8.dp*(columns-1))/columns
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp),maxItemsInEachRow=columns){
                liveThemes.filter{it.dark==dark}.forEach{p->
                    val active=canonicalThemeKey(selected)==p.key
                    val shape=RoundedCornerShape(14.dp)
                    Column(
                        Modifier.width(cell).clip(shape).border(if(active)2.dp else 1.dp,if(active)colors.primary else colors.outlineVariant,shape)
                            .selectable(selected=active,role=Role.RadioButton,onClick={onSelect(p.key)})
                            .background(colors.surface),
                        horizontalAlignment=Alignment.CenterHorizontally
                    ){
                        Box(Modifier.fillMaxWidth().height(56.dp)){
                            LivingBackdrop(p,false,Modifier.matchParentSize(),preview=true)
                            Column(Modifier.align(Alignment.Center).fillMaxWidth(.7f).height(40.dp)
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
        FilterChip(selected=liveTheme(selected)==null,onClick={if(liveTheme(selected)!=null)onSelect(customWallpaper.takeUnless{it.startsWith("live:")}?:"plain")},label={Text("Свой стиль")})
    }
}
