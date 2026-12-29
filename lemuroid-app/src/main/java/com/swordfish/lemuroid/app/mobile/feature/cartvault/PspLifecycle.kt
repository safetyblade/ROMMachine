package com.swordfish.lemuroid.app.mobile.feature.cartvault
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

internal suspend fun verifyPsp(dir: File) {
    val receipt = File(dir, "psp-receipt")
    if (!receipt.exists())return
    val task = currentCoroutineContext()
    receipt.bufferedReader().use { input ->
        check(input.readLine() == "PSP-1" && !input.readLine().isNullOrBlank() && input.readLine() != null)
        input.forEachLine { line ->
            task.ensureActive()
            val (hash, bytes, path) = line.split(" ", limit = 3)
            val file = File(dir, "psp-content/PSP/$path")
            require(
                file.absoluteFile == file.canonicalFile && file.isFile && file.length() == bytes.toLong() &&
                    file.inputStream().use { it.digestTo(null) { task.ensureActive() } } == hash,
            ) { "PSP resources changed. Repair this edition." }
        }
    }
}

/** The recovery document is supplied by the user. Only exact, independently held images qualify. */
internal suspend fun transferPspImage(
    image: File,
    restoring: Boolean,
    open: () -> java.io.InputStream,
    report: (Long) -> Unit,
) {
    val dir = checkNotNull(image.parentFile)
    val expected = File(dir, "receipt").readLines()
    val marker = File(dir, "psp-offloaded")
    require(File(dir, "psp-receipt").isFile && expected.size == 4 && expected.first() == "psp")
    require(image.absoluteFile == image.canonicalFile && !java.nio.file.Files.isSymbolicLink(image.toPath()))
    val task = currentCoroutineContext()
    val scratch = File(dir, "restoring-image")
    check(!scratch.exists() || scratch.delete())
    try {
        val digest =
            open().use {
                it.digestTo(if (restoring)scratch else null) { n ->
                    task.ensureActive()
                    report(n)
                }
            }
        require(digest == expected.last()) { "Select a separate copy of this exact edition image. No files changed." }
        if (restoring) {
            require(marker.isFile && !image.exists())
            require(scratch.inputStream().use { it.digestTo(null) { task.ensureActive() } } == digest)
            task.ensureActive()
            check(scratch.renameTo(image))
            marker.delete()
        } else {
            check(image.isFile && image.inputStream().use { it.digestTo(null) { task.ensureActive() } } == digest)
            task.ensureActive()
            check(marker.createNewFile() || marker.isFile)
            check(image.delete())
        }
    } finally {
        scratch.delete()
    }
}
