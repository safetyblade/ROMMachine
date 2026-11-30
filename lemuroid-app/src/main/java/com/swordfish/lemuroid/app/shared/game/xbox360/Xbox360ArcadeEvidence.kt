package com.swordfish.lemuroid.app.shared.game.xbox360

import java.io.File
import java.io.RandomAccessFile

/** Read-only evidence, never an entitlement decision or a guest sign-in claim. */
internal class Xbox360ArcadeEvidence(
    private val data: File,
    private val expectedProfile: String,
    private val expectedMask: Int,
) {
    private val config = File(data, "config/xenia.config.toml")
    private val log = File(data, "logs/xenia.log")

    private data class Stamp(val modified: Long, val length: Long)

    private fun stamp(file: File): Stamp = Stamp(file.lastModified(), file.length())

    private val beforeConfig = stamp(config)
    private val beforeLog = stamp(log)

    private fun readBounded(file: File): String? =
        runCatching {
            if (!file.isFile || file.length() > 131072L) return@runCatching null
            RandomAccessFile(file, "r").use { input ->
                val bytes = ByteArray(input.length().coerceAtMost(131072L).toInt())
                input.readFully(bytes)
                bytes.toString(Charsets.UTF_8)
            }
        }.getOrNull()

    fun summary(): String {
        val current = stamp(config)
        val body = readBounded(config)
        val profile =
            body?.let {
                Regex("""(?m)^\s*logged_profile_slot_0_xuid\s*=\s*["']([0-9a-fA-F]{16})["']""")
                    .find(it)?.groupValues?.get(1)
            }
        val mask =
            body?.let {
                Regex("""(?m)^\s*license_mask\s*=\s*(0x[0-9a-fA-F]+|[0-9]+)""")
                    .find(it)?.groupValues?.get(1)
            }?.let {
                if (it.startsWith("0x")) it.drop(2).toIntOrNull(16) else it.toIntOrNull()
            }
        val profileStatus =
            when {
                profile == null -> "UNAVAILABLE"
                profile.equals(expectedProfile, ignoreCase = true) -> "MATCH"
                else -> "DIFFERENT"
            }
        val maskStatus =
            when (mask) {
                null -> "UNAVAILABLE"
                expectedMask -> "MATCH"
                else -> "DIFFERENT"
            }
        val configState =
            when {
                body == null -> "UNAVAILABLE"
                current != beforeConfig -> "CHANGED_SINCE_LAUNCH"
                else -> "UNCHANGED_PREEXISTING"
            }
        val logState =
            when {
                !log.isFile -> "UNAVAILABLE"
                stamp(log) == beforeLog -> "UNCHANGED_PREEXISTING"
                else -> "CHANGED_SINCE_LAUNCH"
            }
        // Config is on disk, not proof that the native cvars were consumed.
        // No raw config, log contents, profile identifiers or paths are exported.
        return "xbla_config_on_disk=$configState; slot0_requested_match=$profileStatus; " +
            "license_mask_requested_match=$maskStatus; xenia_log=$logState; " +
            "effective_native_license=UNVERIFIED"
    }
}
