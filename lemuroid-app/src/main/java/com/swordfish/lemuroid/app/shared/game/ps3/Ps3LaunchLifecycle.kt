package com.swordfish.lemuroid.app.shared.game.ps3

import java.io.File

/**
 * Explicit 13-stage, evidence-based PlayStation 3 launch lifecycle shared by
 * ARMSX3 and RPCS3 Libretro hosts. Never treats boot acceptance as proof of
 * guest execution and never treats an initial STOPPED handoff state as a
 * terminal failure without evidence.
 */
enum class Ps3LaunchStage(
    val order: Int,
    val playerLabel: String,
    val diagnosticCode: String,
) {
    LAUNCH_REQUESTED(1, "Opening game", "LAUNCH_REQUESTED"),
    STORAGE_ACCESS_ACQUIRED(2, "Checking storage", "STORAGE_ACCESS_ACQUIRED"),
    NATIVE_ENGINE_INITIALIZED(3, "Starting emulator", "NATIVE_ENGINE_INITIALIZED"),
    FIRMWARE_READY(4, "Firmware ready", "FIRMWARE_READY"),
    RENDERING_SURFACE_PREPARED(5, "Preparing display", "RENDERING_SURFACE_PREPARED"),
    GAME_MEDIA_STAGED(6, "Preparing game files", "GAME_MEDIA_STAGED"),
    NATIVE_BOOT_REQUESTED(7, "Starting game", "NATIVE_BOOT_REQUESTED"),
    BOOT_ACCEPTED(8, "Loading game", "BOOT_ACCEPTED"),
    GUEST_INITIALIZATION(9, "Starting the PS3 guest", "GUEST_INITIALIZATION"),
    GUEST_RUNNING(10, "Starting display", "GUEST_RUNNING"),
    FIRST_FRAME_PRESENTED(11, "Opening game", "FIRST_FRAME_PRESENTED"),
    INTERACTIVE_GAMEPLAY(12, "Playing", "INTERACTIVE_GAMEPLAY"),
    CONTROLLED_EXIT(13, "Closing game", "CONTROLLED_EXIT"),
    CONFIRMED_FAILURE(13, "Unable to start game", "CONFIRMED_FAILURE"),
}

sealed class Armsx3SampleDecision {
    data class Continue(
        val stage: Ps3LaunchStage,
        val playerStatus: String,
        val hasFrameTiming: Boolean,
    ) : Armsx3SampleDecision()

    data class ConfirmedFailure(
        val reason: String,
    ) : Armsx3SampleDecision()
}

sealed class LibretroReturnDecision {
    data object ControlledExit : LibretroReturnDecision()

    data object PackageInstalled : LibretroReturnDecision()

    data class ConfirmedFailure(
        val reason: String,
    ) : LibretroReturnDecision()
}

