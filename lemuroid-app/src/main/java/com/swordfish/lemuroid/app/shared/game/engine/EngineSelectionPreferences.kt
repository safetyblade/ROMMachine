package com.swordfish.lemuroid.app.shared.game.engine

import android.content.Context
import android.util.AtomicFile
import com.swordfish.lemuroid.app.shared.game.EmulatorCompatibilityPreferences
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2Storage
import com.swordfish.lemuroid.lib.BuildConfig
import com.swordfish.lemuroid.lib.game.rii.Riivolution
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.SystemCoreConfig
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.PspEdition
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Properties

/** Preferences survive install-over. Runtime outcomes are read from disk across the separate game processes. */
class EngineSelectionPreferences(
    private val context: Context,
) {
    class SelectionException(
        message: String,
        val engineId: String? = null,
        val stage: String = "Engine selection",
    ) : IllegalStateException(message)

    enum class FallbackPolicy { ASK, NEXT_MANUAL_LAUNCH, NEVER }

    data class Selection(
        val engine: NativeEngineRegistry.Engine,
        val changedEngine: Boolean,
        val reason: String,
    )

    private val preferences = context.getSharedPreferences("cartdeck_engine_registry_v1", Context.MODE_PRIVATE)

    fun managedPsp(game: Game?) = game != null && PspEdition.managed(context, game)

    internal fun freshPsp(
        game: Game,
        history: Boolean,
        automatic: Boolean,
    ): Boolean =
        game.systemId == "psp" && (game.lastPlayedAt ?: 0L) == 0L && !history &&
            (automatic || !EmulatorCompatibilityPreferences(context).oldLegacyChoice(game.id))

    // A failed launch writes lastSelected and may update play history before a single guest frame.
    internal fun automaticPsp(
        game: Game,
        last: String?,
        stable: String?,
        preference: String?,
    ): Boolean {
        if (game.systemId != "psp" || stable != null || preference != null && preference != AUTOMATIC) return false
        if (preference == AUTOMATIC) return true
        if (last == null) return freshPsp(game, false, false)
        return !EmulatorCompatibilityPreferences(context).oldLegacyChoice(game.id)
    }

    fun fastMemoryDisabled(game: Game) = preferences.getBoolean("safeMemory_${game.cartridgeId}", false)

    fun safeMemory(
        game: Game,
        disable: Boolean,
    ): Boolean =
        game.systemId == "psp" && preferences.edit().putBoolean("safeMemory_${game.cartridgeId}", disable).commit()

    fun preferred(
        system: SystemID,
        game: Game? = null,
    ): String? =
        if (managedPsp(game)) {
            CoreID.PPSSPP_MODERN.coreName
        } else {
            game?.let { preferences.getString(gameKey(it), null) }
                ?: preferences.getString("system_${system.dbname}", null)
        }

    fun setPreferred(
        system: GameSystem,
        engineId: String?,
        game: Game? = null,
    ): Boolean {
        if (engineId != null) {
            if (managedPsp(game) && engineId != CoreID.PPSSPP_MODERN.coreName)return false
            val engine = NativeEngineRegistry.engines(system).firstOrNull { it.id == engineId } ?: return false
            if (!NativeEngineRegistry.eligibility(context, engine).eligible) return false
        }
        val key = game?.let(::gameKey) ?: "system_${system.id.dbname}"
        val edit = preferences.edit()
        edit.putString(key, engineId ?: AUTOMATIC)
        val committed = edit.commit()
        if (committed && game != null) {
            val event = outcome(game)
            if (engineId == null) {
                event.stringPropertyNames().filter { it.startsWith("failed.") }.forEach { event.remove(it) }
                if (system.id != SystemID.PLAYSTATION_2) event.remove("successful")
            } else {
                event.remove("failed.$engineId")
            }
            event.remove("failureStage")
            writeOutcome(game, event)
        }
        return committed
    }

    // An explicit Quick Play choice may be saved even before core provisioning.
    // The normal launch selection still enforces binary/hardware/media eligibility.
    internal fun choosePs2QuickPlay(
        game: Game,
        engineId: String,
    ): Boolean {
        if (game.systemId != SystemID.PLAYSTATION_2.dbname) return false
        val system = GameSystem.findById(game.systemId)
        if (
            NativeEngineRegistry.engines(system).none {
                it.id == engineId && it.host == NativeEngineRegistry.Host.LIBRETRO
            }
        ) {
            return false
        }
        if (!preferences.edit().putString(gameKey(game), engineId).commit()) return false
        val event = outcome(game)
        event.remove("failed.$engineId")
        if (event.getProperty("lastSelected") == engineId) event.remove("failureStage")
        writeOutcome(game, event)
        return true
    }

    internal fun retrySelectedEngine(game: Game) {
        val event = outcome(game)
        val engine = event.getProperty("lastSelected") ?: return
        event.remove("failed.$engine")
        event.remove("failureStage")
        writeOutcome(game, event)
    }

    fun hasLaunchHistory(game: Game): Boolean = outcome(game).containsKey("lastSelected")

    fun inheritConsole(game: Game): Boolean = preferences.edit().remove(gameKey(game)).commit()

    fun fallbackPolicy(system: SystemID): FallbackPolicy =
        runCatching {
            FallbackPolicy.valueOf(preferences.getString("fallback_${system.dbname}", FallbackPolicy.ASK.name)!!)
        }.getOrDefault(FallbackPolicy.ASK)

    fun setFallbackPolicy(
        system: SystemID,
        policy: FallbackPolicy,
    ): Boolean = preferences.edit().putString("fallback_${system.dbname}", policy.name).commit()

    internal fun requestedEngine(
        explicit: String?,
        stable: String?,
        default: String?,
    ): String? = explicit ?: stable ?: default

    internal fun ps2AutomaticEngine(
        play: String?,
        armsx2: String?,
        biosReady: Boolean,
    ): String? = if (biosReady) armsx2 ?: play else play

    /**
     * Automatic PS2 request: an explicit preference always wins. Otherwise, when a
     * configured Enhanced Compatibility (ARMSX2) engine is available as the automatic
     * default - which requires a user-entered BIOS - it outranks launch history, so
     * entering a BIOS changes the default from Quick Play (Play!) without overriding
     * an explicit choice. A confirmed Enhanced failure keeps the history/default
     * behaviour until the user explicitly retries. With no configured Enhanced
     * engine (no BIOS), this is exactly the previous requestedEngine ordering.
     */
    internal fun ps2AutomaticRequest(
        explicit: String?,
        established: String?,
        default: String?,
        enhancedDefault: String?,
        enhancedFailed: Boolean,
    ): String? =
        explicit
            ?: enhancedDefault?.takeUnless { enhancedFailed }
            ?: established
            ?: default

    /** This never launches an alternative: a deliberate Open is required for every attempt. */
    fun select(
        game: Game,
        legacy: SystemCoreConfig?,
    ): Selection {
        val system = GameSystem.findById(game.systemId)
        val engines = NativeEngineRegistry.engines(system)
        val event = outcome(game)
        val compatibility = EmulatorCompatibilityPreferences(context)
        val migratedChoice =
            if (compatibility.isUpdatedRequested(
                    system.id,
                    game.id,
                )
            ) {
                compatibility.candidateCore(system.id)?.coreName
            } else {
                null
            }
        val managed = managedPsp(game)
        val modern = CoreID.PPSSPP_MODERN.coreName
        val savedPreference = preferred(system.id, game)
        val explicit =
            savedPreference?.takeUnless { it == AUTOMATIC } ?: migratedChoice.takeIf { savedPreference == null }
        val stable = event.getProperty("successful")
        val proven = listOfNotNull(stable, event.getProperty("previous"))
        val ps2 = system.id == SystemID.PLAYSTATION_2
        val biosReady = ps2 && Armsx2Storage.hasUserBios(context.filesDir)
        val playDefault = legacy?.coreID?.coreName ?: engines.firstOrNull()?.id
        val configuredArmsx2 =
            engines
                .firstOrNull {
                    it.host == NativeEngineRegistry.Host.ARMSX2_ANDROID &&
                        biosReady &&
                        NativeEngineRegistry.eligibility(context, it).eligible
                }?.id
        val default =
            when {
                automaticPsp(game, event.getProperty("lastSelected"), stable, savedPreference) &&
                    engines.any {
                        val format =
                            game.fileName.substringAfterLast('.', "").lowercase().takeUnless {
                                    ext ->
                                ext == "zip"
                            }
                        it.id == modern && NativeEngineRegistry.eligibility(context, it, format).eligible
                    }
                -> modern
                ps2 -> ps2AutomaticEngine(playDefault, configuredArmsx2, biosReady)
                system.id == SystemID.PLAYSTATION_3 ->
                    engines
                        .firstOrNull {
                            NativeEngineRegistry.eligibility(context, it).eligible
                        }?.id ?: playDefault
                else -> playDefault
            }
        val establishedPs2 = if (ps2) stable ?: event.getProperty("lastSelected") else stable
        val enhancedEngine = configuredArmsx2?.let { id -> engines.firstOrNull { it.id == id } }
        val enhancedFailed =
            enhancedEngine != null &&
                event.getProperty("failed.${enhancedEngine.id}") == identity(enhancedEngine)
        val requested =
            if (ps2) {
                ps2AutomaticRequest(explicit, establishedPs2, default, configuredArmsx2, enhancedFailed)
            } else {
                requestedEngine(explicit, establishedPs2, default)
            }
        val engine =
            engines.firstOrNull { it.id == requested }
                ?: throw SelectionException("Engine unavailable. Choose an installed engine in cartridge settings.")
        // ZIP membership is validated by the existing archive loader after extraction.
        val extension =
            if (engine.manifest != null && !Riivolution.installed(game) &&
                !(managed && game.fileName.endsWith(".pspdir"))
            ) {
                game.fileName.substringAfterLast('.', "").lowercase().takeUnless {
                    it == "zip" && engine.host != NativeEngineRegistry.Host.XENIA_ANDROID
                }
            } else {
                null
            }
        if (managed) {
            val folder =
                try {
                    PspEdition.installation(context, game)
                } catch (_: IllegalStateException) {
                    null
                }
            if (folder == null) {
                throw SelectionException(
                    "Restore or repair this PSP image in CARTPATCH. Progress is retained.",
                )
            }
            if (!compatibility.available(system.id)) {
                throw SelectionException(
                    "Requires PPSSPP — Recommended. Check PSP setup and space.",
                    modern,
                )
            }
        }
        val eligibility = NativeEngineRegistry.eligibility(context, engine, extension)
        if (!eligibility.eligible) {
            throw SelectionException(
                eligibility.reason ?: "The selected engine is unavailable",
                engine.id,
                "Engine eligibility",
            )
        }
        val failed = event.getProperty("failed.${engine.id}") == identity(engine)
        if (failed) {
            if (managed) {
                throw SelectionException(
                    "Verify this edition in CARTPATCH, then retry PPSSPP — Recommended in cartridge settings.",
                    engine.id,
                )
            }
            val alternative =
                if (!managed && !ps2 && fallbackPolicy(system.id) == FallbackPolicy.NEXT_MANUAL_LAUNCH) {
                    // Only an established, previously successful engine is eligible for unattended fallback.
                    engines.firstOrNull {
                        it.id in proven &&
                            it.id != engine.id &&
                            (
                                system.id != SystemID.PLAYSTATION_2 ||
                                    it.host != NativeEngineRegistry.Host.ARMSX2_ANDROID
                            ) &&
                            NativeEngineRegistry.eligibility(context, it).eligible &&
                            event.getProperty("failed.${it.id}") != identity(it)
                    }
                } else {
                    null
                }
            if (alternative == null) {
                throw SelectionException(
                    "Engine stopped at ${event.getProperty(
                        "failureStage",
                        "startup",
                    )}. Choose another installed engine or explicitly retry in cartridge settings.",
                    engine.id,
                )
            }
            return Selection(alternative, true, "Previous successful engine selected after a confirmed failure")
        }
        val prior = event.getProperty("lastSelected")
        return Selection(
            engine,
            prior != null && prior != engine.id,
            if (explicit != null) "Preferred engine" else "Automatic stable selection",
        )
    }

    fun beginLaunch(
        game: Game,
        engine: NativeEngineRegistry.Engine,
    ) {
        val event = outcome(game)
        event.setProperty("lastSelected", engine.id)
        event.setProperty("selectedIdentity", identity(engine))
        event.setProperty("stage", "CORE_SELECT")
        writeOutcome(game, event)
    }

    /** Accepted submission/presentation is evidence, not a proven compatible engine. */
    fun recordPresentation(game: Game) {
        val event = outcome(game)
        val selected = event.getProperty("selectedIdentity") ?: return
        event.setProperty("presentationAccepted", selected)
        event.setProperty("stage", "PRESENT_ACCEPTED")
        // Do not clear failures, rotate successful/previous engines or change preferences.
        writeOutcome(game, event)
    }

    /** Called only after an observed graphical frame, never after activity creation or a timeout. */
    fun recordSuccess(game: Game) {
        // hakuX's existing callback only proves a VkQueuePresent result, even
        // when every sampled guest pixel is white. It cannot promote fallback proof.
        if (game.systemId in setOf(SystemID.XBOX.dbname, SystemID.XBOX360.dbname)) {
            recordPresentation(game)
            return
        }
        val event = outcome(game)
        val selected = event.getProperty("lastSelected") ?: return
        val previous = event.getProperty("successful")
        if (previous != null && previous != selected) event.setProperty("previous", previous)
        event.setProperty("successful", selected)
        event.setProperty("stage", "FIRST_FRAME")
        event.remove("failed.$selected")
        event.remove("failureStage")
        writeOutcome(game, event)
    }

    /** Stage strings are bounded symbolic diagnostics; never store ROM names, paths or arbitrary exception text. */
    fun recordFailure(
        game: Game,
        stage: String,
    ) {
        require(stage.matches(Regex("[A-Z_]{1,40}")))
        val event = outcome(game)
        val selected = event.getProperty("selectedIdentity") ?: return
        event.setProperty("failed.${event.getProperty("lastSelected")}", selected)
        event.setProperty("failureStage", stage)
        event.setProperty("stage", stage)
        writeOutcome(game, event)
    }

    fun previous(game: Game): String? = outcome(game).getProperty("previous")

    fun failureStage(game: Game): String? = outcome(game).getProperty("failureStage")

    private fun identity(engine: NativeEngineRegistry.Engine): String {
        val host = BuildConfig.NATIVE_HOST_VERSION
        val version =
            NativeEngineRegistry.version(context, engine) ?: "apk-${com.swordfish.lemuroid.BuildConfig.VERSION_CODE}"
        return "${engine.id}:$version:$host"
    }

    private fun gameKey(game: Game) = "game_${game.systemId}_${digest(game.fileUri)}"

    private fun outcomeFile(game: Game): AtomicFile =
        AtomicFile(File(context.filesDir, "native-engine-outcomes/${gameKey(game)}.properties"))

    private fun outcome(game: Game): Properties =
        withOutcomeLock(game) {
            Properties().apply {
                // Read the committed base only. AtomicFile.openRead() removes .new and
                // can destroy an in-flight write by the separate native process.
                val base = outcomeFile(game).baseFile
                val backup = File("${base.path}.bak")
                val committed = if (backup.isFile) backup else base
                if (committed.isFile) committed.inputStream().use { load(it) }
            }
        }

    private fun <T> withOutcomeLock(
        game: Game,
        block: () -> T,
    ): T =
        synchronized(OUTCOME_LOCK) {
            val base = outcomeFile(game).baseFile
            base.parentFile?.mkdirs()
            RandomAccessFile(File(base.parentFile, "${base.name}.lock"), "rw").use { file ->
                file.channel.lock().use { block() }
            }
        }

    private fun writeOutcome(
        game: Game,
        values: Properties,
    ) = withOutcomeLock(game) {
        val file = outcomeFile(game)
        file.baseFile.parentFile?.mkdirs()
        val output = file.startWrite()
        try {
            values.store(output, "CARTDECK engine outcome v1")
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    companion object {
        const val AUTOMATIC = "automatic"
        private val OUTCOME_LOCK = Any()
    }

    private fun digest(value: String): String =
        MessageDigest
            .getInstance(
                "SHA-256",
            ).digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
