package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import com.swordfish.lemuroid.app.shared.game.wiiu.WiiuStorage
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.mods.ModFiles
import java.io.File
import java.security.MessageDigest
import java.util.Properties

/** Native title identity tied to the exact staged media bytes and cartridge source URI. */
internal object CemuBaseEvidence {
    val formats = setOf("wua", "wud", "wux")

    private fun recordFile(
        context: Context,
        game: Game,
    ): AtomicFile {
        require(game.systemId == "wiiu" && game.fileName.substringAfterLast('.').lowercase() in formats)
        val path = File(WiiuStorage.cartridgeRoot(context.filesDir, game.cartridgeId), "base-title-evidence.properties")
        require(path == path.canonicalFile)
        return AtomicFile(path)
    }

    fun record(
        context: Context,
        game: Game,
        media: File,
        nativeTitle: Long,
        coreSha: String,
    ) {
        val title = "%016x".format(nativeTitle)
        require(title.matches(Regex("00050000[0-9a-f]{8}")))
        require(coreSha.matches(Regex("[0-9a-f]{64}")) && media.isFile && media.length() > 0)
        val properties =
            Properties().apply {
                setProperty("title", title)
                setProperty("uri", game.fileUri)
                setProperty("length", media.length().toString())
                setProperty("sha256", ModFiles.sha256(media))
                setProperty("coreSha256", coreSha)
            }
        val file = recordFile(context, game)
        val output = file.startWrite()
        try {
            properties.store(output, "Native Cemu foreground title identity")
            file.finishWrite(output)
        } catch (failure: Throwable) {
            file.failWrite(output)
            throw failure
        }
    }

    fun resolve(
        context: Context,
        game: Game,
    ): String {
        val properties =
            runCatching {
                Properties().apply { recordFile(context, game).openRead().use(::load) }
            }.getOrElse { error("Play this cartridge once with the title-evidence enabled Cemu build first") }
        require(properties.getProperty("uri") == game.fileUri)
        val title = properties.getProperty("title")
        require(title.matches(Regex("00050000[0-9a-f]{8}")))
        val expected = properties.getProperty("length").toLong()
        val digest = MessageDigest.getInstance("SHA-256")
        var length = 0L
        requireNotNull(context.contentResolver.openInputStream(Uri.parse(game.fileUri))).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                length += count
                require(length <= expected)
                digest.update(buffer, 0, count)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        require(length == expected && hash == properties.getProperty("sha256")) {
            "Base ROM changed; replay the cartridge to renew native title evidence"
        }
        return title
    }
}