class Ps3LaunchStateMachine(
    val engineId: String,
    private val startupHandoffGraceMs: Long = 20_000L,
    private val stoppedConfirmationSamples: Int = 2,
) {
    var stage: Ps3LaunchStage = Ps3LaunchStage.LAUNCH_REQUESTED
        private set

    var lastVerifiedStage: Ps3LaunchStage = Ps3LaunchStage.LAUNCH_REQUESTED
        private set

    var hasObservedActiveGuest: Boolean = false
        private set

    private var bootAcceptedAtMs: Long = 0L
    private var lastActivityAtMs: Long = 0L
    private var lastProgressMessage: String = ""
    private var consecutiveStoppedAfterActive: Int = 0

    fun advanceTo(next: Ps3LaunchStage) {
        if (stage == Ps3LaunchStage.CONTROLLED_EXIT || stage == Ps3LaunchStage.CONFIRMED_FAILURE) return
        if (next == Ps3LaunchStage.CONTROLLED_EXIT || next == Ps3LaunchStage.CONFIRMED_FAILURE) {
            stage = next
            return
        }
        if (next.order >= stage.order) {
            stage = next
            lastVerifiedStage = next
        }
    }

    fun onBootAccepted(nowMs: Long) {
        bootAcceptedAtMs = nowMs
        lastActivityAtMs = nowMs
        consecutiveStoppedAfterActive = 0
        advanceTo(Ps3LaunchStage.BOOT_ACCEPTED)
    }

    fun onFirstFramePresented() {
        advanceTo(Ps3LaunchStage.FIRST_FRAME_PRESENTED)
        advanceTo(Ps3LaunchStage.INTERACTIVE_GAMEPLAY)
    }

    fun onControlledExit() {
        stage = Ps3LaunchStage.CONTROLLED_EXIT
    }

    fun onConfirmedFailure() {
        if (stage != Ps3LaunchStage.CONTROLLED_EXIT) {
            stage = Ps3LaunchStage.CONFIRMED_FAILURE
        }
    }

    /**
     * Evaluates an ARMSX3 native system_state sample after boot acceptance.
     * Ordinals match upstream ARMSX3 System.h:
     * 0=STOPPED, 1=LOADING, 2=STOPPING, 3=RUNNING, 4=PAUSED, 5=FROZEN, 6=READY, 7=STARTING.
     */
    fun evaluateArmsx3Sample(
        state: Int,
        framePeriodNs: Long,
        progressMessage: String,
        nowMs: Long,
    ): Armsx3SampleDecision {
        if (progressMessage.isNotBlank() && progressMessage != lastProgressMessage) {
            lastProgressMessage = progressMessage
            lastActivityAtMs = nowMs
        }
        return when (state) {
            1, 6, 7 -> {
                hasObservedActiveGuest = true
                consecutiveStoppedAfterActive = 0
                lastActivityAtMs = nowMs
                advanceTo(Ps3LaunchStage.GUEST_INITIALIZATION)
                Armsx3SampleDecision.Continue(
                    stage = stage,
                    playerStatus = progressMessage.ifBlank { "Waiting for native startup" },
                    hasFrameTiming = false,
                )
            }
            3 -> {
                hasObservedActiveGuest = true
                consecutiveStoppedAfterActive = 0
                lastActivityAtMs = nowMs
                advanceTo(Ps3LaunchStage.GUEST_RUNNING)
                Armsx3SampleDecision.Continue(
                    stage = stage,
                    playerStatus = "Starting display",
                    hasFrameTiming = framePeriodNs > 0L,
                )
            }
            4 -> {
                hasObservedActiveGuest = true
                consecutiveStoppedAfterActive = 0
                Armsx3SampleDecision.Continue(
                    stage = stage,
                    playerStatus = "Game paused",
                    hasFrameTiming = false,
                )
            }
            5 -> {
                onConfirmedFailure()
                Armsx3SampleDecision.ConfirmedFailure(
                    "The PS3 emulator stopped responding. Your saves and firmware were kept.",
                )
            }
            2 -> {
                Armsx3SampleDecision.Continue(
                    stage = stage,
                    playerStatus = "Stopping game",
                    hasFrameTiming = false,
                )
            }
            0 -> {
                if (hasObservedActiveGuest) {
                    consecutiveStoppedAfterActive++
                    if (consecutiveStoppedAfterActive >= stoppedConfirmationSamples) {
                        onConfirmedFailure()
                        Armsx3SampleDecision.ConfirmedFailure(
                            "The game stopped before gameplay started. Check the game files, " +
                                "licence and firmware, or try the other PS3 engine.",
                        )
                    } else {
                        Armsx3SampleDecision.Continue(
                            stage = stage,
                            playerStatus = "Loading game",
                            hasFrameTiming = false,
                        )
                    }
                } else {
                    val baseline = maxOf(bootAcceptedAtMs, lastActivityAtMs)
                    if (baseline == 0L || (nowMs - baseline) < startupHandoffGraceMs) {
                        Armsx3SampleDecision.Continue(
                            stage = stage,
                            playerStatus = progressMessage.ifBlank { "Starting game" },
                            hasFrameTiming = false,
                        )
                    } else {
                        onConfirmedFailure()
                        Armsx3SampleDecision.ConfirmedFailure(
                            "The PS3 emulator accepted launch but the game did not start. " +
                                "Check the game files, firmware and licences, or try the other PS3 engine.",
                        )
                    }
                }
            }
            else ->
                Armsx3SampleDecision.Continue(
                    stage = stage,
                    playerStatus = progressMessage.ifBlank { "Loading game" },
                    hasFrameTiming = false,
                )
        }
    }

    fun evaluateLibretroReturn(
        result: String,
        leaving: Boolean,
        packageInstalled: Boolean,
    ): LibretroReturnDecision {
        if (leaving || result.startsWith("PS3_CANCELLED")) {
            onControlledExit()
            return LibretroReturnDecision.ControlledExit
        }
        if (packageInstalled) {
            onControlledExit()
            return LibretroReturnDecision.PackageInstalled
        }
        onConfirmedFailure()
        return LibretroReturnDecision.ConfirmedFailure(
            result.ifBlank { "RPCS3 Libretro exited before displaying gameplay." },
        )
    }

    companion object {
        /**
         * Validates staged media before invoking ARMSX3 _armsx3_boot so incomplete disc folders
         * produce an explicit actionable message rather than an opaque NOTHING_TO_BOOT code.
         */
        fun validateArmsx3BootTarget(media: File): File {
            if (media.isFile) return media
            if (media.isDirectory) {
                val hasBootExecutable =
                    File(media, "PS3_GAME/USRDIR/EBOOT.BIN").isFile ||
                        File(media, "USRDIR/EBOOT.BIN").isFile ||
                        File(media, "EBOOT.BIN").isFile
                check(hasBootExecutable) {
                    "This PS3 folder is missing EBOOT.BIN. Select the complete disc folder and retry."
                }
                return media
            }
            error("Game files are missing. Re-add the cartridge or check storage permissions.")
        }
    }
}
