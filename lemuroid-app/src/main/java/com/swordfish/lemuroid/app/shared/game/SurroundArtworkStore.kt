package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest

/** Local immutable artwork; never retain provider URI permissions or modify original files. */
internal class SurroundArtworkStore(private val context: Context) {
    private val directory = File(context.filesDir, "cartdeck/surround-art")

    fun import(uri: Uri): String {
        val bytes =
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    require(output.size() + read <= 8 * 1024 * 1024) { "Artwork exceeds 8 MB" }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth in 1..4096 && bounds.outHeight in 1..4096) { "Invalid artwork dimensions" }
        val options =
            BitmapFactory.Options().apply {
                inSampleSize = if (maxOf(bounds.outWidth, bounds.outHeight) > 2048) 2 else 1
            }
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options))
        try {
            val id = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            check(directory.isDirectory || directory.mkdirs())
            val atomic = AtomicFile(File(directory, "$id.png"))
            val stream = atomic.startWrite()
            try {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                atomic.finishWrite(stream)
            } catch (failure: Throwable) {
                atomic.failWrite(stream)
                throw failure
            }
            return id
        } finally {
            bitmap.recycle()
        }
    }

    fun load(id: String?): Bitmap? {
        if (id == null || !id.matches(Regex("[a-f0-9]{64}"))) return null
        return runCatching {
            AtomicFile(File(directory, "$id.png")).openRead().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    /** A deleted selection resolves to the hardware surround, including inherited selections. */
    fun delete(id: String) {
        require(id.matches(Regex("[a-f0-9]{64}")))
        AtomicFile(File(directory, "$id.png")).delete()
        check(!File(directory, "$id.png").exists())
    }

    fun available(): List<String> =
        directory.listFiles().orEmpty().mapNotNull { file ->
            file.nameWithoutExtension.takeIf {
                file.extension == "png" && it.matches(Regex("[a-f0-9]{64}"))
            }
        }.sorted()
}
