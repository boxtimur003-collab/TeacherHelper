package ru.teacher.helper

import java.nio.ByteBuffer

/** Optional native hot paths. Fail closed to Kotlin when a device cannot load the ABI. */
internal object NativeCore {
    private val loaded = try {
        System.loadLibrary("teacher_core")
        true
    } catch (_: LinkageError) {
        false
    } catch (_: SecurityException) {
        false
    }

    // Test harness compares native and reference paths using the same real dictionaries.
    @Volatile internal var enabled = true
    internal val available: Boolean get() = loaded && enabled

    private inline fun <T> native(block: () -> T?): T? {
        if (!available) return null
        return try {
            block()
        } catch (_: LinkageError) {
            enabled = false
            null
        } catch (_: RuntimeException) {
            // Recover on an invalid/unavailable native result without breaking the UI.
            null
        }
    }

    fun fuzzy(buffer: ByteBuffer, query: String, cost: Int, from: Int, to: Int,
              prior: Array<String>, cap: Int): Array<String>? =
        native { fuzzyNative(buffer, query, cost, from, to, prior, cap) }

    fun pattern(buffer: ByteBuffer, query: String, from: Int, to: Int): Array<String>? =
        native { patternNative(buffer, query, from, to) }

    fun binarize(source: ByteArray, width: Int, height: Int): ByteArray? =
        native { binarizeNative(source, width, height) }

    private external fun fuzzyNative(buffer: ByteBuffer, query: String, cost: Int, from: Int, to: Int,
                                     prior: Array<String>, cap: Int): Array<String>?
    private external fun patternNative(buffer: ByteBuffer, query: String, from: Int, to: Int): Array<String>?
    private external fun binarizeNative(source: ByteArray, width: Int, height: Int): ByteArray?
}
