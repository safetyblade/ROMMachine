package com.swordfish.lemuroid.app.shared.support

/** Read-only projection of the reviewed immutable report; never sample a live engine here. */
internal object SupportDiagnosticReview {
    fun rows(report: SupportReport): List<Pair<String, String>> {
        val exit = report.androidExitStatus
        return listOf(
            "Diagnostic schema" to report["diagnosticSchemaVersion"],
            "Session" to report["session"],
            "Process" to report["processName"],
            "Session PID" to report["pid"],
            "Host / build" to "${report["host"]} / ${report["hostBuild"]}",
            "Engine checksum" to report["selectedEngineSHA256"],
            "Failure signature" to report.diagnosticValue("failure"),
            "Native error" to report["nativeError"],
            "Native state" to report["nativeState"],
            "GPU / renderer" to report.diagnosticValue("GL_RENDERER", "graphics", "renderer"),
            "Graphics driver" to report["graphicsDriver"],
            "Core callbacks" to report["coreFrameCount"],
            "Host presented counter" to report["presentedFrameCount"],
            "Presentation evidence" to report["nativePresentation"],
            "Last native sample (epoch ms)" to report["lastNativeSampleAt"],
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
            "Last save write" to report["saveWriteAt"],
            "Unavailable evidence" to report["captureUnavailableReason"],
            "Diagnostic receipt" to report["diagnosticTail"],
        )
    }
}
