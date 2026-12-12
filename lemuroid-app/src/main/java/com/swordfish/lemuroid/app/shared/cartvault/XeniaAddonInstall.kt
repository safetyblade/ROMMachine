package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.net.Uri
import com.swordfish.lemuroid.lib.mods.ModFiles
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Native XenDroid standalone installer extracts the package into a private staging content root. */
internal object XeniaAddonInstall {
    data class Identity(val title: String, val type: String, val kind: String)

    fun identify(input: InputStream): Identity? =
        runCatching {
            val header = ByteArray(0x3AD)
            java.io.DataInputStream(input).readFully(header)
            require(header.copyOfRange(0, 4).toString(Charsets.US_ASCII) in setOf("CON ", "LIVE", "PIRS"))
            val metadata = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            require(metadata.getInt(0x3A9) == 0 && metadata.getInt(0x360) != 0)
            val type = metadata.getInt(0x344)
            val kind =
                when (type) {
                    2 -> "DLC"
                    0xB0000 -> "Title update"
                    else -> error("Only DLC and title updates are permitted")
                }
            Identity("%08X".format(metadata.getInt(0x360)), "%08X".format(type), kind)
        }.getOrNull()

    fun install(
        context: Context,
        source: Uri,
        expected: Identity,
        nativeInstall: (File, File) -> Int,
    ): NativeAddonStore.Receipt {
        val store = NativeAddonStore(context)
        check(!store.pending("xenia"))
        val workspace = store.workspace()
        try {
            val inputRoot = File(workspace, "input")
            check(inputRoot.mkdir())
            val name =
                androidx.documentfile.provider.DocumentFile.fromSingleUri(context, source)?.name
                    ?: error("Package filename is unavailable")
            require(name.matches(Regex("[A-Za-z0-9_-]{1,80}"))) {
                "Select an original extensionless Xbox 360 package with its safe original name"
            }
            val staged = File(inputRoot, name)
            requireNotNull(context.contentResolver.openInputStream(source)).use {
                ModFiles.copyBounded(it, staged, 16L * 1024 * 1024 * 1024)
            }
            require(staged.inputStream().use(::identify) == expected) { "Package identity changed" }
            val nativeRoot = File(workspace, "native-output")
            check(nativeRoot.mkdir())
            val status = nativeInstall(staged, nativeRoot)
            check(status == 0) { "Xenia rejected the package (status $status)" }
            val base = "0000000000000000/${expected.title}"
            val dataPath = "$base/${expected.type}/$name"
            val headerPath = "$base/Headers/${expected.type}/$name.header"
            val data = File(nativeRoot, dataPath)
            val header = File(nativeRoot, headerPath)
            require(data.isDirectory && data == data.canonicalFile)
            require(header.isFile && header == header.canonicalFile && header.length() > 0)
            require(data.listFiles()?.isNotEmpty() == true)
            check(data.renameTo(File(workspace, "payload-0")))
            check(header.renameTo(File(workspace, "payload-1")))
            return store.install(
                workspace,
                "xenia",
                expected.title,
                expected.kind,
                listOf("native/xbox360/content/$dataPath", "native/xbox360/content/$headerPath"),
            )
        } finally {
            File(workspace, "native-output").deleteRecursively()
            File(workspace, "input").deleteRecursively()
            store.discardUnrecorded(workspace)
        }
    }
}
