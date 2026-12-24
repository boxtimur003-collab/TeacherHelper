package ru.teacher.helper

internal fun saneFontScale(value:Float):Float=if(value.isFinite()) value.coerceIn(.85f,1.3f) else 1f
/** Power-of-two sampling bounds bitmap dimensions even for unusually large gallery images. */
internal fun wallpaperSample(width:Int,height:Int,maxEdge:Int):Int{
    require(width>0&&height>0&&maxEdge>0)
    var sample=1
    while((maxOf(width,height).toLong()+sample-1)/sample>maxEdge && sample<(1 shl 30))sample*=2
    return sample
}
