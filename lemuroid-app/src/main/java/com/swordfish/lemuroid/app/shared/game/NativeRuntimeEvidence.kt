package com.swordfish.lemuroid.app.shared.game

/** Only known native receipt fields are retained; never copy arbitrary log lines or paths. */
internal object NativeRuntimeEvidence {
    data class Sample(
        val stage: String?,
        val fields: Map<String, String>,
    )

    private const val MAX_REPORT_CHARS = 32_768
    private val token = Regex("[A-Za-z0-9_.-]{1,80}")
    private val count = Regex("[0-9]{1,18}")
    private val hex = Regex("0x[0-9a-fA-F]{1,16}")
    private val flag = Regex("true|false|0|1", RegexOption.IGNORE_CASE)
    private val deviceName = Regex("[A-Za-z0-9 ()_.,+-]{1,120}")
    private val stages = Regex("[A-Z_]{1,64}")

    // Accept a single key at a line or semicolon boundary. Duplicate keys are ambiguous.
    private fun value(
        report: String,
        key: String,
        format: Regex,
    ): String? {
        val matches =
            report
                .take(MAX_REPORT_CHARS)
                .lineSequence()
                .flatMap { it.split(';').asSequence() }
                .map { it.trim() }
                .filter { it.substringBefore('=') == key && '=' in it }
                .map { it.substringAfter('=').trim() }
                .take(2)
                .toList()
        return matches.singleOrNull()?.takeIf { format.matches(it) }
    }

    // The pinned host emits multiple scalar fields on one line, separated by spaces.
    private fun xeniaScalar(
        report: String,
        key: String,
        format: Regex,
    ): String? =
        Regex("(?:^|[;\\s])${Regex.escape(key)}=([^;\\s]+)")
            .findAll(report.take(MAX_REPORT_CHARS)).take(2).toList().singleOrNull()
            ?.groupValues?.get(1)?.takeIf { format.matches(it) }

    fun xeniaLaunch(
        active: String,
        option: String?,
    ): Map<String, String> =
        mapOf(
            "pipeline_ab_active" to active,
            "pipeline_ab_launch_option" to (option ?: "ENGINE_DEFAULT"),
        )

    fun xenia(report: String): Sample {
        val fields = mutableMapOf<String, String>()
        val stage = xeniaScalar(report, "last_verified_stage", stages)
        xeniaScalar(report, "native_error", hex)?.let { fields["nativeError"] = it }
        xeniaScalar(report, "stages", hex)?.let { fields["nativeState"] = "stages=$it" }
        // The effective value must come from the native receipt, never the launch override.
        xeniaScalar(report, "vulkan_async_skip_draws", flag)?.let { raw ->
            fields["vulkan_async_skip_draws"] = (raw == "1" || raw.equals("true", true)).toString()
        }
        val guest = xeniaScalar(report, "guest_swaps", count)
        val host = xeniaScalar(report, "host_presents", count)
        guest?.let { fields["frameProgress"] = "guest_swaps=$it" }
        host?.let {
            fields["presentedFrameCount"] = it
            fields["nativePresentation"] = "host_presents=$it | guest image not established"
        }
        value(report, "gpu_name", deviceName)?.let { fields["graphics"] = it }
        value(report, "driver_version", token)?.let { fields["graphicsDriver"] = it }
        val vendor = xeniaScalar(report, "gpu_vendor", hex)?.takeUnless { it == "0x0" }
        val device = xeniaScalar(report, "gpu_device", hex)
        if (vendor != null && device != null) fields.putIfAbsent("graphics", "vendor=$vendor | device=$device")
        xeniaScalar(report, "gpu_driver", hex)?.takeUnless { it == "0x0" }?.let {
            fields.putIfAbsent("graphicsDriver", it)
        }
        if (fields.containsKey("graphics") || fields.containsKey("graphicsDriver") ||
            fields.containsKey("vulkan_async_skip_draws")
        ) {
            fields["renderer"] = "Vulkan"
        }
        val backend = xeniaScalar(report, "audio_backend", token)?.takeIf { it in setOf("AAudio", "OpenSLES") }
        val tail = listOfNotNull(backend?.let { "audio_backend=$it" }, nativeAudio(report)).joinToString(" | ")
        if (tail.isNotEmpty()) fields["diagnosticTail"] = tail
        return Sample(stage, fields)
    }

