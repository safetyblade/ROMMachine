package com.swordfish.lemuroid.app.shared.game

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.shared.support.SupportReport
import java.util.Properties

internal object PlayFailureEvidence {
    fun build(
        context: Context,
        record: Properties,
        code: String,
    ): String {
        val manager = context.getSystemService(ActivityManager::class.java)
        val exit =
            if (Build.VERSION.SDK_INT >= 30) {
                findExit(
                    context,
                    record,
                )?.let(SessionExitEvidence::render)
            } else {
                null
            }
        val provenance =
            runCatching {
                context.assets.open("cartdeck/play-modern.properties").use {
                        input ->
                    Properties().apply { load(input) }
                }
            }.getOrDefault(Properties())
        val revision = provenance.getProperty("revision", provenance.getProperty("upstream.revision", "unavailable"))
        val checksum = provenance.getProperty("core.sha256", "unavailable")
        val stage = record.getProperty("stage", "REQUESTED")
        val error = record.getProperty("error", "none")
        val abis = Build.SUPPORTED_ABIS.joinToString()
        val gles = manager.deviceConfigurationInfo.reqGlEsVersion.toString(16)
        val host = com.swordfish.lemuroid.lib.BuildConfig.NATIVE_HOST_VERSION
        val selectedVersion =
            record.getProperty("selectedVersion")?.takeUnless { it == "unavailable" } ?: SupportReport.NOT_CAPTURED
        val selectedSHA =
            record.getProperty("selectedSHA256")?.takeIf { it.matches(Regex("[a-fA-F0-9]{64}")) }
                ?: SupportReport.NOT_CAPTURED
        val glVendor = record.getProperty("glVendor", "unavailable before frontend draw")
        val glRenderer = record.getProperty("glRenderer", "unavailable before frontend draw")
        val glVersion = record.getProperty("glVersion", "unavailable before frontend draw")
        val report =
            listOf(
                "CARTDECK PS2 launch diagnostic",
                "app=${BuildConfig.VERSION_NAME}; versionCode=${BuildConfig.VERSION_CODE}",
                "engine=Play!; host=LibretroDroid; hostBuild=$host; bundledEngineRevision=$revision",
                "processName=${context.packageName}:game",
                "pid=${record.getProperty("pid", SupportReport.NOT_CAPTURED)}",
                "bundledEngineSHA256=$checksum",
                "selectedEngineVersion=$selectedVersion; selectedEngineSHA256=$selectedSHA",
                "device=${Build.MANUFACTURER} ${Build.MODEL}; sdk=${Build.VERSION.SDK_INT}; abi=$abis",
                "advertisedGLES=$gles; lastVerifiedStage=$stage",
                "GL_VENDOR=$glVendor; GL_RENDERER=$glRenderer; GL_VERSION=$glVersion",
                "failure=$code; containedError=$error",
                "nativeError=${error.takeIf { it.startsWith("LIBRETRO_HOST_ERROR_") } ?: SupportReport.NOT_CAPTURED}",
                "diagnosticTail=${record.getProperty("diagnosticTail", SupportReport.NOT_CAPTURED)}",
                "requestedEngine=Play!",
                "actualEngine=${if (stage == "CORE_FRAME" || stage == "CLEAN_EXIT") "Play!" else "UNKNOWN"}",
                "stageTime=${record.getProperty("stageTime", "NOT_CAPTURED")}",
                "coreFrameCount=${record.getProperty("coreFrameCount", "NOT_CAPTURED")}",
                "lastCoreFrameAt=${record.getProperty("lastCoreFrameAt", "NOT_CAPTURED")}",
                "frameProgress=${record.getProperty("frameProgress", "NOT_CAPTURED")}",
                "saveWrite=${record.getProperty("saveWrite", "UNKNOWN")}",
                "saveScope=${record.getProperty("saveScope", "UNKNOWN")}",
                "saveWriteAt=${record.getProperty("saveWriteAt", "NOT_CAPTURED")}",
                exit ?: "androidProcessExit=NOT_CAPTURED",
                "Core frame submission alone does not prove gameplay, sound, input or saves.",
            ).joinToString("\n")
        return report
    }

    fun exitReason(
        context: Context,
        record: Properties,
    ): Int? = if (Build.VERSION.SDK_INT >= 30) findExit(context, record)?.reason else null

    fun disposition(
        context: Context,
        record: Properties,
    ): SessionExitEvidence.Disposition {
        val shared = GameSessionCheckpoint(context)
        val session = record.getProperty("session")
        val current =
            shared.read()?.takeIf {
                session != null && it.getProperty("session") == session &&
                    it.getProperty("pid") == record.getProperty("pid")
            }
        if (current != null && shared.isLive(current)) return SessionExitEvidence.Disposition.UNRESOLVED
        return SessionExitEvidence.disposition(
            exitReason(context, record),
            record.getProperty("error")?.isNotBlank() == true,
            current?.getProperty("shutdownIntent"),
            current?.getProperty("visibility") == "BACKGROUND",
        )
    }

    fun exitSnapshot(
        context: Context,
        record: Properties,
    ): SupportReport.AndroidExitStatus? =
        if (Build.VERSION.SDK_INT >= 30) findExit(context, record)?.let { SessionExitEvidence.snapshot(it) } else null

    @RequiresApi(30)
    private fun findExit(
        context: Context,
        record: Properties,
    ): ApplicationExitInfo? =
        SessionExitEvidence.find(
            context,
            "${context.packageName}:game",
            record.getProperty("pid")?.toIntOrNull() ?: 0,
            record.getProperty("started")?.toLongOrNull() ?: 0,
            record.getProperty("session"),
        )
}
