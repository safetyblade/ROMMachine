package com.swordfish.lemuroid.app.shared.presentation

import com.swordfish.lemuroid.app.shared.input.ControlsSection
import com.swordfish.lemuroid.app.shared.input.ControlsSectionState

/**
 * PREP-02 foundation: reusable presentation primitives shared by engine hosts so the
 * Libretro and native game menus stop duplicating them. Pure logic only — hosts render.
 */

data class SectionHeader(
    val title: String,
    val summary: String,
    val expanded: Boolean,
    val chevronUp: Boolean,
)

fun ControlsSectionState.headerFor(section: ControlsSection): SectionHeader {
    val state = viewState(section)
    return SectionHeader(
        title = section.title,
        summary = state.summary,
        expanded = state.expanded,
        chevronUp = state.expanded,
    )
}

enum class RecoveryAction {
    RETRY,
    RESELECT_CONTENT,
    OPEN_SETTINGS,
    RESTORE_BACKUP,
    RETURN_TO_SHELF,
    CONTACT_SUPPORT,
}

enum class PresentationError {
    CONTENT_NOT_FOUND,
    ENGINE_FAILED_TO_START,
    SAVE_DATA_UNREADABLE,
    STORAGE_FULL,
    PERMISSION_DENIED,
    UNKNOWN,
}

/** Unified error/recovery screen model: every host shows the same recovery options per kind. */
data class ErrorScreen(
    val error: PresentationError,
    val messageKey: String,
    val recoveryActions: List<RecoveryAction>,
)

fun errorScreenFor(error: PresentationError): ErrorScreen =
    when (error) {
        PresentationError.CONTENT_NOT_FOUND ->
            ErrorScreen(
                error,
                "error.content_not_found",
                listOf(RecoveryAction.RESELECT_CONTENT, RecoveryAction.RETURN_TO_SHELF),
            )
        PresentationError.ENGINE_FAILED_TO_START ->
            ErrorScreen(
                error,
                "error.engine_failed",
                listOf(RecoveryAction.RETRY, RecoveryAction.OPEN_SETTINGS, RecoveryAction.RETURN_TO_SHELF),
            )
        PresentationError.SAVE_DATA_UNREADABLE ->
            ErrorScreen(
                error,
                "error.save_unreadable",
                listOf(RecoveryAction.RESTORE_BACKUP, RecoveryAction.RETURN_TO_SHELF),
            )
        PresentationError.STORAGE_FULL ->
            ErrorScreen(
                error,
                "error.storage_full",
                listOf(RecoveryAction.OPEN_SETTINGS, RecoveryAction.RETURN_TO_SHELF),
            )
        PresentationError.PERMISSION_DENIED ->
            ErrorScreen(
                error,
                "error.permission_denied",
                listOf(RecoveryAction.OPEN_SETTINGS, RecoveryAction.RETURN_TO_SHELF),
            )
        PresentationError.UNKNOWN ->
            ErrorScreen(
                error,
                "error.unknown",
                listOf(RecoveryAction.RETRY, RecoveryAction.RETURN_TO_SHELF, RecoveryAction.CONTACT_SUPPORT),
            )
    }

enum class MenuDirection { UP, DOWN, LEFT, RIGHT }

/**
 * Physical-controller menu navigation: a rows x columns focus grid. Focus clamps at edges
 * (no wrap) so menu behaviour is predictable on every host; hosts may layer wrap if designed.
 */
class MenuFocusGrid(
    val rows: Int,
    val columns: Int,
) {
    init {
        require(rows > 0 && columns > 0) { "Menu grid must not be empty" }
    }

    var focusIndex: Int = 0
        private set

    fun move(direction: MenuDirection): Int {
        val row = focusIndex / columns
        val col = focusIndex % columns
        val (newRow, newCol) =
            when (direction) {
                MenuDirection.UP -> (row - 1).coerceAtLeast(0) to col
                MenuDirection.DOWN -> (row + 1).coerceAtMost(rows - 1) to col
                MenuDirection.LEFT -> row to (col - 1).coerceAtLeast(0)
                MenuDirection.RIGHT -> row to (col + 1).coerceAtMost(columns - 1)
            }
        focusIndex = newRow * columns + newCol
        return focusIndex
    }
}