    fun hakuGpu(report: String): Map<String, String> =
        buildMap {
            value(report, "GPU", deviceName)?.let { put("graphics", it) }
            value(report, "driver", hex)?.let { put("graphicsDriver", it) }
            value(report, "Vulkan", token)?.let {
                put("renderer", "Vulkan")
                put("diagnosticTail", "Vulkan=$it")
            }
            value(report, "distinct_guest_presents", count)?.let {
                put("frameProgress", "distinct_guest_presents=$it")
            }
        }

    fun beforeCemuMenu(
        report: String,
        foreground: Boolean,
        surface: Boolean,
    ): String {
        val paused = value(report, "host_paused", flag) ?: "unknown"
        val callbacks = value(report, "presented_image_callbacks", count) ?: "unknown"
        return "paused:$paused callbacks:$callbacks foreground:$foreground surface:$surface"
    }

    fun cemu(report: String): Map<String, String> =
        buildMap {
            value(report, "presented_image_callbacks", count)?.let {
                put("frameProgress", "presented_image_callbacks=$it")
                put("nativePresentation", "image callbacks=$it | display not established")
            }
            value(report, "native_error", token)?.let { put("nativeError", it) }
            value(report, "vulkan_device", deviceName)?.takeUnless { it == "UNAVAILABLE" }?.let {
                put("graphics", it)
                value(report, "driver_version", count)?.let { version -> put("graphicsDriver", version) }
                value(report, "renderer", token)?.let { renderer -> put("renderer", renderer) }
            }
            val state =
                listOfNotNull(
                    value(report, "renderer_ready", flag)?.let { "renderer_ready=$it" },
                    value(report, "host_paused", flag)?.let { "host_paused=$it" },
                ).joinToString(" | ")
            val before =
                value(
                    report,
                    "before_menu",
                    Regex(
                        "paused:(true|false|0|1|unknown) callbacks:([0-9]{1,18}|unknown) " +
                            "foreground:(true|false) surface:(true|false)",
                    ),
                )
            if (state.isNotBlank() || before != null) {
                put(
                    "nativeState",
                    listOfNotNull(
                        state.takeIf {
                            it.isNotBlank()
                        },
                        before?.let { "before menu $it" },
                    ).joinToString(" | "),
                )
            }
            nativeAudio(report)?.let { put("diagnosticTail", it) }
        }

    /** Only the booleans from the pinned ARMSX2 driver-status callback are exported. */
    fun armsx2Driver(status: String): Map<String, String> {
        if (status.length > 4_096) return emptyMap()
        val flags =
            runCatching {
                val json = org.json.JSONObject(status)
                listOf("requested", "opened", "required").map { key -> "$key=${json.get(key) as Boolean}" }
            }.getOrNull() ?: return emptyMap()
        return mapOf("graphicsDriver" to "Vulkan loader | ${flags.joinToString(" | ")}")
    }

    /** Host errors are not native engine error codes. Do not retain exception messages or paths. */
    fun hostFailure(code: String): Map<String, String> =
        mapOf("nativeState" to (code.takeIf { token.matches(it) } ?: "HOST_FAILURE"))

    /** An actual native error string may contain paths; redact before bounding it. */
    fun nativeFailure(message: String?): Map<String, String> {
        val safe =
            message?.let { com.swordfish.lemuroid.app.shared.support.SupportReport.sanitise(it) }
                ?.replace('\n', ' ')?.replace('\r', ' ')?.replace(';', '|')?.trim()?.take(400)
        return if (safe.isNullOrBlank()) emptyMap() else mapOf("nativeError" to safe)
    }

    // Structured allowlisted tail only; the value is not a raw log excerpt.
    fun nativeAudio(report: String): String? {
        val keys = listOf("audio_submitted_frames", "audio_rate", "audio_underruns", "audio_dropped_frames")
        return keys
            .mapNotNull { key -> value(report, key, count)?.let { "$key=$it" } }
            .joinToString(" | ")
            .ifBlank { null }
    }
}
