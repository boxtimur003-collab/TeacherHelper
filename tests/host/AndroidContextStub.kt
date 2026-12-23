package android.content
import java.io.File
import java.io.FileDescriptor
import java.io.InputStream
class Context {
    val filesDir: File get() = error("Android only")
    val assets: Assets get() = error("Android only")
}
class Assets {
    fun openFd(name: String): Descriptor = error("Android only: " + name)
    fun open(name: String): InputStream = error("Android only: " + name)
}
class Descriptor: AutoCloseable {
    val fileDescriptor: FileDescriptor get() = error("Android only")
    val startOffset: Long get() = error("Android only")
    val declaredLength: Long get() = error("Android only")
    override fun close() {}
}
