package com.swordfish.lemuroid.app.shared.input

/**
 * CTRL-UX-01A foundation (PREP-01): shared expandable/collapsible section state for the
 * Controls screen. Pure logic — no UI toolkit — so Libretro and native hosts share one
 * behaviour contract:
 *  - sections start compact (nothing expanded),
 *  - the same header toggles a section open and closed,
 *  - Android Back closes the active section before it may leave Controls,
 *  - collapsing never discards a dirty mapping draft,
 *  - focus/scroll position is captured on open and returned on close.
 */
enum class ControlsSection(
    val title: String,
) {
    CONTROLLER_LAYOUT("Controller layout"),
    TOUCH_CONTROLS("Touch controls"),
    PHYSICAL_CONTROLLER("Physical controller"),
    PRESSURE_AND_TRIGGERS("Pressure & Triggers"),
    ADVANCED("Advanced"),
}

data class SectionViewState(
    val section: ControlsSection,
    val expanded: Boolean,
    val summary: String,
    val restoreFocusToken: Int?,
)

class ControlsSectionState(
    private val summaries: Map<ControlsSection, () -> String>,
    private val capabilityGate: (ControlsSection) -> Boolean = { true },
) {
    private var expandedSection: ControlsSection? = null
    private val focusTokens = mutableMapOf<ControlsSection, Int>()
    private var nextFocusToken = 1

    /** Sections the host may show; capability-gated sections (e.g. pressure) are hidden, never faked. */
    fun visibleSections(): List<ControlsSection> = ControlsSection.entries.filter(capabilityGate)

    fun viewState(section: ControlsSection): SectionViewState {
        require(section in visibleSections()) { "Section $section is not available on this host" }
        return SectionViewState(
            section = section,
            expanded = section == expandedSection,
            summary = summaries[section]?.invoke().orEmpty(),
            restoreFocusToken = focusTokens[section],
        )
    }

    /** Toggle the header for [section]. Returns the focus token to restore when collapsing, else null. */
    fun toggle(section: ControlsSection): Int? {
        require(section in visibleSections()) { "Section $section is not available on this host" }
        return if (expandedSection == section) {
            expandedSection = null
            focusTokens[section]
        } else {
            expandedSection = section
            focusTokens[section] = nextFocusToken++
            null
        }
    }

    /**
     * Back handling for CTRL-UX-01A: returns true when Back was consumed by closing the
     * active section (caller must not navigate away), false when nothing was open.
     * Capture/dialog cancellation is handled by the caller before this is consulted.
     */
    fun onBackPressed(): Boolean {
        if (expandedSection == null) return false
        expandedSection = null
        return true
    }

    fun expanded(): ControlsSection? = expandedSection

    fun collapseAll() {
        expandedSection = null
    }
}
