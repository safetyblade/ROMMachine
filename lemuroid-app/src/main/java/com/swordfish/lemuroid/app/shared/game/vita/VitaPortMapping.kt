package com.swordfish.lemuroid.app.shared.game.vita

import java.io.File
import java.io.InputStream

/** A reviewable transfer, never a permission grant. All paths below the mount are relative. */
internal data class VitaPortMapping(
    val title: String,
    val shared: Boolean,
    val folder: String,
    val subfolder: String = "",
    val strip: String? = null,
    val required: List<String> = emptyList(),
) {
    val prefix = subfolder.takeIf { it.isNotEmpty() }?.plus("/").orEmpty()
    val guest = (if (shared) "ux0:/data/" else "ux0:/app/$title/") + folder + "/" + prefix

    init {
        requireNotNull(VitaLaunchContract.installedTitleUri(title))
        VitaPort.destination(title, folder)
        if (shared) VitaPort.allowedShared(title, folder, "")
        if (subfolder.isNotEmpty()) validatePath(subfolder)
        strip?.let { validatePath(it) }
        required.forEach { validatePath(it) }
    }

    fun validateStage(stage: File) {
        required.forEach { path ->
            val file = File(stage, prefix + path)
            require(file.canonicalFile == file.absoluteFile && file.isFile && file.canRead() && file.length() > 0) {
                "Missing required resource: $path. Choose the matching archive or add the missing file."
            }
        }
    }

    companion object {
        private fun validatePath(value: String) {
            val parts = value.split('/')
            require(value.length <= 512 && parts.size <= 16)
            parts.forEach {
                VitaGameData.folder(it)
                require(it.lowercase() !in setOf("tai", "ur0", "os0", "vs0", "appmeta", "patch", "addcont", "plugins"))
            }
            require(!VitaPort.personal(value)) { "Choose a resource path outside player data." }
        }

        fun read(
            input: InputStream,
            id: String,
        ): VitaPortMapping {
            val bytes = ByteArray(16385)
            var n = 0
            while (n < bytes.size) {
                val size = input.read(bytes, n, bytes.size - n)
                if (size < 0) break
                require(size > 0)
                n += size
            }
            require(n in 1..16384) { "Select a UTF-8 recipe up to 16 KiB." }
            val lines = bytes.decodeToString(0, n, throwOnInvalidSequence = true).lines().filter { it.isNotEmpty() }
            require(lines.firstOrNull() == "VITA-DATA-1") { "Unsupported Vita installation recipe." }
            val fields = lines.drop(1).groupBy({ it.substringBefore('=') }, { it.substringAfter('=', "") })
            require(fields.keys.all { it in setOf("title", "target", "strip", "require") })
            require(fields["title"]?.singleOrNull() == id) { "Recipe is for a different application." }
            val target = requireNotNull(fields["target"]?.singleOrNull())
            val shared = target.startsWith("ux0:/data/")
            val root = if (shared) "ux0:/data/" else "ux0:/app/$id/"
            require(target.startsWith(root)) { "Use the selected application's resource folder or a port data folder." }
            val path = target.removePrefix(root).removeSuffix("/")
            val tail = path.substringAfter('/', "")
            require(!path.endsWith('/'))
            return VitaPortMapping(
                id,
                shared,
                path.substringBefore('/'),
                tail,
                fields["strip"]?.single(),
                fields["require"].orEmpty(),
            )
        }
    }
}
