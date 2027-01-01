package ru.teacher.helper

import java.io.File
import java.io.IOException

fun main(args: Array<String>) {
    check(args.size == 2)
    val root = File(args[0])
    val version = args[1].toInt()
    val base = File(root, "base.apk")
    val delta = File(root, "update.thdelta")
    val result = File(root, "reconstructed-build64.apk")
    val (oldSize, oldSha, patchSha) = when (version) {
        62 -> Triple(156963289L, "c13fa5e9bbe1e5737475701077b36f59e3a49452150d89f885a71a530f05a0ed", "34a6ab5e4bc959a2fb34d26e679667bfca6631f789e52fc8aae33185ee7fdc40")
        63 -> Triple(156979673L, "54b03652ec7dbbe3dd208a92f7f342b43f7972e5fcdf80b15e29c10f598718e2", "eb4c99690f1e351793a72bbbe2bc67b897ebe4850296da4b37c50df47e7c7061")
        else -> error("unsupported QA base")
    }
    val expectedNewSha = "1ba99d6b3b14376efe1dfe1f0616ef1d948c0fda8807609538944ed7ace66f8c"
    val expectedNewSize = 156979673L
    check(!result.exists())
    check(base.length() == oldSize && ApkDelta.sha256(base) == oldSha)
    check(delta.length() == 10119858L && ApkDelta.sha256(delta) == patchSha)
    val progress = mutableListOf<Int>()
    delta.inputStream().use { ApkDelta.apply(base, it, result, oldSha, expectedNewSha, expectedNewSize) { progress.add(it) } }
    check(result.length() == expectedNewSize && ApkDelta.sha256(result) == expectedNewSha)
    check(ApkDelta.sha256(base) == oldSha && ApkDelta.sha256(delta) == patchSha)
    check(progress.isNotEmpty() && progress.last() == 100 && progress.zipWithNext().all { (a,b) -> b >= a } && progress.all { it in 0..100 })
    println("Exact official build $version to 64 reconstruction: PASS")
    println("Old SHA256: " + ApkDelta.sha256(base))
    println("Patch SHA256: " + ApkDelta.sha256(delta))
    println("Reconstructed target bytes: " + result.length())
    println("Reconstructed target SHA256: " + ApkDelta.sha256(result))
    println("Inputs unchanged; monotonic progress " + progress.first() + ".." + progress.last() + "; callbacks=" + progress.size)
}
