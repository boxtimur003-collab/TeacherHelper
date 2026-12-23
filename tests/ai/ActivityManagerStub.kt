package android.app
class ActivityManager {
    class MemoryInfo(var availMem: Long = 2L * 1024 * 1024 * 1024, var lowMemory: Boolean = false)
    fun getMemoryInfo(info: MemoryInfo) { info.lowMemory = false }
}
