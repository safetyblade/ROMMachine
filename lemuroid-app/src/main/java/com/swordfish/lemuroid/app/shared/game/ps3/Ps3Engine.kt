package com.swordfish.lemuroid.app.shared.game.ps3

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.Properties

object Ps3Engine {
    // ARMSX3 d396f0b6 returns system_state directly. RSX timing is not proof of display presentation.
    fun hasFrameTiming(
        bootAccepted: Boolean,
        state: Int,
        periodNs: Long,
    ): Boolean = bootAccepted && state == 3 && periodNs > 0

    // Ordinals verified against the pinned upstream ARMSX3.kt and System.h contract.
    fun armsx3StateName(state: Int): String =
        listOf("STOPPED", "LOADING", "STOPPING", "RUNNING", "PAUSED", "FROZEN", "READY", "STARTING")
            .getOrNull(state) ?: "UNKNOWN_STATE"

    fun armsx3BootResultName(result: Int): String =
        listOf(
            "NO_ERRORS", "GENERIC_ERROR", "NOTHING_TO_BOOT", "WRONG_DISC_LOCATION",
            "INVALID_FILE_OR_FOLDER", "INVALID_BDVD_FOLDER", "INSTALL_FAILED", "DECRYPTION_ERROR",
            "FILE_CREATION_ERROR", "FIRMWARE_MISSING", "FIRMWARE_VERSION", "UNSUPPORTED_DISC_TYPE",
            "SAVESTATE_CORRUPTED", "SAVESTATE_VERSION_UNSUPPORTED", "STILL_RUNNING", "ALREADY_ADDED",
            "CURRENTLY_RESTRICTED", "DATABASE_CONFIG_MISSING",
        ).getOrNull(result) ?: "UNKNOWN_BOOT_RESULT"

    const val ARMSX3_REVISION = "d396f0b6b8372789e6423a4f4d242cab4c5135eb"
    const val RPCS3_REVISION = "993a9914a05361e6b3afe0487c463d9cb5f5b12b"
    val CONTROLLER = com.swordfish.touchinput.radial.settings.TouchControllerID.PSX_DUALSHOCK
    const val ACTIVITY = "com.swordfish.lemuroid.app.debug.ps3.Ps3RuntimeActivity"

    fun binary(id: String): String =
        when (id) {
            "armsx3" -> "libarmsx3-core.so"
            "rpcs3-libretro" -> "librpcs3_libretro.so"
            else -> error("Unknown PS3 engine")
        }

    fun store(
        files: File,
        id: String,
    ) = com.swordfish.lemuroid.app.shared.game.xbox.XboxEngineStore(
        File(files, "native-engines/ps3/$id"),
        binary(id),
        setOf(binary(id)),
        "$id.properties",
    )

    fun install(
        context: Context,
        id: String,
    ): com.swordfish.lemuroid.app.shared.game.xbox.XboxEngineStore.Selection {
        val properties = Properties().apply { context.assets.open("cartdeck/ps3/$id.properties").use(::load) }
        val notices = context.assets.open("cartdeck/ps3/$id-licenses.zip").use { it.readBytes() }
        return store(context.filesDir, id).install(File(context.applicationInfo.nativeLibraryDir), properties, notices)
    }

    fun readiness(
        context: Context,
        id: String,
    ): String? {
        if (android.os.Build.VERSION.SDK_INT < 33 || "arm64-v8a" !in android.os.Build.SUPPORTED_ABIS) {
            return "PS3 requires ARM64 Android 13 or newer."
        }
        val manifest =
            runCatching {
                Properties().apply { context.assets.open("cartdeck/ps3/$id.properties").use(::load) }
            }.getOrNull() ?: return "PS3 engine is not packaged in this build. Your games and saves are retained."
        val revision = if (id == "armsx3") ARMSX3_REVISION else RPCS3_REVISION
        if (manifest.getProperty("revision") != revision) {
            return "PS3 engine provenance does not match the pinned source."
        }
        val file = File(context.applicationInfo.nativeLibraryDir, binary(id))
        if (!file.isFile) return "PS3 native engine is missing."
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val b = ByteArray(65536)
            while (true) {
                val n = input.read(b)
                if (n < 0) break
                digest.update(b, 0, n)
            }
        }
        if (digest.digest().joinToString("") {
                "%02x".format(it)
            } != manifest.getProperty("core.sha256")
        ) {
            return "PS3 engine integrity check failed."
        }
        return null
    }
}
