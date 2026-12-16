package com.swordfish.lemuroid.app.shared.game.vita

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.lib.storage.FirmwareEvidence
import java.io.File

/** Native observations are evidence, not a replacement for live firmware validation at launch. */
object VitaReadiness {
    fun runtimeUnavailable(context: Context): String? {
        if (!BuildConfig.DEBUG || !BuildConfig.VITA_HOST_ENABLED) return "Vita host not packaged"
        if (Build.VERSION.SDK_INT < 28 || "arm64-v8a" !in Build.SUPPORTED_ABIS) {
            return "Vita requires Android 9 and ARM64"
        }
        val component = ComponentName(context, VitaLaunchContract.ACTIVITY)
        if (runCatching { context.packageManager.getActivityInfo(component, 0) }.isFailure) {
            return "Vita host activity missing"
        }
        val binary = File(context.applicationInfo.nativeLibraryDir, "libVita3K.so")
        if (!binary.isFile || binary.length() == 0L) return "Vita native binary unavailable"
        return null
    }

    private fun receipt(context: Context): AtomicFile =
        AtomicFile(File(context.filesDir, "cartdeck/vita-firmware-observation"))

    private fun buildIdentity(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()

    fun recordFirmwareObservation(
        context: Context,
        firmware: Boolean,
        fonts: Boolean = firmware,
    ) {
        val file = receipt(context)
        file.baseFile.parentFile?.mkdirs()
        val stream = file.startWrite()
        try {
            stream.write("${buildIdentity(context)}:$firmware:$fonts".toByteArray())
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun attempt(context: Context): File = File(context.filesDir, "cartdeck/vita-firmware-install.properties")

    fun beginFirmwareEvidence(
        context: Context,
        pup: File,
        name: String,
        nativeVersion: String,
    ) {
        val binary = File(context.applicationInfo.nativeLibraryDir, "libVita3K.so")
        val evidence = FirmwareEvidence.packageReceipt(pup, "VITA", nativeVersion, FirmwareEvidence.sha256(binary))
        evidence.setProperty("package.name", name.take(255))
        evidence.setProperty("build.identity", buildIdentity(context))
        FirmwareEvidence.write(attempt(context), evidence)
        archiveFirmwareEvidence(context, evidence)
    }

    fun finishFirmwareEvidence(
        context: Context,
        outcome: String,
        accepted: Boolean,
        mask: Int?,
    ) {
        val evidence = FirmwareEvidence.read(attempt(context)) ?: error("Vita firmware attempt receipt missing")
        evidence.setProperty("state", if (accepted) "ACCEPTED" else "FAILED")
        evidence.setProperty("outcome", outcome.take(256))
        evidence.setProperty("native.mask", mask?.toString() ?: "UNKNOWN")
        evidence.setProperty("finished.epoch.ms", System.currentTimeMillis().toString())
        FirmwareEvidence.write(attempt(context), evidence)
        archiveFirmwareEvidence(context, evidence)
    }

    private fun archiveFirmwareEvidence(
        context: Context,
        evidence: java.util.Properties,
    ) {
        val history = File(context.filesDir, "cartdeck/vita-firmware-history")
        val id = evidence.getProperty("attempt.id")
        if (id != null && Regex("[0-9a-f-]{36}").matches(id)) {
            FirmwareEvidence.write(File(history, "$id.properties"), evidence)
        }
    }

    fun firmwareRecoveryRequired(context: Context): Boolean {
        val file = attempt(context)
        return file.exists() && FirmwareEvidence.read(file)?.getProperty("state") != "ACCEPTED"
    }

    fun firmwareEvidenceSummary(context: Context): String {
        val evidence = FirmwareEvidence.read(attempt(context)) ?: return "No native installation receipt."
        val state = evidence.getProperty("state", "UNKNOWN")
        val packageName = evidence.getProperty("package.name", "PUP")
        val fingerprint = evidence.getProperty("package.sha256", "").take(12)
        return "Last attempt: $state · $packageName · PUP SHA-256 $fingerprint"
    }

    data class Components(val firmware: Boolean?, val fonts: Boolean?) {
        val ready get() = firmware == true && fonts == true
    }

    fun components(context: Context): Components {
        val unknown = Components(null, null)
        if (runtimeUnavailable(context) != null || firmwareRecoveryRequired(context)) return unknown
        return runCatching {
            val fields = receipt(context).readFully().decodeToString().split(':')
            if (fields.first() != buildIdentity(context)) return unknown
            if (fields.size != 3) return unknown
            Components(fields[1].toBooleanStrictOrNull(), fields[2].toBooleanStrictOrNull())
        }.getOrDefault(unknown)
    }

    fun lastFirmwareObservation(context: Context): Boolean? {
        val state = components(context)
        return if (state.firmware == null || state.fonts == null) null else state.ready
    }
}
