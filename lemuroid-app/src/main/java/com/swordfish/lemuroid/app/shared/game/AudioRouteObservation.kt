package com.swordfish.lemuroid.app.shared.game

/**
 * PREP-02 slice implementing PREP-09 (SUP-DIAG-01) RECONCILIATION.md §4 item 1 —
 * implemented ONCE here, cross-referenced from both deliverables, not duplicated.
 *
 * Android-side audio-route observation for the existing SUP-DIAG-01 `mediaRoute`
 * evidence key: the host observes the output device Android is actually routing to
 * (AudioManager device types, passed in as ints so this stays pure/testable) and
 * records an observed label — or NOT_CAPTURED when nothing is observed. This is the
 * device route Android is using; per-host native route confirmation remains CX scope
 * in PREP-09. No new wire keys: `mediaRoute` is already in the 01A allowlist.
 */
object AudioRouteObservation {
    const val NOT_CAPTURED = "NOT_CAPTURED"
    const val EVIDENCE_KEY = "mediaRoute"

    // AudioDeviceInfo type constants (stable Android API values).
    private const val TYPE_BUILTIN_SPEAKER = 2
    private const val TYPE_WIRED_HEADSET = 3
    private const val TYPE_WIRED_HEADPHONES = 4
    private const val TYPE_BLUETOOTH_A2DP = 8
    private const val TYPE_HDMI = 9
    private const val TYPE_USB_DEVICE = 11
    private const val TYPE_USB_HEADSET = 22
    private const val TYPE_HEARING_AID = 23
    private const val TYPE_BLE_HEADSET = 26
    private const val TYPE_BLE_SPEAKER = 27

    private val labels =
        mapOf(
            TYPE_BUILTIN_SPEAKER to "SPEAKER",
            TYPE_WIRED_HEADSET to "WIRED_HEADSET",
            TYPE_WIRED_HEADPHONES to "WIRED_HEADPHONES",
            TYPE_BLUETOOTH_A2DP to "BLUETOOTH",
            TYPE_HDMI to "HDMI",
            TYPE_USB_DEVICE to "USB",
            TYPE_USB_HEADSET to "USB",
            TYPE_HEARING_AID to "HEARING_AID",
            TYPE_BLE_HEADSET to "BLUETOOTH_LE",
            TYPE_BLE_SPEAKER to "BLUETOOTH_LE",
        )

    /**
     * Observed route label for the active output device types. When several outputs are
     * present, the first non-speaker route wins (an external route is the informative
     * one); unknown/unobserved stays NOT_CAPTURED — never a guessed route.
     */
    fun observe(activeOutputTypes: List<Int>): String {
        if (activeOutputTypes.isEmpty()) return NOT_CAPTURED
        val mapped = activeOutputTypes.mapNotNull { labels[it] }
        if (mapped.isEmpty()) return NOT_CAPTURED
        return mapped.firstOrNull { it != "SPEAKER" } ?: "SPEAKER"
    }

    /** Receipt fragment replacing the hardcoded `route=NOT_CAPTURED` when a route is observed. */
    fun receiptFragment(activeOutputTypes: List<Int>): String = "route=${observe(activeOutputTypes)}"
}
