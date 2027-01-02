package ru.teacher.helper

import java.io.File
import java.io.IOException

fun main(args: Array<String>) {
    check(args.size == 2)
    val root = File(args[0])
    val version = args[1].toInt()
    val base = File(root, "base.apk")
    val delta = File(root, "update.thdelta")
    val result = File(root, "reconstructed-build66.apk")
    val (oldSize, oldSha, patchSha) = when (version) {
        64 -> Triple(156979673L, "1ba99d6b3b14376efe1dfe1f0616ef1d948c0fda8807609538944ed7ace66f8c", "7d7ff42395a29ce19b91c5a80c84c1095f4f7e046de5da9f172a2a16e2d5d0e6")
        63 -> Triple(156979673L, "54b03652ec7dbbe3dd208a92f7f342b43f7972e5fcdf80b15e29c10f598718e2", "5c0d35aeefd26872c930f980324b05528fc5bfe4d2ffea976a7218d729f32494")
        else -> error("unsupported QA base")
    }
    val expectedNewSha = "0c8b8e6492b8f8ee5f92e08aa55d322afe09c01858370fa92a4489d8dbb9b735"
    val expectedNewSize = 156979673L
    check(!result.exists())
    check(base.length() == oldSize && ApkDelta.sha256(base) == oldSha)
    check(delta.length() == (if(version == 64) 10119460L else 10119858L) && ApkDelta.sha256(delta) == patchSha)
    val progress = mutableListOf<Int>()
    delta.inputStream().use { ApkDelta.apply(base, it, result, oldSha, expectedNewSha, expectedNewSize) { progress.add(it) } }
    check(result.length() == expectedNewSize && ApkDelta.sha256(result) == expectedNewSha)
    check(ApkDelta.sha256(base) == oldSha && ApkDelta.sha256(delta) == patchSha)
    check(progress.isNotEmpty() && progress.last() == 100 && progress.zipWithNext().all { (a,b) -> b >= a } && progress.all { it in 0..100 })
    println("Exact official build $version to 66 reconstruction: PASS")
    println("Old SHA256: " + ApkDelta.sha256(base))
    println("Patch SHA256: " + ApkDelta.sha256(delta))
    println("Reconstructed target bytes: " + result.length())
    println("Reconstructed target SHA256: " + ApkDelta.sha256(result))
    println("Inputs unchanged; monotonic progress " + progress.first() + ".." + progress.last() + "; callbacks=" + progress.size)
}
