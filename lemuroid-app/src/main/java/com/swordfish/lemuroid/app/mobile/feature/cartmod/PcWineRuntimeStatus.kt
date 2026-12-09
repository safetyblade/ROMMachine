package com.swordfish.lemuroid.app.mobile.feature.cartmod

import android.content.Context
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Authoritative runtime readiness probe for CARTDECK PC Wine 10 ARM64 (PC-FINAL-01).
 *
 * Never trusts a static UI flag alone: inspects actual APK assets (`assets/cartdeck-wine/runtime.tsv`
 * and `runtime.zip`) and checks the verified extracted runtime under `filesDir/pc-wine-native/`.
 */
internal object PcWineRuntimeStatus {
    enum class State {
        NOT_PACKAGED,
        PACKAGED_READY_TO_PREPARE,
        VERIFIED_READY,
        NEEDS_REPAIR,
    }

    data class Snapshot(
        val state: State,
        val headline: String,
        val detail: String,
        val runtimeAssetsPresent: Boolean,
        val preparedRootPresent: Boolean,
        val canRepair: Boolean,
    )

    private const val ASSETS_MANIFEST = "cartdeck-wine/runtime.tsv"
    private const val ASSETS_ZIP = "cartdeck-wine/runtime.zip"
    private const val STAMP_FILE = ".cartdeck-verified-v1"

    fun inspect(
        context: Context,
        buildEnabled: Boolean,
    ): Snapshot {
        val manifestBytes =
            runCatching {
                context.assets.open(ASSETS_MANIFEST).use { it.readBytes() }
            }.getOrNull()
        val zipPresent =
            runCatching {
                context.assets.open(ASSETS_ZIP).use { true }
            }.getOrDefault(false)
        val packaged = buildEnabled && manifestBytes != null && manifestBytes.isNotEmpty() && zipPresent
        if (!packaged) {
            return Snapshot(
                state = State.NOT_PACKAGED,
                headline = "DOSBox Pure Ready · Windows Wine Runtime Not Bundled",
                detail =
                    "DOS games run directly via DOSBox Pure in this build. Windows 32-bit (.exe) games " +
                        "(such as Shandalar) require the CARTDECK PC Wine Owner-Test APK which bundles " +
                        "the ARM64 Wine 10 + WoW64 runtime.",
                runtimeAssetsPresent = false,
                preparedRootPresent = false,
                canRepair = false,
            )
        }
        val nativeDir =
            runCatching {
                File(
                    context.applicationInfo.nativeLibraryDir,
                ).canonicalPath
            }.getOrNull().orEmpty()
        val expectedKey = computeInstallKey(manifestBytes!!, nativeDir)
        val baseDir = File(context.filesDir, "pc-wine-native")
        val targetRoot = File(baseDir, expectedKey)
        val stampFile = File(targetRoot, STAMP_FILE)
        val hasStaleTrees =
            baseDir.isDirectory &&
                baseDir.listFiles().orEmpty().any { it.isDirectory && it.name != expectedKey }
        if (targetRoot.isDirectory && stampFile.isFile) {
            val recorded = runCatching { stampFile.readText(Charsets.US_ASCII).trim() }.getOrNull()
            if (recorded == expectedKey) {
                return Snapshot(
                    state = State.VERIFIED_READY,
                    headline = "Windows PC Runtime Verified & Ready (Wine 10 ARM64)",
                    detail =
                        "ARM64 Wine 10 + WoW64 PE32 translator is extracted and verified for this APK. " +
                            "DOS games continue to run via DOSBox Pure.",
                    runtimeAssetsPresent = true,
                    preparedRootPresent = true,
                    canRepair = true,
                )
            }
            return Snapshot(
                state = State.NEEDS_REPAIR,
                headline = "Windows PC Runtime Needs Repair (Wine 10 ARM64)",
                detail =
                    "The extracted Wine runtime cache did not match this APK installation. " +
                        "Tap Repair Runtime to re-verify on next launch — game folders and saves are untouched.",
                runtimeAssetsPresent = true,
                preparedRootPresent = true,
                canRepair = true,
            )
        }
        return Snapshot(
            state = State.PACKAGED_READY_TO_PREPARE,
            headline = "Windows PC Runtime Bundled (Wine 10 ARM64)",
            detail =
                "ARM64 Wine 10 + WoW64 PE32 runtime is packaged in this APK and prepares automatically on " +
                    "first Windows game launch. DOS games run via DOSBox Pure.",
            runtimeAssetsPresent = true,
            preparedRootPresent = false,
            canRepair = hasStaleTrees || targetRoot.exists(),
        )
    }

    /**
     * Runtime-only repair per PC-FINAL-01: clears only the extracted runtime cache under
     * `filesDir/pc-wine-native`, never touching cartridges, prefixes, or game saves.
     */
    fun repairRuntimeCache(context: Context): Boolean =
        runCatching {
            val baseDir = File(context.filesDir, "pc-wine-native")
            if (!baseDir.exists()) return@runCatching true
            java.nio.file.Files.walk(baseDir.toPath()).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { path ->
                    runCatching { java.nio.file.Files.deleteIfExists(path) }
                }
            }
            !baseDir.exists()
        }.getOrDefault(false)

    internal fun computeInstallKey(
        manifestBytes: ByteArray,
        canonicalNativeLibraryDir: String,
    ): String {
        val hash = MessageDigest.getInstance("SHA-256")
        hash.update(manifestBytes)
        hash.update(0)
        hash.update(canonicalNativeLibraryDir.toByteArray(StandardCharsets.UTF_8))
        return hash.digest().joinToString("") { "%02x".format(it) }.take(24)
    }
}
