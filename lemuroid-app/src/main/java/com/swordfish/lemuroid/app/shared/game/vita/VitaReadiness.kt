package com.swordfish.lemuroid.app.shared.game.vita

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.swordfish.lemuroid.BuildConfig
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

    data class Components(val firmware: Boolean?, val fonts: Boolean?) {
        val ready get() = firmware == true && fonts == true
    }

    fun components(context: Context): Components {
        val unknown = Components(null, null)
        if (runtimeUnavailable(context) != null) return unknown
        return runCatching {
            val fields = receipt(context).readFully().decodeToString().split(':')
            if (fields.first() != buildIdentity(context)) return unknown
            if (fields.size == 2 && fields[1] == "true") return Components(true, true)
            if (fields.size != 3) return unknown
            Components(fields[1].toBooleanStrictOrNull(), fields[2].toBooleanStrictOrNull())
        }.getOrDefault(unknown)
    }

    fun lastFirmwareObservation(context: Context): Boolean? {
        val state = components(context)
        return if (state.firmware == null || state.fonts == null) null else state.ready
    }
}
