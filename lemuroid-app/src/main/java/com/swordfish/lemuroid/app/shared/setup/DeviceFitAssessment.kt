package com.swordfish.lemuroid.app.shared.setup

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.view.InputDevice
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.SmartVisual
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2Storage
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.ps3.Ps3Storage
import java.io.File
import java.security.MessageDigest

/** Include recognised native consoles without changing scanner or launch eligibility. */
internal object DeviceFitSystemCatalogue {
    fun all(): List<GameSystem> =
        (GameSystem.all() + NativeGameSystems.configurations()).distinctBy {
            it.id
        }.filter { NativeGameSystems.active(it.id.dbname) }
}

/**
 * Android adapter for B2-02 DeviceFit: builds the capability snapshot and the
 * per-system engine requirements from the existing NativeEngineRegistry hardware
 * probe and engine declarations — no new device probing and no benchmarking.
 */
object DeviceFitAssessment {
    fun report(context: Context): DeviceFitReport {
        val hardware = NativeEngineRegistry.hardware(context)
        val display = DisplaySettingsStore(context).readSafely(null)
        val gamepads = connectedGamepads()
        val memory = ActivityManager.MemoryInfo()
        val memoryKnown =
            runCatching {
                (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            }.isSuccess
        val snapshot =
            DeviceCapabilitySnapshot(
                androidApi = hardware.android,
                architectures = hardware.architectures,
                glesVersion = hardware.gles,
                vulkanVersion = hardware.vulkan,
                processorCount = Runtime.getRuntime().availableProcessors(),
                totalMemoryBytes = memory.totalMem.takeIf { memoryKnown && it > 0 },
                availableMemoryBytes = memory.availMem.takeIf { memoryKnown && it >= 0 },
                availableStorageBytes = context.filesDir.usableSpace.takeIf { it > 0 },
                connectedGamepads = gamepads,
                socModel = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null,
            )
        val enginesBySystem =
            DeviceFitSystemCatalogue.all().associate { it.id.dbname to NativeEngineRegistry.engines(it) }
        val requirements =
            enginesBySystem.mapValues { (_, engines) ->
                engines.map { engine ->
                    EngineRequirement(
                        engineId = engine.id,
                        engineName = engine.name,
                        minimumAndroid = engine.minimumAndroid,
                        architectures = engine.architectures,
                        minimumGles = engine.minimumGles,
                        minimumVulkan = engine.minimumVulkan,
                    )
                }
            }
        val directory = DirectoriesManager(context).getSystemDirectory()
        val fit = DeviceFit.assess(snapshot, requirements)
        val systems =
            fit.systems.map { system ->
                system.copy(
                    readiness =
                        enginesBySystem[system.systemId].orEmpty().map { engine ->
                            readiness(context, directory, engine, display, hardware.gles ushr 16)
                        },
                )
            }
        // Fingerprint only the assessment inputs; never expose raw platform or settings data.
        val revision = contextRevision(hardware, display, gamepads, systems)
        return fit.copy(
            systems = systems,
            observedAtMillis = System.currentTimeMillis(),
            assessmentRevision = revision,
            gameplay = gameplayEvidence(context),
        )
    }

    /** Existing receipt history is scoped to the active legacy player and may contain imported records. */
    private fun gameplayEvidence(context: Context): List<DeviceFitGameplayEvidence> {
        if (PlayerProfile.MULTI_PLAYER_ENABLED) return emptyList()
        return runCatching {
            val player = GemRatingLocalStore.open(context).session.profileId
            val records = GemActivityStats(context).receipts(player)
            val journal = GameSessionCheckpoint(context).read()
            val session = journal?.getProperty("session")
            val system = journal?.getProperty("system")
            val engine = journal?.getProperty("actualEngine")?.takeIf { it.isNotBlank() && it != "NOT_CAPTURED" }
            val build = GemActivityStats.currentLocalBuild()
            records.groupBy { it.system }.map { (id, receipts) ->
                val recorded = receipts.filter { it.localEngine != null && it.localBuild != null }
                val live =
                    id == system && engine != null &&
                        journal?.getProperty("statsPlayer") == player &&
                        receipts.any { it.session == session && it.millis > 0 && it.localEngine == null }
                val latest = recorded.maxByOrNull { it.lastPlayed }
                DeviceFitGameplayEvidence(
                    systemId = id,
                    engine = if (live) engine else latest?.localEngine,
                    localSessions = recorded.size + if (live) 1 else 0,
                    currentBuildSessions = recorded.count { it.localBuild == build },
                    historySessions = receipts.size,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun connectedGamepads(): Int =
        InputDevice.getDeviceIds().count { id ->
            InputDevice.getDevice(id)?.let { device ->
                !device.isVirtual &&
                    (
                        device.supportsSource(InputDevice.SOURCE_GAMEPAD) ||
                            device.supportsSource(InputDevice.SOURCE_JOYSTICK)
                    )
            } == true
        }

    private fun contextRevision(
        hardware: NativeEngineRegistry.Hardware,
        display: DisplaySettingsStore.Snapshot,
        gamepads: Int,
        systems: List<SystemFit>,
    ): String {
        val inputs = listOf(Build.FINGERPRINT, hardware, display, gamepads, systems).joinToString("\n")
        return MessageDigest.getInstance("SHA-256")
            .digest(inputs.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun readiness(
        context: Context,
        directory: File,
        engine: NativeEngineRegistry.Engine,
        display: DisplaySettingsStore.Snapshot,
        glEsMajor: Int,
    ): EngineReadinessEvidence {
        val availability = runCatching { NativeEngineRegistry.eligibility(context, engine) }.getOrNull()
        val runtime =
            when {
                availability == null -> "Runtime readiness not verified"
                !availability.eligible -> availability.reason ?: "Runtime unavailable"
                engine.host == NativeEngineRegistry.Host.VITA3K_ANDROID -> "Packaged Vita host; gameplay not verified"
                engine.manifest == null -> "Hardware eligible; provisioned core not verified"
                else -> "Packaged runtime eligible; gameplay not verified"
            }
        val config = engine.config
        val firmwareReady: Boolean? =
            when (engine.host) {
                NativeEngineRegistry.Host.ARMSX2_ANDROID -> Armsx2Storage.hasUserBios(context.filesDir)
                NativeEngineRegistry.Host.ARMSX3_ANDROID, NativeEngineRegistry.Host.RPCS3_LIBRETRO ->
                    Ps3Storage(context.filesDir, engine.id).firmwareInstalled()
                NativeEngineRegistry.Host.VITA3K_ANDROID ->
                    com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness.lastFirmwareObservation(context)
                NativeEngineRegistry.Host.CEMU_VULKAN -> null // Keys are cartridge-specific, not system-wide.
                else -> {
                    if (config == null) {
                        if (engine.firmware.isEmpty()) true else null
                    } else if (config.requiredBIOSFiles.any { name -> !File(directory, name).isFile }) {
                        false
                    } else if (config.requiredBIOSFiles.any { name -> File(directory, name).length() == 0L }) {
                        false
                    } else if (config.regionalBIOSFiles.isNotEmpty()) {
                        null
                    } else {
                        true
                    }
                }
            }
        val firmware =
            if (config != null) {
                fun status(name: String): String =
                    if (File(directory, name).let { it.isFile && it.length() > 0L }) "present" else "not found"

                config.requiredBIOSFiles.map { "$it: ${status(it)} (required)" } +
                    config.regionalBIOSFiles.values.distinct().map { "$it: ${status(it)} (region dependent)" }
            } else {
                engine.firmware.map {
                    val status =
                        when (firmwareReady) {
                            true -> "engine-owned firmware present; runtime validation still required"
                            false -> "not installed"
                            null ->
                                if (engine.host == NativeEngineRegistry.Host.VITA3K_ANDROID) {
                                    "not yet verified by native runtime"
                                } else {
                                    "cartridge-specific; check during launch"
                                }
                        }
                    "$it: $status"
                }
            }
        return EngineReadinessEvidence(
            engineId = engine.id,
            runtime = runtime,
            firmware = firmware,
            version = NativeEngineRegistry.version(context, engine),
            prerequisitesReady = if (availability?.eligible == true) firmwareReady else null,
            runtimeEligible = availability?.eligible,
            cartridgeSpecific =
                engine.host == NativeEngineRegistry.Host.CEMU_VULKAN ||
                    (config?.regionalBIOSFiles?.isNotEmpty() == true && firmwareReady == null),
            presentationAdvice =
                if (display.error != null) {
                    "Display preferences need review."
                } else if (availability?.eligible == true) {
                    SmartVisual.describe(
                        SmartVisual.resolve(
                            display.effective,
                            engine.system,
                            engine.host == NativeEngineRegistry.Host.LIBRETRO,
                            glEsMajor,
                        ),
                    ) + " (selected global preference; actual renderer checked at launch)"
                } else {
                    null
                },
            controlsAdvice = engine.controllers.takeIf { availability?.eligible == true },
        )
    }
}

/**
 * Durable manual engine choices for DeviceFit, in the app's SharedPreferences
 * pattern. A stored choice is the player's own and always wins over a DeviceFit
 * recommendation (see [DeviceFit.effectiveEngine]); clearing it returns the system
 * to the recommendation. DeviceFit itself never writes a choice.
 */
class DeviceFitChoiceStore(
    private val preferences: SharedPreferences,
) {
    fun manualChoice(systemId: String): String? = preferences.getString(key(systemId), null)

    fun saveManualChoice(
        systemId: String,
        engineId: String,
    ) {
        preferences.edit().putString(key(systemId), engineId).apply()
    }

    fun clearManualChoice(systemId: String) {
        preferences.edit().remove(key(systemId)).apply()
    }

    private fun key(systemId: String) = "devicefit_choice_$systemId"

    companion object {
        fun open(context: Context): DeviceFitChoiceStore =
            DeviceFitChoiceStore(context.getSharedPreferences("cartdeck_device_fit", Context.MODE_PRIVATE))
    }
}
