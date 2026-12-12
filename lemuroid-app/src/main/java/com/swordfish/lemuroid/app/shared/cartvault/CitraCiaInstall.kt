package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.net.Uri
import com.swordfish.lemuroid.lib.mods.ModFiles
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Properties

/** Candidate maintenance library, never the shipped legacy gameplay binary. */
internal object CitraCiaInstall {
    private const val REVISION = "a0483e9abe8134ae6b290cdca7d49cb77689f05b"
    private const val LIMIT = 16L * 1024 * 1024 * 1024
    private const val SYSTEM = "00000000000000000000000000000000"
    private const val SD = "sdmc/Nintendo 3DS/$SYSTEM/$SYSTEM/title"

    fun verifiedLibrary(context: Context): File? =
        runCatching {
            val library = File(context.applicationInfo.nativeLibraryDir, "libcartdeck_cia_installer.so")
            val properties =
                Properties().apply {
                    context.assets.open("cartdeck/citra-maintenance.properties").use(::load)
                }
            require(properties.getProperty("revision") == REVISION)
            require(library.isFile && ModFiles.sha256(library) == properties.getProperty("core.sha256"))
            library
        }.getOrNull()

    /** Validate each installed content chunk, not merely installer return or TMD presence. */
    internal fun verifyContent(
        directory: File,
        expected: NintendoInstallEvidence.Title,
    ) {
        require(directory.isDirectory && directory == directory.canonicalFile)
        val entries = requireNotNull(directory.listFiles())
        require(entries.all { it.isFile && it == it.canonicalFile })
        val metadata = entries.single { it.extension == "tmd" }
        require(metadata.length() in 1L..1048576L)
        val bytes = metadata.readBytes()
        require(NintendoInstallEvidence.tmd(bytes, NintendoInstallEvidence.Format.CIA) == expected)
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val body =
            when (data.getInt(0)) {
                0x10000, 0x10003 -> 0x240
                0x10001, 0x10004 -> 0x140
                0x10002, 0x10005 -> 0x80
                else -> error("Unsupported TMD signature")
            }
        val names = mutableSetOf(metadata.name)
        var total = 0L
        repeat(expected.contents) { index ->
            val offset = body + 0x9c4 + index * 0x30
            val name = "%08x.app".format(data.getInt(offset))
            val size = data.getLong(offset + 8)
            require(size > 0 && size <= LIMIT - total && names.add(name))
            total += size
            val hash =
                bytes.copyOfRange(offset + 16, offset + 48).joinToString("") { "%02x".format(it.toInt() and 255) }
            val file = File(directory, name)
            require(file.isFile && file.length() == size && ModFiles.sha256(file) == hash) {
                "CIA content failed TMD integrity verification"
            }
        }
        require(entries.map { it.name }.toSet() == names)
    }

    fun install(
        context: Context,
        source: Uri,
        expected: NintendoInstallEvidence.Title,
        native: (File, File, Long) -> Boolean,
    ): NativeAddonStore.Receipt {
        require(expected.format == NintendoInstallEvidence.Format.CIA)
        val saves = DirectoriesManager(context).getSavesDirectory().canonicalFile
        val live = File(saves, "Citra")
        // Never infer which alternate SD identity belongs to the legacy engine.
        val sd = File(live, SD)
        require(live == live.canonicalFile && sd == sd.canonicalFile && sd.isDirectory) {
            "Initialise the bundled Citra SD storage before installing"
        }
        val store = NativeAddonStore(context, citra = true)
        check(!store.pending("citra"))
        val workspace = store.workspace()
        try {
            val input = File(workspace, "package.cia")
            val output = File(workspace, "Citra")
            check(output.mkdir())
            requireNotNull(context.contentResolver.openInputStream(source)).use {
                ModFiles.copyBounded(it, input, LIMIT)
            }
            val actual =
                input.inputStream().use {
                    NintendoInstallEvidence.inspect(it.channel, NintendoInstallEvidence.Format.CIA)
                }
            require(actual == expected)
            // Use only owner-supplied key material from the existing private Citra user dir.
            // Never include it in content receipts or archives.
            val keys = File(live, "sysdata/aes_keys.txt")
            if (keys.isFile) {
                require(keys == keys.canonicalFile && keys.length() in 1L..1048576L)
                val sysdata = File(output, "sysdata")
                check(sysdata.mkdir())
                keys.copyTo(File(sysdata, keys.name))
            }
            val type = expected.id.take(8)
            val low = expected.id.takeLast(8)
            val relative = "$SD/$type/$low/content"
            val destination = File(live, relative)
            require(destination == destination.canonicalFile && !destination.exists())
            check(native(output, input, expected.id.toLong(16))) { "Citra native installer rejected the CIA" }
            val content = File(output, relative)
            verifyContent(content, expected)
            check(content.renameTo(File(workspace, "payload-0")))
            return store.install(
                workspace,
                "citra",
                expected.id,
                when (type) {
                    "0004000e" -> "Title update"
                    "0004008c" -> "DLC"
                    else -> "Installed title"
                },
                listOf("Citra/$relative"),
            )
        } finally {
            File(workspace, "package.cia").delete()
            File(workspace, "Citra").deleteRecursively()
            store.discardUnrecorded(workspace)
        }
    }
}
