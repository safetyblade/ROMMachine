package com.swordfish.lemuroid.app.shared.game.ps3

import android.content.Context
import android.os.Build
import com.swordfish.lemuroid.app.shared.game.NativeSessionJournal
import com.swordfish.lemuroid.app.shared.game.SessionExitEvidence
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.storage.FirmwareEvidence
import java.io.File
import java.util.Properties

/** Last game attempt only; independent of firmware setup and native process lifetime. */
internal object Ps3LaunchReceipt {
    private const val FILE_NAME = "last-game-launch.properties"
    private val sampleKeys =
        setOf(
            "engine_revision",
            "selectedEngineSHA256",
            "viewport",
            "surface_attached",
            "frame_period_ns",
            "native_state",
            "guest_progress",
            "guest_progress_count",
            "android_api",
            "first_frame",
            "firmware",
            "thermal",
            "system_total_memory_kib",
            "system_available_memory_kib",
            "system_low_memory",
            "process_rss_kib",
            "process_peak_rss_kib",
            "host_stage",
            "renderer_ready",
            "image_width",
            "image_height",
            "presented_image_callbacks",
            "audio_submitted_frames",
            "host_paused",
            "native_error",
            "guest_boot_status",
            "main_processor",
            "compilation_processor",
            "ppu_compile_state",
            "rsx_thread_id",
            "run_calls",
            "run_returns",
            "run_age_ms",
            "gpu_operation",
            "gpu_operation_age_ms",
            "max_frame_fence_wait_us",
        )

    fun write(
        root: File,
        attemptId: String,
        engine: String,
        outcome: String,
        hostPhase: String,
        lastStage: String,
        bootResult: String,
        mediaKind: String,
        presentationObserved: Boolean,
        sample: String,
        process: String? = null,
        pid: Int? = null,
        started: Long? = null,
        session: String? = null,
    ) {
        val values =
            Properties().apply {
                setProperty("attempt", attemptId)
                process?.let { setProperty("process", it) }
                pid?.let { setProperty("pid", it.toString()) }
                started?.let { setProperty("started", it.toString()) }
                session?.let { setProperty("session", it) }
                setProperty("engine", engine)
                setProperty("outcome", outcome)
                setProperty("host_phase", hostPhase)
                setProperty("last_verified_stage", lastStage)
                setProperty("boot_result", SupportReport.sanitise(bootResult).take(512))
                setProperty("media_kind", mediaKind)
                setProperty("presentation_observed", presentationObserved.toString())
                setProperty("gameplay", "UNVERIFIED")
                setProperty("timestamp_epoch_ms", System.currentTimeMillis().toString())
                sample.lineSequence().forEach { line ->
                    val key = line.substringBefore('=')
                    if (key in sampleKeys) {
                        setProperty("sample.$key", SupportReport.sanitise(line.substringAfter('=')).take(512))
                    }
                }
            }
        FirmwareEvidence.write(File(root, FILE_NAME), values)
    }

    fun read(
        root: File,
        context: Context? = null,
    ): String? {
        val values = FirmwareEvidence.read(File(root, FILE_NAME)) ?: return null
        val exitEvidence =
            if (context != null && Build.VERSION.SDK_INT >= 30 && values.getProperty("outcome") == "IN_PROGRESS") {
                val process = values.getProperty("process")
                val pid = values.getProperty("pid")?.toIntOrNull()
                val started = values.getProperty("started")?.toLongOrNull()
                if (process != null && pid != null && started != null) {
                    SessionExitEvidence.find(context, process, pid, started, values.getProperty("session"))
                        ?.let(SessionExitEvidence::render)
                } else {
                    NativeSessionJournal.exitEvidenceForReceipt(
                        context,
                        root,
                        values.getProperty("timestamp_epoch_ms")?.toLongOrNull() ?: 0L,
                    )
                }
            } else {
                null
            }
        return buildString {
            appendLine("CARTDECK PS3 launch receipt v1")
            values.stringPropertyNames().sorted().forEach { key ->
                appendLine("$key=${values.getProperty(key)}")
            }
            if (exitEvidence != null) {
                appendLine()
                appendLine("matched_android_exit:")
                appendLine(SupportReport.sanitise(exitEvidence).take(16000))
            }
        }.trimEnd()
    }
}
