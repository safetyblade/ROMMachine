package com.swordfish.lemuroid.app.shared.game.ps3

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
    ) {
        val values =
            Properties().apply {
                setProperty("attempt", attemptId)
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

    fun read(root: File): String? {
        val values = FirmwareEvidence.read(File(root, FILE_NAME)) ?: return null
        return buildString {
            appendLine("CARTDECK PS3 launch receipt v1")
            values.stringPropertyNames().sorted().forEach { key ->
                appendLine("$key=${values.getProperty(key)}")
            }
        }.trimEnd()
    }
}
