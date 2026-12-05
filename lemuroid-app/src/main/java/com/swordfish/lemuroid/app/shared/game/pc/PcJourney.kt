package com.swordfish.lemuroid.app.shared.game.pc

/**
 * PREP-05: the approved PC (Shandalar) acceptance journey as one enforced Android-side
 * ordering model, built ON the existing PcWine implementation (incorporated via #373) —
 * it creates no provisioning, import or execution behaviour of its own. Each step is
 * performed by the existing classes; this model only enforces their order and the
 * resume contract (a cold reopen returns to RESUMABLE only when a persistent save was
 * recorded):
 *  - CONTENT_SELECTED — PcWineFolderTree.scan / PcWineImportSettings (folder + EXE pick)
 *  - CARTRIDGE_CREATED — PcWineCartridges.importExecutable / PcWineFolderBundle.importFolder
 *  - RUNTIME_PROVISIONED — PcWineExecution.Runtime (verified runtime) via PcWineRuntime
 *  - WORKING_DIRECTORY_SET — the cartridge workspace (PcCartridgeStore / Runtime.directory)
 *  - EXECUTING — PcWineExecution.start
 *  - SAVE_PERSISTED / COLD_REOPENED / RESUMED — cartridge workspace saves + relaunch
 * Production wiring implements [PcRuntimeGateway] by delegating to those classes.
 */

enum class PcJourneyStep {
    CONTENT_SELECTED,
    CARTRIDGE_CREATED,
    RUNTIME_PROVISIONED,
    WORKING_DIRECTORY_SET,
    EXECUTING,
    SAVE_PERSISTED,
    COLD_REOPENED,
    RESUMED,
}

/**
 * Adapter boundary over the existing PcWine classes (see [PcJourney]): the production
 * implementation delegates provisionRuntime to PcWineExecution.Runtime verification and
 * launch to PcWineExecution.start — it must not grow a second runtime implementation.
 */
interface PcRuntimeGateway {
    fun provisionRuntime(windowsRuntimeRequested: Boolean): Boolean

    fun launch(workingDirectory: String): Boolean
}

class PcJourney(
    private val gateway: PcRuntimeGateway,
) {
    private val completed = mutableListOf<PcJourneyStep>()
    private var workingDirectory: String? = null
    private var windowsRuntimeRequested = false

    fun completedSteps(): List<PcJourneyStep> = completed.toList()

    fun requestWindowsRuntime() {
        windowsRuntimeRequested = true
    }

    fun selectContent(
        folderPath: String,
        executableName: String,
    ): Boolean {
        if (folderPath.isBlank() || executableName.isBlank()) return false
        return advance(PcJourneyStep.CONTENT_SELECTED)
    }

    fun createCartridge(): Boolean = advance(PcJourneyStep.CARTRIDGE_CREATED)

    fun provisionRuntime(): Boolean {
        if (!gateway.provisionRuntime(windowsRuntimeRequested)) return false
        return advance(PcJourneyStep.RUNTIME_PROVISIONED)
    }

    fun setWorkingDirectory(path: String): Boolean {
        if (path.isBlank()) return false
        workingDirectory = path
        return advance(PcJourneyStep.WORKING_DIRECTORY_SET)
    }

    fun execute(): Boolean {
        val directory = workingDirectory ?: return false
        if (!gateway.launch(directory)) return false
        return advance(PcJourneyStep.EXECUTING)
    }

    fun recordPersistentSave(): Boolean = advance(PcJourneyStep.SAVE_PERSISTED)

    /** Cold reopen is only meaningful after a persistent save exists. */
    fun coldReopen(): Boolean {
        if (PcJourneyStep.SAVE_PERSISTED !in completed) return false
        return advance(PcJourneyStep.COLD_REOPENED)
    }

    fun resume(): Boolean = advance(PcJourneyStep.RESUMED)

    private fun advance(step: PcJourneyStep): Boolean {
        val expectedIndex = completed.size
        if (PcJourneyStep.entries[expectedIndex] != step) return false
        completed += step
        return true
    }
}
