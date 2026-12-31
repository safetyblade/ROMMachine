package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.os.Build
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.db.entity.Game
import java.io.File
import java.io.Serializable
import java.security.MessageDigest
import java.util.Properties

/**
 * Private, current-session metadata transferred to the existing menu.
 * The binary path is used only for an on-demand hash and is never printed or persisted.
 */
data class LibretroReportSession(
    val coreFilePath: String,
    val mediaRoute: String,
    val lowLatencyAudioRequested: Boolean,
    val skipDuplicateFrames: Boolean,
    val coreFrameObserved: Boolean = false,
    val graphics: String? = null,
    val reportedOptions: ArrayList<String> = arrayListOf(),
    val coreVideoTiming: String? = null,
    val sessionId: String? = null,
    val audioPerformance: String? = null,
    val launchEvidence: String? = null,
    val controllerEvidence: String? = null,
    val directionEvidence: String? = null,
    val geometryEvidence: String? = null,
    val displayEvidence: String? = null,
    val patchEvidence: String? = null,
    val pspEvidence: String? = null,
    val pspStickRoot: String? = null,
    val tracePage: File? = null,
) : Serializable

object LibretroEngineReport {
    private const val UNAVAILABLE = "unavailable"
    private val optionKey = Regex("[A-Za-z0-9_.-]{1,100}")
    private val confidentialKey =
        Regex("password|secret|token|key_file|key_path|directory|path", RegexOption.IGNORE_CASE)
    private val digestPattern = Regex("[a-fA-F0-9]{64}")
    private val revisionPattern = Regex("[a-fA-F0-9]{40}")

    internal fun safeField(value: String?): String {
        if (value.isNullOrBlank()) return UNAVAILABLE
        if (value.any { it.isISOControl() || it == '/' || it == '\\' }) return "[redacted]"
        return value.take(200)
    }

    fun safeOptions(options: List<Pair<String, String>>): ArrayList<String> =
        ArrayList(
            options.asSequence()
                .filter { (key, _) -> optionKey.matches(key) && !confidentialKey.containsMatchIn(key) }
                .distinctBy { it.first }
                .take(256)
                .sortedBy { it.first }
                .map { (key, value) -> "$key=${safeField(value)}" }
                .toList(),
        )

    internal fun sha256(file: File): String? =
        runCatching {
            if (!file.isFile) return@runCatching null
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }.getOrNull()

    /** The APK manifest may describe a different binary than the selected rollback core. */
    internal fun verifiedRevision(
        actualDigest: String?,
        manifest: Properties?,
    ): String? {
        if (actualDigest == null || !digestPattern.matches(actualDigest) || manifest == null) return null
        val expected = manifest.getProperty("core.sha256") ?: return null
        if (!actualDigest.equals(expected, ignoreCase = true)) return null
        val revision = manifest.getProperty("revision") ?: manifest.getProperty("upstream.revision")
        return revision?.takeIf { revisionPattern.matches(it) }
    }

    /** Accept only the packaged core or its exact immutable version-store path. */
    internal fun isSelectedCorePath(
        file: File,
        filesDir: File,
        coreName: String,
        packagedName: String,
    ): Boolean =
        runCatching {
            if (file.name == packagedName) return@runCatching true
            val version = file.parentFile ?: return@runCatching false
            val expected = File(filesDir, "native-engine-versions/$coreName/versions/${version.name}/core.so")
            file.name == "core.so" &&
                version.name.matches(Regex("[a-fA-F0-9]{12}-[a-fA-F0-9]{12}")) &&
                file.absoluteFile == expected.absoluteFile && file.canonicalFile == expected.absoluteFile
        }.getOrDefault(false)

    /** Called only after navigating to Engine Report, on Dispatchers.IO. */
    fun build(
        context: Context,
        game: Game,
        config: SystemCoreConfig,
        session: LibretroReportSession?,
    ): String {
        val file = session?.coreFilePath?.let(::File)
        val digest =
            file?.takeIf {
                isSelectedCorePath(it, context.filesDir, config.coreID.coreName, config.coreID.libretroFileName)
            }?.let(::sha256)
        val manifest =
            runCatching {
                val engine =
                    NativeEngineRegistry.engines(GameSystem.findById(game.systemId))
                        .firstOrNull { it.core == config.coreID }
                engine?.manifest?.let { path ->
                    context.assets.open(path).use { stream -> Properties().apply { load(stream) } }
                }
            }.getOrNull()
        val report =
            render(
                appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                system = game.systemId,
                title = game.displayName(),
                core = config.coreID.coreName,
                hostVersion = com.swordfish.lemuroid.lib.BuildConfig.NATIVE_HOST_VERSION,
                mediaFormat =
                    game.fileName.substringAfterLast(
                        '.',
                        "",
                    ).takeIf { it.matches(Regex("[A-Za-z0-9]{1,12}")) },
                session = session,
                digest = digest,
                revision = verifiedRevision(digest, manifest),
                androidSdk = Build.VERSION.SDK_INT,
                device = Build.MODEL,
            )
        if (config.coreID != com.swordfish.lemuroid.lib.library.CoreID.PLAY_MODERN) return report
        val request = DiscTimingPreferences(context).requested(GameSystem.findById(game.systemId).id, game.cartridgeId)
        return report + "\ndisc_timing_requested=${request.timing} read_ahead_requested=${request.readAhead}" +
            "\ndisc_override=none native_read_ahead=unverified native_timing=engine_default\n"
    }

