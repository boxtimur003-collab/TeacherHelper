package android.content
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/** A tiny host analogue of Android asset descriptors, with optional compressed assets. */
class Context(private val home:File?=null,private val source:File?=null,private val compressed:Set<String> = emptySet()) {
    val filesDir: File get() = home ?: error("Android only")
    val assets: Assets get() = Assets(source,compressed)
}
class Assets(private val source:File?=null,private val compressed:Set<String> = emptySet()) {
    fun openFd(name: String): Descriptor {
        if(name in compressed)throw FileNotFoundException("compressed: $name")
        val file=File(source ?: error("Android only: $name"),name)
        return Descriptor(FileInputStream(file),file.length())
    }
    fun open(name: String): InputStream = FileInputStream(File(source ?: error("Android only: $name"),name))
}
class Descriptor(private val stream:FileInputStream?=null,private val length:Long=0): AutoCloseable {
    val fileDescriptor: FileDescriptor get() = stream?.fd ?: error("Android only")
    val startOffset: Long get() = 0L
    val declaredLength: Long get() = length
    override fun close() {stream?.close()}
}
