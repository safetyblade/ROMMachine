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
            "system_low_threshold_kib",
            "native_heap_allocated_kib",
            "process_rss_anon_kib",
            "process_rss_file_kib",
            "process_rss_shmem_kib",
            "process_swap_kib",
            "trace_sec_rss_avail_heap_kib",
            "llvm_worker_limit",
            "deferred_precompile_dirs",
            "ppu_cache_hits",
            "ppu_compile_attempts",
            "ppu_linked_objects",
            "shader_workers",
            "spu_cache_workers",
            "spu_jit_workers",
            "spu_cache_peak_kib",
            "spu_jit_peak_kib",
            "vk_initial_attrib_mib",
            "vk_initial_interpreter_mib",
            "startup_step",
            "startup_step_ms",
            "startup_idle_ms",
            "dispatch_posted",
            "dispatch_entered",
            "dispatch_completed",
            "dispatch_errors",
            "ppu_wakes",
            "ppu_commands",
            "analysis_units",
            "module_checks",
            "modules_loaded",
            "guest_flip_requests",
            "vk_guest_present_success",
            "ppu_thread_id",
            "direct_module_load",
            "work_total",
            "work_done",
            "files_total",
            "files_done",
            "initial_thread_sample",
            "startup_capture",
            "ppu_thread_sample",
            "rsx_thread_sample",
            "startup_log",
            "vk_present_success",
            "scan_peak_kib",
            "compile_peak_kib",
            "link_peak_kib",
            "jit_peak_kib",
            "rings_peak_kib",
            "guest_system_state",
            "rsx_flips",
            "rsx_vblanks",
            "hardware_image_callbacks",
            "repeat_callbacks",
            "input_polls",
            "active_input_reads",
            "presentation_span_ms",
            "controller_device_requested",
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
                        val limit = if (key == "startup_log") 2048 else 512
                        setProperty("sample.$key", SupportReport.sanitise(line.substringAfter('=')).take(limit))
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
