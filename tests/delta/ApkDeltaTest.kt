package ru.teacher.helper

import java.io.File

fun main(args: Array<String>) {
    val root = File(args.single())
    val base = File(root, "old.apk")
    val expected = File(root, "new.apk")
    val from = ApkDelta.sha256(base)
    val to = ApkDelta.sha256(expected)
    val patch = File(root, "TeacherHelper-${from}.thdelta")
    val output = File(root, "rebuilt.apk")
    patch.inputStream().use { ApkDelta.apply(base, it, output, from, to, expected.length()) }
    check(output.length() == expected.length())
    check(ApkDelta.sha256(output) == to) { "Rebuilt APK bytes do not match target" }
    output.delete()

    fun mustReject(bad: File, oldHash: String = from, newHash: String = to) {
        val result = runCatching { bad.inputStream().use { ApkDelta.apply(base, it, output, oldHash, newHash, expected.length()) } }
        check(result.isFailure && !output.exists()) { "Invalid patch accepted or incomplete APK left on disk" }
    }
    mustReject(patch, oldHash = "0".repeat(64))
    mustReject(patch, newHash = "0".repeat(64))
    mustReject(File(root, "bad.thdelta"))
    mustReject(File(root, "truncated.thdelta"))
    mustReject(File(root, "trailing.thdelta"))
    println("APK delta parity, SHA-256, corruption, truncation and trailing-byte checks passed.")
}
