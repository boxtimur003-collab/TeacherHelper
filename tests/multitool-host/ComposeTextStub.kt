package androidx.compose.ui.text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
class AnnotatedString(val text:String) {
    class Builder {
        private val data=StringBuilder()
        fun append(value:String) { data.append(value) }
        fun toAnnotatedString()=AnnotatedString(data.toString())
    }
}
class SpanStyle(val color:Color?=null,val textDecoration:TextDecoration?=null,val fontWeight:FontWeight?=null)
fun AnnotatedString.Builder.withStyle(style:SpanStyle,block:AnnotatedString.Builder.()->Unit){block()}
