package android.content
import android.app.ActivityManager
import java.io.File
class Context(val filesDir: File, model: File) {
    companion object { const val ACTIVITY_SERVICE = "activity" }
    val assets = Assets(model)
    fun getSystemService(name: String): Any = if (name == ACTIVITY_SERVICE) ActivityManager() else error(name)
}
class Assets(private val file: File) {
    fun list(name:String):Array<String> = if(name=="local-ai" && file.isFile) arrayOf("qwen2.5-1.5b-instruct-q4_k_m.gguf") else emptyArray()
    fun open(name: String) = if (name.endsWith(".gguf")) file.inputStream() else error(name)
}
