package com.swordfish.lemuroid.app.shared.game.vita

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Only the private Vita3K filesystem, under the game or maintenance lease. */
internal object VitaDependencies {
    data class Module(
        val name: String,
        val version: String,
        val path: String,
        val guide: String,
        val url: String,
        val digest: String? = null,
        val alternative: String? = null,
    )

    val shader =
        Module(
            "libshacccg.suprx",
            "User supplied",
            "ux0/data/libshacccg.suprx",
            "Extract from your own Vita. GTA also checks ur0:data. The launcher links the library there for this port.",
            "https://samilops2.gitbook.io/vita-troubleshooting-guide/shader-compiler/extract-libshacccg.suprx",
        )
    val bridge =
        Module(
            "kubridge.skprx",
            "0.1",
            "ur0/tai/kubridge.skprx",
            "GTA needs a guest module. Vita3K implements memory and exception operations internally.",
            "https://github.com/TheOfficialFloW/kubridge/releases/download/v0.1/kubridge.skprx",
            "0773d8d23e1d6e3e177788f073e16ae154bb38ba4d1df523cad9a92998107106",
        )
    val fix =
        Module(
            "fd_fix.skprx",
            "1.0",
            "ur0/tai/fd_fix.skprx",
            "Optional storage only. Vita3K keeps open files on pause. Do not combine with rePatch.",
            "https://github.com/TheOfficialFloW/FdFix/releases/download/v1.0/fd_fix.skprx",
            "f3f1f3eb57d98377de5584113f8de1334b8373da8c79220d9d6af5a30f74d8d2",
            "rePatch.skprx",
        )
    val modules = listOf(shader, bridge, fix)
    private const val LIMIT = 16777216L
    private const val CONFIG = "# CARTDECK GTASA0000 session\n*KERNEL\nur0:tai/kubridge.skprx\n"

    private fun path(
        root: File,
        name: String,
    ): File =
        File(root, name).also {
            require(it.absoluteFile == it.canonicalFile && !Files.isSymbolicLink(it.toPath())) {
                "Redirected Vita path. Check storage."
            }
        }

    private fun validate(
        file: File,
        module: Module,
    ) {
        require(file.isFile && file.length() in 52..LIMIT) { "Invalid module size." }
        if (module.digest == null) {
            require(file.inputStream().use(VitaGameData::shaderHeader)) { "Choose an extracted Vita shader library." }
        } else {
            val hash =
                MessageDigest.getInstance(
                    "SHA-256",
                ).digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            require(hash == module.digest) { "Use the original ${module.name} v${module.version} release." }
        }
    }

    fun valid(
        root: File,
        module: Module,
    ) = runCatching { validate(path(root, module.path), module) }.isSuccess

    internal fun validBridge(
        root: File,
        relative: String,
    ) = runCatching { validate(path(root, relative), bridge) }.isSuccess

    private fun custom(root: File) = listOf("ux0", "ur0").any { path(root, "$it/tai/config.txt").exists() }

    fun managed(root: File) = !custom(root) && valid(root, bridge)

    fun change(
        root: File,
        module: Module,
        input: InputStream?,
        replace: Boolean,
    ) {
        require(module in modules)
        clearSession(root)
        val target = path(root, module.path)
        val parent = requireNotNull(target.parentFile)
        require(parent.isDirectory || parent.mkdirs())
        if (module != shader) {
            require(
                !custom(root),
            ) { "Existing guest taiHEN configuration preserved. Manage it separately." }
        }
        require(!target.exists() || target.isFile)
        if (input == null) require(replace)
        if (input == null) {
            check(target.delete()) { "File could not be removed." }
            return
        }
        val stage = File.createTempFile("module-", ".tmp", parent)
        try {
            stage.outputStream().use { out ->
                val buffer = ByteArray(65536)
                var size = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    size += count
                    require(size <= LIMIT) { "Module exceeds 16 MiB." }
                    out.write(buffer, 0, count)
                }
                out.fd.sync()
            }
            validate(stage, module)
            if (!replace && target.exists()) {
                require(target.length() == stage.length() && target.readBytes().contentEquals(stage.readBytes())) {
                    "File present. Use Replace to confirm."
                }
                return
            }
            Files.move(stage.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            stage.delete()
        }
    }

    fun externalShader(root: File) =
        listOf(ALIAS, "ur0/data/external/libshacccg.suprx").any {
            runCatching { validate(path(root, it), shader) }.isSuccess
        }

    private const val ALIAS = "ur0/data/libshacccg.suprx"
    private const val TAI = "ur0/tai/config.txt"

    private const val MARKER = "ur0/data/.cartdeck-gtasa-shader"

    fun clearSession(root: File) {
        val config = path(root, TAI)
        if (config.isFile && config.length() == CONFIG.length.toLong() && config.readText() == CONFIG) {
            check(config.delete()) { "Cannot detach GTA guest modules." }
        }
        val marker = path(root, MARKER)
        if (marker.isFile) {
            val alias = path(root, ALIAS)
            if (alias.isFile && Files.isSameFile(alias.toPath(), marker.toPath())) {
                check(alias.delete()) { "Cannot detach GTA shader library." }
            }
            check(marker.delete())
        }
    }

    fun prepare(
        root: File,
        id: String,
    ) {
        clearSession(root)
        if (id != VitaGameData.GTA) return
        VitaGameData.launchIssue(root, id)?.let { error(it) }
        val alias = path(root, ALIAS)
        if (!alias.exists() && !path(root, "ur0/data/external/libshacccg.suprx").exists()) {
            check(valid(root, shader)) { "Reimport the Vita shader library." }
            val parent = requireNotNull(alias.parentFile)
            check(parent.isDirectory || parent.mkdirs())
            val marker = path(root, MARKER)
            Files.createLink(marker.toPath(), path(root, shader.path).toPath())
            Files.createLink(alias.toPath(), marker.toPath())
        } else {
            check(externalShader(root)) { "Invalid external GTA shader library. Existing data preserved." }
        }
        if (managed(root)) {
            val config = path(root, TAI)
            val temp = File.createTempFile("session-", ".tmp", config.parentFile)
            try {
                temp.writeText(CONFIG)
                Files.move(temp.toPath(), config.toPath())
            } finally {
                temp.delete()
            }
        }
    }
}