    internal fun render(
        appVersion: String,
        system: String,
        title: String,
        core: String,
        hostVersion: String,
        mediaFormat: String?,
        session: LibretroReportSession?,
        digest: String?,
        revision: String?,
        androidSdk: Int,
        device: String?,
    ): String =
        buildString {
            appendLine("CARTDECK Engine Report (current session)")
            appendLine("apk_version=${safeField(appVersion)}")
            appendLine("console=${safeField(system)}")
            appendLine("game=${safeField(title)}")
            appendLine("configured_core=${safeField(core)}")
            appendLine("host=LibretroDroid")
            appendLine("host_build=${safeField(hostVersion)}")
            appendLine("selected_core_file_sha256=${digest?.takeIf { digestPattern.matches(it) } ?: UNAVAILABLE}")
            appendLine(
                "source_revision_verified_by_digest=${revision?.takeIf { revisionPattern.matches(it) } ?: UNAVAILABLE}",
            )
            appendLine("android_sdk=$androidSdk")
            appendLine("device=${safeField(device)}")
            appendLine("media_format=${safeField(mediaFormat)}")
            session?.geometryEvidence?.split('|', limit = 5)?.forEachIndexed { index, field ->
                val name = if (index == 0) "geometry" else "dolphin_timing_$index"
                appendLine("$name=${safeField(field)}")
            }
            session?.displayEvidence?.let { appendLine("display=${safeField(it)}") }
            session?.patchEvidence?.let { appendLine("widescreen_patch=${safeField(it)}") }
            session?.controllerEvidence?.let { appendLine("controllers=${safeField(it)}") }
            session?.directionEvidence?.let { appendLine("adaptive_directions=${safeField(it)}") }
            session?.launchEvidence?.let { appendLine("launch_events=${safeField(it)}") }
            session?.pspEvidence?.let { evidence ->
                appendLine("psp_launch=${safeField(evidence.substringBefore(" PSP-2 "))}")
                if (" PSP-2 " in evidence) {
                    val receipt = "PSP-2 " + evidence.substringAfter(" PSP-2 ")
                    receipt.take(2048).chunked(180).forEachIndexed { index, portion ->
                        appendLine("psp_install_$index=${safeField(portion)}")
                    }
                }
            }
            session?.pspStickRoot?.let { root ->
                val status =
                    runCatching {
                        com.swordfish.lemuroid.lib.saves.PspEdition.saveSummary(File(root))
                    }.getOrDefault(UNAVAILABLE)
                appendLine("psp_savedata_at_report=$status")
                val trace = PspSaveTrace.read(session.tracePage)
                trace.lineSequence().forEachIndexed { index, line ->
                    val label = if (index == 0)"psp_guest_save" else "psp_guest_detail_$index"
                    appendLine("$label=${safeField(line.trim())}")
                }
            }
            appendLine("media_route=${safeField(session?.mediaRoute)}")
            appendLine("graphics=${safeField(session?.graphics)}")
            appendLine("core_video_callback_observed=${session?.coreFrameObserved?.toString() ?: UNAVAILABLE}")
            appendLine("low_latency_audio_requested=${session?.lowLatencyAudioRequested?.toString() ?: UNAVAILABLE}")
            appendLine("skip_duplicate_frames=${session?.skipDuplicateFrames?.toString() ?: UNAVAILABLE}")
            appendLine("performance_counters=${session?.coreVideoTiming?.let(::safeField) ?: "not collected"}")
            appendLine("host_audio_counters=${session?.audioPerformance?.let(::safeField) ?: "not collected"}")
            if (core.equals("citra", ignoreCase = true)) {
                appendLine("legacy_package_revision=fee2e824525daa22bcf318f96127fe43fa8a15ad")
                appendLine("legacy_package_revision_is_not_upstream_source=true")
            }
            appendLine("gameplay_acceptance=not established by this report")
            appendLine("frontend_reported_core_options (internal game-specific overrides may differ):")
            val options = session?.reportedOptions.orEmpty()
            if (options.isEmpty()) appendLine(UNAVAILABLE)
            options.forEach { appendLine(safeField(it)) }
        }
}
