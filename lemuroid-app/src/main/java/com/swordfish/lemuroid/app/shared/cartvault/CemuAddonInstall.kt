package com.swordfish.lemuroid.app.shared.cartvault

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Xml
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.mods.ModFiles
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Decrypted, extracted Cemu titles only. The pinned CafeTitleList::ScanMLCPath
 * enumerates usr/title/<type>/<low id>/code, content, meta and parses XML.
 * No encrypted NUS package or entitlement handling is implemented here.
 */
internal object CemuAddonInstall {
    data class Identity(val id: String, val version: String)

    private const val LIMIT = 32L * 1024 * 1024 * 1024

    fun identity(input: InputStream): Identity {
        val buffer = ByteArray(1048577)
        var bytes = 0
        while (bytes < buffer.size) {
            val count = input.read(buffer, bytes, buffer.size - bytes)
            if (count < 0) break
            bytes += count
        }
        require(bytes in 1..1048576)
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(ByteArrayInputStream(buffer, 0, bytes), "UTF-8")
        val fields = mutableMapOf<String, String>()
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            require(parser.eventType != XmlPullParser.DOCDECL && parser.depth <= 16)
            if (parser.eventType == XmlPullParser.START_TAG && parser.depth == 2 &&
                parser.name in setOf("title_id", "title_version")
            ) {
                val name = parser.name
                require(fields.put(name, parser.nextText().trim()) == null)
            }
            parser.nextToken()
        }
        val id = requireNotNull(fields["title_id"]).lowercase()
        val version = requireNotNull(fields["title_version"])
        require(id.matches(Regex("[0-9a-f]{16}")) && version.matches(Regex("[0-9a-fA-F]{1,8}")))
        return Identity(id, version)
    }

    val extractedBaseFormats = setOf("rpx", "elf", "tmd")

    private fun baseId(
        context: Context,
        game: Game,
    ): String {
        val extension = game.fileName.substringAfterLast('.').lowercase()
        require(game.systemId == "wiiu")
        if (extension in CemuBaseEvidence.formats) return CemuBaseEvidence.resolve(context, game)
        require(extension in extractedBaseFormats)
        val uri = Uri.parse(game.fileUri)
        val metadata =
            if (uri.scheme == "file") {
                val source = File(requireNotNull(uri.path)).canonicalFile
                val parent = requireNotNull(source.parentFile)
                val root = if (parent.name == "code") requireNotNull(parent.parentFile) else parent
                listOf("meta/meta.xml", "code/app.xml").map { name ->
                    val file = File(root, name)
                    require(file == file.canonicalFile && file.isFile)
                    Uri.fromFile(file)
                }
            } else {
                require(DocumentsContract.isTreeUri(uri))
                val id = DocumentsContract.getDocumentId(uri)
                require('/' in id)
                val parent = id.substringBeforeLast('/')
                val root = if (parent.substringAfterLast('/') == "code") parent.substringBeforeLast('/') else parent
                listOf("meta/meta.xml", "code/app.xml").map { name ->
                    DocumentsContract.buildDocumentUriUsingTree(uri, "$root/$name")
                }
            }
        val titles =
            metadata.map { document ->
                requireNotNull(context.contentResolver.openInputStream(document)).use(::identity)
            }
        require(titles[0].id == titles[1].id && titles[0].id.startsWith("00050000"))
        return titles[0].id
    }

    fun install(
        context: Context,
        source: Uri,
        game: Game,
    ): NativeAddonStore.Receipt {
        val cartridge = UUID.fromString(game.cartridgeId).toString()
        require(cartridge == game.cartridgeId)
        val base = baseId(context, game)
        val store = NativeAddonStore(context)
        check(!store.pending("cemu"))
        val workspace = store.workspace()
        try {
            val root = checkNotNull(DocumentFile.fromTreeUri(context, source))
            require(root.isDirectory)
            val payload = File(workspace, "payload-0")
            check(payload.mkdir())
            val required = setOf("code", "content", "meta")
            val children = root.listFiles().toList()
            require(children.map { it.name }.toSet().containsAll(required))
            require(children.filter { it.name in required }.all { it.isDirectory })
            var count = 0
            var bytes = 0L

            fun copy(
                document: DocumentFile,
                target: File,
                depth: Int,
            ) {
                require(++count <= 50000 && depth <= 32 && target == target.canonicalFile)
                if (document.isDirectory) {
                    check(target.mkdir())
                    val entries = document.listFiles()
                    require(entries.map { it.name?.lowercase() }.distinct().size == entries.size)
                    entries.forEach { child ->
                        val name = requireNotNull(child.name)
                        require(
                            name.isNotBlank() && name !in setOf(".", "..") &&
                                name.none { it == '/' || it == '\\' || it.code < 32 },
                        )
                        copy(child, File(target, name), depth + 1)
                    }
                } else {
                    require(document.isFile && document.length() in 0..LIMIT - bytes)
                    val expected = document.length()
                    val copied =
                        requireNotNull(context.contentResolver.openInputStream(document.uri)).use {
                            ModFiles.copyBounded(it, target, LIMIT - bytes)
                        }
                    require(copied == expected)
                    bytes += copied
                }
            }

            required.sorted().forEach { name ->
                copy(children.single { it.name == name }, File(payload, name), 0)
            }
            val meta = File(payload, "meta/meta.xml").inputStream().use(::identity)
            val app = File(payload, "code/app.xml").inputStream().use(::identity)
            require(meta.id == app.id && meta.id.substring(8) == base.substring(8))
            require(meta.id.substring(0, 8) in setOf("0005000e", "0005000c"))
            require(meta.version.toLong(16) == app.version.toLong(16))
            require(File(payload, "content").listFiles()?.isNotEmpty() == true)
            val type = meta.id.substring(0, 8)
            val low = meta.id.substring(8)
            return store.install(
                workspace,
                "cemu",
                meta.id,
                if (type == "0005000e") "Title update" else "DLC",
                listOf("native/wiiu/cartridges/$cartridge/saves/Cemu/mlc01/usr/title/$type/$low"),
            )
        } finally {
            store.discardUnrecorded(workspace)
        }
    }
}
