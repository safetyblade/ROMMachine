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
        val stage = value(report, "last_verified_stage", stages)
        value(report, "native_error", hex)?.let { fields["nativeError"] = it }
        value(report, "stages", hex)?.let { fields["nativeState"] = "stages=$it" }
        // The effective value must come from the native receipt, never the launch override.
        value(report, "vulkan_async_skip_draws", flag)?.let { raw ->
            fields["vulkan_async_skip_draws"] = (raw == "1" || raw.equals("true", true)).toString()
        }
        val guest = value(report, "guest_swaps", count)
        val host = value(report, "host_presents", count)
        guest?.let { fields["frameProgress"] = "guest_swaps=$it" }
        host?.let {
            fields["presentedFrameCount"] = it
            fields["nativePresentation"] = "host_presents=$it | guest image not established"
        }
        value(report, "gpu_name", deviceName)?.let { fields["graphics"] = it }
        value(report, "driver_version", token)?.let { fields["graphicsDriver"] = it }
        if (fields.containsKey("graphics") || fields.containsKey("graphicsDriver") ||
            fields.containsKey("vulkan_async_skip_draws")
        ) {
            fields["renderer"] = "Vulkan"
        }
        nativeAudio(report)?.let { fields["diagnosticTail"] = it }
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

    fun cemu(report: String): Map<String, String> =
        buildMap {
            value(report, "presented_image_callbacks", count)?.let {
                put("frameProgress", "presented_image_callbacks=$it")
                put("nativePresentation", "image callbacks=$it | display not established")
            }
            value(report, "native_error", token)?.let { put("nativeError", it) }
            nativeAudio(report)?.let { put("diagnosticTail", it) }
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
