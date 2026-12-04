package com.swordfish.lemuroid.app.shared.devicefit

import android.content.Context
import com.swordfish.lemuroid.lib.library.SystemID

/**
 * Durable stores for DF-02/03/04, in the SharedPreferences pattern already used by
 * this tree (see CartridgeQuickSetup / EngineSelectionPreferences). Assessments,
 * setup drafts/records and library preferences live under separate keys so that
 * rerunning DeviceFit can never disturb setup state or library preferences.
 */
class DeviceFitAssessmentStore(
    context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(assessments: List<SystemAssessment>) {
        val value =
            assessments.joinToString("\n") { assessment ->
                listOf(
                    assessment.system.name,
                    assessment.context.deviceEvidenceVersion,
                    assessment.context.engineVersion,
                    assessment.context.settingsVersion,
                    assessment.observedAtMillis.toString(),
                    assessment.evidence.name,
                    assessment.suitability.name,
                    assessment.readiness.name,
                    assessment.reasons.joinToString("~") { it.replace("~", "-") },
                    assessment.engineIds.joinToString(","),
                    assessment.renderer.orEmpty(),
                ).joinToString("|")
            }
        preferences.edit().putString(KEY_ASSESSMENTS, value).apply()
    }

    fun load(): List<SystemAssessment> {
        val raw = preferences.getString(KEY_ASSESSMENTS, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        return raw
            .lineSequence()
            .mapNotNull { line ->
                runCatching {
                    val parts = line.split("|")
                    SystemAssessment(
                        system = SystemID.valueOf(parts[0]),
                        context = AssessmentContext(parts[1], parts[2], parts[3]),
                        observedAtMillis = parts[4].toLong(),
                        evidence = EvidenceKind.valueOf(parts[5]),
                        suitability = Suitability.valueOf(parts[6]),
                        readiness = RuntimeReadiness.valueOf(parts[7]),
                        reasons = parts[8].split("~").filter { it.isNotBlank() },
                        engineIds = parts[9].split(",").filter { it.isNotBlank() },
                        renderer = parts[10].ifBlank { null },
                    )
                }.getOrNull()
            }.toList()
    }

    companion object {
        private const val PREFS = "cartdeck_devicefit"
        private const val KEY_ASSESSMENTS = "assessments_v1"
    }
}

class SystemPreferencesStore(
    context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): SystemPreferences =
        SystemPreferences(
            visibleSystems = decodeSystems(preferences.getString(KEY_VISIBLE, null)),
            automaticImportSystems = decodeSystems(preferences.getString(KEY_IMPORT, null)),
        )

    fun save(value: SystemPreferences) {
        preferences
            .edit()
            .putString(KEY_VISIBLE, encodeSystems(value.visibleSystems))
            .putString(KEY_IMPORT, encodeSystems(value.automaticImportSystems))
            .apply()
    }

    private fun encodeSystems(systems: Set<SystemID>?): String? = systems?.joinToString(",") { it.name }

    private fun decodeSystems(raw: String?): Set<SystemID>? {
        if (raw == null) return null
        if (raw.isEmpty()) return emptySet()
        return raw.split(",").mapNotNull { name -> runCatching { SystemID.valueOf(name) }.getOrNull() }.toSet()
    }

    companion object {
        private const val PREFS = "cartdeck_devicefit"
        private const val KEY_VISIBLE = "visible_systems_v1"
        private const val KEY_IMPORT = "import_systems_v1"
    }
}

/** DF-03 setup persistence: draft and record under separate keys; finishing replaces the draft. */
class UnifiedSetupStore(
    context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val isCompleted: Boolean get() = loadRecord() != null

    fun saveDraft(draft: UnifiedSetupDraft) {
        preferences.edit().putString(KEY_DRAFT, UnifiedSetupCodec.encodeDraft(draft)).apply()
    }

    fun loadDraft(): UnifiedSetupDraft? = UnifiedSetupCodec.decodeDraft(preferences.getString(KEY_DRAFT, null))

    fun finish(record: SetupRecord) {
        preferences
            .edit()
            .putString(KEY_RECORD, UnifiedSetupCodec.encodeRecord(record))
            .remove(KEY_DRAFT)
            .apply()
    }

    fun loadRecord(): SetupRecord? = UnifiedSetupCodec.decodeRecord(preferences.getString(KEY_RECORD, null))

    /** Skipping setup is a completed outcome, not a missing record. */
    fun skip(completedAtMillis: Long) = finish(UnifiedSetupDraft.skippedRecord(completedAtMillis))

    companion object {
        private const val PREFS = "cartdeck_unified_setup"
        private const val KEY_DRAFT = "draft_v1"
        private const val KEY_RECORD = "record_v1"
    }
}
