package com.swordfish.lemuroid.app.shared.game.ps3

/** Host loop progress and Vulkan negotiation alone say nothing about the VM. */
internal class Ps3RuntimeSample(report: String) {
    private val numbers =
        report.lineSequence().mapNotNull { line ->
            line.substringAfter('=', "").toLongOrNull()?.let { line.substringBefore('=') to it }
        }.toMap()

    val bootAccepted = numbers["guest_boot_status"] == 1L
    val guestState = numbers["guest_system_state"]?.takeIf { it in 0L..7L }?.toInt()
    val running = bootAccepted && guestState == 3 && (numbers["run_calls"] ?: 0) > 0
    val presented = running && (numbers["presented_image_callbacks"] ?: 0) > 0

    // The previous rollback core supports the boot receipt but predates VM
    // sampling. Require an actual return, hardware present and a surface probe.
    val legacyImage =
        bootAccepted && numbers["guest_system_state"] == -1L &&
            (numbers["run_returns"] ?: 0) > 0 && (numbers["hardware_image_callbacks"] ?: 0) > 0 &&
            (numbers["presented_image_callbacks"] ?: 0) > 0

    // Older manually selected ARMSX3 builds have no queue counter. Their
    // existing timing and PixelCopy requirements still apply.
    val armsQueueReady =
        (numbers["vk_guest_present_success"] ?: numbers["vk_present_success"])?.let { it > 0 } ?: true

    val step = report.lineSequence().firstOrNull { it.startsWith("startup_step=") }?.substringAfter('=')
    val dispatchFailed = (numbers["dispatch_errors"] ?: 0) > 0
    val ppuTid = numbers["ppu_thread_id"]
    val guestPresents = numbers["vk_guest_present_success"] ?: numbers["presented_image_callbacks"]

    val startupWork: String
        get() = progressKeys.joinToString(",") { numbers[it]?.toString() ?: "-" }

    fun operation(): String =
        when (step) {
            "RSX_INIT", "FRAME_CONTEXT" -> "Preparing PS3 graphics"
            "GAME_SHADER_CACHE" -> "Loading saved PS3 shaders"
            "RSX_RESOURCES" -> "Preparing graphics resources"
            "RSX_READY" -> "Waiting for CPU startup"
            "DISPATCH_PENDING" -> "Waiting for the CPU startup callback"
            "PPU_WAKE" -> "Starting the main PPU thread"
            "ANALYSE_EXECUTABLE" -> "Analysing the game executable"
            "VALIDATE_EXECUTABLE" -> "Checking executable analysis"
            "MODULE_DISCOVERY" -> "Checking required modules"
            "DIRECTORY_SCAN" -> "Scanning additional modules"
            "MAIN_MODULE" -> "Preparing the main executable"
            "PRELOADED_PRX" -> "Preparing required libraries"
            "PATCH_HELPERS" -> "Preparing code patches"
            "SPU_CACHE" -> "Preparing the SPU cache"
            "PROGRESS_DRAIN" -> "Waiting for native startup tasks to finish"
            "GUEST_CLOCK" -> "Starting the guest clock"
            "SCHEDULER_WAIT" -> "Waiting for guest threads"
            "SCHEDULER_RELEASE" -> "Starting the PS3 scheduler"
            "RUNNING" -> "Waiting for the first game image"
            else -> "Starting the PS3 engine"
        }

    fun workLabel(): String {
        val done = numbers["work_done"] ?: 0
        val total = numbers["work_total"] ?: 0
        return when {
            total > 0 -> "$done of $total native tasks complete"
            step == "ANALYSE_EXECUTABLE" -> "${numbers["analysis_units"] ?: 0} analysis steps"
            step == "MAIN_MODULE" || step == "PRELOADED_PRX" ->
                "${numbers["ppu_compile_attempts"] ?: 0} attempts · ${numbers["ppu_linked_objects"] ?: 0} linked"
            else -> ""
        }
    }

    private companion object {
        val progressKeys =
            listOf(
                "dispatch_entered", "dispatch_completed", "ppu_wakes", "ppu_commands", "analysis_units",
                "module_checks", "modules_loaded", "ppu_compile_attempts", "ppu_linked_objects", "ppu_cache_hits",
                "files_done", "work_done", "guest_boot_status", "guest_system_state", "host_stage", "renderer_ready",
            )
    }
}

/** Keep the last half minute in the bounded receipt even after an abrupt process exit. */
internal class Ps3MemoryTrace {
    private val rows = ArrayDeque<String>()
    private var started: Long? = null
    private var previous: Long? = null

    fun record(
        nowMs: Long,
        sample: String,
    ): String {
        if (started == null) started = nowMs
        if (nowMs - (previous ?: nowMs) >= 3000 || previous == null) {
            previous = nowMs
            val fields = sample.lineSequence().associate { it.substringBefore('=') to it.substringAfter('=', "") }
            val rss = fields["process_rss_kib"]?.toLongOrNull() ?: -1
            val available = fields["system_available_memory_kib"]?.toLongOrNull() ?: -1
            val heap = fields["native_heap_allocated_kib"]?.toLongOrNull() ?: -1
            if (rows.size == 11) rows.removeFirst()
            rows.addLast("${(nowMs - requireNotNull(started)) / 1000},$rss,$available,$heap")
        }
        return rows.joinToString("|")
    }
}
