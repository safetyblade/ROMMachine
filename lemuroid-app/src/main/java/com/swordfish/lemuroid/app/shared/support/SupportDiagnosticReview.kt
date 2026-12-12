package com.swordfish.lemuroid.app.shared.support

/** Read-only projection of the reviewed immutable report; never sample a live engine here. */
internal object SupportDiagnosticReview {
    fun rows(report: SupportReport): List<Pair<String, String>> {
        val exit = report.androidExitStatus
        // RS-4: audio counters are parsed from the diagnostic tail until a structured
        // key exists; unobserved counters stay NOT_CAPTURED, never omitted.
        val audioCounters =
            listOf("audio_submitted_frames", "audio_rate", "audio_underruns", "audio_dropped_frames")
                .joinToString("; ") { "$it=${report.diagnosticValue(it)}" }
        return listOf(
            "Diagnostic schema" to report["diagnosticSchemaVersion"],
            "Session" to report["session"],
            "Process" to report["processName"],
            "Session PID" to report["pid"],
            // RS-3: selection identity is labelled as selection, not guest execution.
            "Requested engine" to report.diagnosticValue("requestedEngine"),
            "Selected host / build (selection, not guest execution)" to
                "${report["host"]} / ${report["hostBuild"]}",
            "Selected engine version" to report["selectedEngineVersion"],
            "Selected engine checksum" to report["selectedEngineSHA256"],
            "Failure signature" to report.diagnosticValue("failure"),
            // RS-5: native-observed rows carry the same labelling as draw skipping.
            "Native error (native observation)" to report["nativeError"],
            "Native state (native observation)" to report["nativeState"],
            // RS-1: observed GPU evidence and the requested renderer are separate rows.
            "GPU (observed)" to report.diagnosticValue("GL_RENDERER", "graphics"),
            "Renderer (host selection)" to report["renderer"],
            "Graphics driver" to report["graphicsDriver"],
            // RS-4: observed evidence that previously had no distinct row.
            "GL vendor / version" to "${report.diagnosticValue("GL_VENDOR")} / ${report.diagnosticValue("GL_VERSION")}",
            "Media route" to report["mediaRoute"],
            "Core callbacks" to report["coreFrameCount"],
            "Last core frame (epoch ms)" to report["lastCoreFrameAt"],
            "Frame progress" to report["frameProgress"],
            "Host presented counter" to report["presentedFrameCount"],
            "Presentation evidence" to report["nativePresentation"],
            "Last native sample (epoch ms)" to report["lastNativeSampleAt"],
            "Runtime receipt" to report["runtimeReceipt"],
            "Audio counters (native observation)" to audioCounters,
            "A/B mode requested" to report["pipeline_ab_active"],
            "A/B launch option" to report["pipeline_ab_launch_option"],
            "Draw skipping (native observation)" to report["vulkan_async_skip_draws"],
            "Exit match" to report["exitMatchStatus"],
            "Android exit reason" to exit.reason,
            "Android exit status" to exit.status,
            "Matched exit PID" to exit.pid,
            "Exit timestamp (epoch ms)" to exit.timestamp,
            "Shutdown intent" to exit.shutdownIntent,
            "Save scope" to report["saveScope"],
            "Save write observed" to report["saveWrite"],
            "Last save write" to report["saveWriteAt"],
            "Unavailable evidence" to report["captureUnavailableReason"],
            // RS-2b: requested-side receipts are separate rows; the diagnostic receipt
            // row keeps only the remaining observed tail (legacy combined tails still
            // render here unchanged).
            "Audio receipt (host request + ack)" to report.diagnosticValue("audioReceipt"),
            "Settings receipt (requested)" to report.diagnosticValue("settingsReceipt"),
            "Diagnostic receipt" to report["diagnosticTail"],
        )
    }
}
