package ru.teacher.helper

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A bounded detector only for a complete bright sheet against a dark surround. */
internal object OcrPageOutline {
    data class Point(val x: Double, val y: Double)
    data class Quad(val corners: List<Point>, val width: Int, val height: Int)
    private data class Line(val a: Double,val b: Double) { fun at(t: Double)=a*t+b }

    /** Optional geometry must never erase an ordinary reading; fatal errors remain fatal. */
    fun <T> optional(fallback: T, action: () -> T): T = try {
        action()
    } catch (cancelled: java.util.concurrent.CancellationException) {
        throw cancelled
    } catch (_: RuntimeException) {
        fallback
    }

    fun preferRetry(ordinary: OcrRead, read: () -> OcrRead?): OcrRead {
        if (ordinary.confidence >= OcrSelection.GOOD_CONFIDENCE) return ordinary
        return optional(ordinary) { read()?.let { OcrSelection.prefer(ordinary, it) } ?: ordinary }
    }

    fun detect(w:Int,h:Int,px:ByteArray):Quad? {
        if(w<300||h<200||w.toLong()*h!=px.size.toLong())return null
        // Downsample only for geometry; final mapping uses the original grayscale.
        val step=max(1,max(w,h)/420)
        val sw=w/step;val sh=h/step
        fun at(x:Int,y:Int)=px[y*step*w+x*step].toInt() and 255
        fun bright(x:Int,y:Int)=at(x,y)>=220
        fun firstLight(f:(Int)->Boolean, n:Int, reverse:Boolean):Int? {
            var run=0
            for(i in 0 until n){
                val k=if(reverse)n-1-i else i
                if(f(k)){run++;if(run==3)return if(reverse)k+2 else k-2}else run=0
            }
            return null
        }
        // Sample central cross-sections, avoiding the slanted corners themselves.
        fun samples(n:Int)= (0 until 29).map { ((n-1)*(0.31+0.38*it/28)).roundToInt() }.distinct()
        fun fit(points:List<Point>,extent:Int,otherExtent:Int):Line? {
            if(points.size<20)return null
            val x=points.map{it.x}.average();val y=points.map{it.y}.average()
            val den=points.sumOf{(it.x-x)*(it.x-x)};if(den<1)return null
            val a=points.sumOf{(it.x-x)*(it.y-y)}/den;val b=y-a*x
            val line=Line(a,b)
            if(points.any{abs(line.at(it.x)-it.y)>max(2.0,otherExtent*0.012)})return null
            if(abs(a)>otherExtent.toDouble()/extent*0.65)return null
            return line
        }
        val top=mutableListOf<Point>();val bottom=mutableListOf<Point>()
        val left=mutableListOf<Point>();val right=mutableListOf<Point>()
        for(x in samples(sw)){
            val t=firstLight({bright(x,it)},sh,false)?:return null
            val b=firstLight({bright(x,it)},sh,true)?:return null
            if(b-t<sh*0.4||t<3||b>=sh-3||at(x,t-3)>125||at(x,b+3)>125)return null
            top+=Point(x.toDouble(),t.toDouble());bottom+=Point(x.toDouble(),b.toDouble())
        }
        for(y in samples(sh)){
            val l=firstLight({bright(it,y)},sw,false)?:return null
            val r=firstLight({bright(it,y)},sw,true)?:return null
            if(r-l<sw*0.4||l<3||r>=sw-3||at(l-3,y)>125||at(r+3,y)>125)return null
            left+=Point(y.toDouble(),l.toDouble());right+=Point(y.toDouble(),r.toDouble())
        }
        val t=fit(top,sw,sh)?:return null;val b=fit(bottom,sw,sh)?:return null
        val l=fit(left,sh,sw)?:return null;val r=fit(right,sh,sw)?:return null
        fun corner(horizontal:Line,vertical:Line):Point? {
            val den=1-horizontal.a*vertical.a;if(abs(den)<0.3)return null
            val x=(vertical.a*horizontal.b+vertical.b)/den
            return Point(x,horizontal.at(x))
        }
        val c=listOf(corner(t,l)?:return null,corner(t,r)?:return null,corner(b,r)?:return null,corner(b,l)?:return null)
        if(c.any{it.x<sw*0.025||it.x>sw*0.975||it.y<sh*0.025||it.y>sh*0.975})return null
        fun cross(a:Point,b:Point,p:Point)=(b.x-a.x)*(p.y-a.y)-(b.y-a.y)*(p.x-a.x)
        if(c.indices.any{cross(c[it],c[(it+1)%4],c[(it+2)%4])<=0})return null
        val area=c.indices.sumOf{c[it].x*c[(it+1)%4].y-c[it].y*c[(it+1)%4].x}/2
        if(area !in (sw*sh*0.42)..(sw*sh*0.88))return null
        // Confirm sampled outside is dark and inside mostly bright; no other
        // bright content in the surround. Skip a narrow uncertain transition band.
        var exterior=0;var outsideBright=0;var interior=0;var insideBright=0
        for(y in 2 until sh-2 step 4)for(x in 2 until sw-2 step 4){
            val p=Point(x.toDouble(),y.toDouble())
            val ds=c.indices.map{val a=c[it];val q=c[(it+1)%4];cross(a,q,p)/hypot(q.x-a.x,q.y-a.y)}
            if(ds.minOrNull()!! < -4){exterior++;if(at(x,y)>125)outsideBright++}
            else if(ds.minOrNull()!! > 4){interior++;if(bright(x,y))insideBright++}
        }
        if(exterior<100||interior<100||outsideBright*1000>exterior*2||insideBright*100<interior*75)return null
        fun dist(a:Point,b:Point)=hypot(a.x-b.x,a.y-b.y)
        val tw=dist(c[0],c[1]);val bw=dist(c[3],c[2]);val lh=dist(c[0],c[3]);val rh=dist(c[1],c[2])
        // Ordinary rectangular sheets or rotation alone do not need a projective remap.
        val ratio=max(abs(tw-bw)/max(tw,bw),abs(lh-rh)/max(lh,rh))
        if(ratio<0.10||ratio>0.42)return null
        // Geometric evidence is limited to these four measured boundaries.
        // Expand each corner slightly about their centre to preserve edge pixels.
        val cx=c.map{it.x}.average();val cy=c.map{it.y}.average()
        val expanded=c.map{Point((cx+(it.x-cx)*1.018)*step,(cy+(it.y-cy)*1.018)*step)}
        if(expanded.any{it.x<0||it.y<0||it.x>=w||it.y>=h})return null
        val outW=(max(tw,bw)*step*1.018).roundToInt();val outH=(max(lh,rh)*step*1.018).roundToInt()
        if(outW<200||outH<120||outW>3000||outH>3000||outW.toLong()*outH>8_000_000L)return null
        return Quad(expanded,outW,outH)
    }
}
