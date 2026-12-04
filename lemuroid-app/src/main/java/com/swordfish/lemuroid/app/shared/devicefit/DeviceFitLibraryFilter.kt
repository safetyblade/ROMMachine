package com.swordfish.lemuroid.app.shared.devicefit

import com.swordfish.lemuroid.lib.library.SystemID

/**
 * DF-04 device-aware library management. Visibility is applied at query level
 * (Shelf / GEM) and automatic-import eligibility at scanner admission. Filtering
 * is never destructive: a hidden or ineligible system keeps its ROMs, saves,
 * profiles and cartridge identities, and restoring it is a preference change only.
 * Authorisation (Junior restrictions, Manager approval) is always supplied by the
 * caller from the existing profile policy — DeviceFit preferences never grant it.
 */
object DeviceFitLibraryFilter {
    enum class Admission {
        ADMIT,
        ADMIT_WITH_WARNING,
        SKIP_AUTOMATIC,
        DENY_UNAUTHORISED,
    }

    enum class LaunchDecision {
        ALLOW,
        ALLOW_WITH_WARNING,
        DENY_UNAUTHORISED,
    }

    /** Shelf / GEM query filter. Unauthorised systems are excluded before visibility is considered. */
    fun <T> filterVisible(
        items: List<T>,
        systemOf: (T) -> SystemID,
        preferences: SystemPreferences,
        authorised: (SystemID) -> Boolean,
    ): List<T> = items.filter { preferences.isVisible(systemOf(it), authorised(systemOf(it))) }

    /** Automatic ROM discovery admission for one system. */
    fun automaticImportAdmission(
        system: SystemID,
        preferences: SystemPreferences,
        authorised: Boolean,
    ): Admission =
        when {
            !authorised -> Admission.DENY_UNAUTHORISED
            preferences.admitsAutomaticImport(system, authorised) -> Admission.ADMIT
            else -> Admission.SKIP_AUTOMATIC
        }

    /**
     * Manual import is an explicit adult choice: a DeviceFit exclusion warns but
     * does not block. Only the caller's authorisation verdict can deny it.
     */
    fun manualImportAdmission(
        system: SystemID,
        preferences: SystemPreferences,
        authorised: Boolean,
    ): Admission =
        when {
            !authorised -> Admission.DENY_UNAUTHORISED
            preferences.admitsAutomaticImport(system, authorised) -> Admission.ADMIT
            else -> Admission.ADMIT_WITH_WARNING
        }

    /**
     * Gameplay is advisory-gated only. Demanding or unverified suitability warns;
     * it never blocks an authorised adult, and it never overrides Junior denial.
     */
    fun launchDecision(
        system: SystemID,
        preferences: SystemPreferences,
        authorised: Boolean,
        suitability: Suitability? = null,
    ): LaunchDecision =
        when {
            !authorised -> LaunchDecision.DENY_UNAUTHORISED
            suitability == Suitability.DEMANDING ||
                suitability == Suitability.NOT_VERIFIED ||
                !preferences.isVisible(system, authorised) -> LaunchDecision.ALLOW_WITH_WARNING
            else -> LaunchDecision.ALLOW
        }

    /** Systems currently hidden by visibility preferences (their media is preserved, not missing). */
    fun hiddenSystems(
        allSystems: Set<SystemID>,
        preferences: SystemPreferences,
    ): Set<SystemID> =
        if (preferences.visibleSystems == null) {
            emptySet()
        } else {
            allSystems - preferences.visibleSystems
        }

    /** Restoring previously hidden systems: widen visibility; nothing is rebuilt or rescanned destructively. */
    fun restoreVisibility(
        preferences: SystemPreferences,
        systems: Set<SystemID>,
    ): SystemPreferences =
        preferences.copy(
            visibleSystems = preferences.visibleSystems?.plus(systems),
        )

    fun restoreAllVisibility(preferences: SystemPreferences): SystemPreferences =
        preferences.copy(visibleSystems = null)

    /**
     * Builds preferences from a DeviceFit selection mode. Visibility and automatic
     * import are chosen independently, exactly as the setup Systems stage presents them.
     */
    fun preferencesFromSelection(
        visibilityMode: SystemSelection,
        importMode: SystemSelection,
        systems: Set<SystemID>,
        suitability: Map<SystemID, Suitability>,
        customVisible: Set<SystemID> = emptySet(),
        customImport: Set<SystemID> = emptySet(),
    ): SystemPreferences =
        SystemPreferences(
            visibleSystems =
                if (visibilityMode == SystemSelection.ALL) {
                    null
                } else {
                    DeviceFitSelection.suggest(visibilityMode, systems, suitability, customVisible)
                },
            automaticImportSystems =
                if (importMode == SystemSelection.ALL) {
                    null
                } else {
                    DeviceFitSelection.suggest(importMode, systems, suitability, customImport)
                },
        )
}
