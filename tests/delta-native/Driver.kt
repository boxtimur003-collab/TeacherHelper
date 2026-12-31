package ru.teacher.helper

import java.io.File

fun main(args: Array<String>) {
    val root = File(args.single())
    val base = File(root, "build61.apk")
    val delta = File(root, "build62.thdelta")
    val result = File(root, "reconstructed-build62.apk")
    val oldSha = "9cc27897f16f0f6afb5e431a592c3dafbf11fc4df795f066bb4f67f1c9276f5b"
    val patchSha = "6e998632fbd9a7a0019d7ff6783f2ceb081399fb4a9fbef8917ef1157dae58af"
    // Pinned independently from official build-62 GitHub Release APK metadata.
    val expectedNewSha = "c13fa5e9bbe1e5737475701077b36f59e3a49452150d89f885a71a530f05a0ed"
    val expectedNewSize = 156963289L
    check(!result.exists())
    check(base.length() == 156946905L && ApkDelta.sha256(base) == oldSha)
    check(delta.length() == 10103474L && ApkDelta.sha256(delta) == patchSha)
    val progress = mutableListOf<Int>()
    delta.inputStream().use { ApkDelta.apply(base, it, result, oldSha, expectedNewSha, expectedNewSize) { progress.add(it) } }
    check(result.length() == expectedNewSize && ApkDelta.sha256(result) == expectedNewSha)
    check(ApkDelta.sha256(base) == oldSha && ApkDelta.sha256(delta) == patchSha)
    check(progress.isNotEmpty() && progress.last() == 100 && progress.zipWithNext().all { (a,b) -> b >= a } && progress.all { it in 0..100 })
    println("Official exact delta reconstruction: PASS")
    println("Old SHA256: " + ApkDelta.sha256(base))
    println("Patch SHA256: " + ApkDelta.sha256(delta))
    println("Reconstructed target bytes: " + result.length())
    println("Reconstructed target SHA256: " + ApkDelta.sha256(result))
    println("Inputs unchanged; monotonic progress " + progress.first() + ".." + progress.last() + "; callbacks=" + progress.size)
}
