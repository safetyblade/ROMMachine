package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.os.Build
import android.os.PowerManager

/**
 * Read-only thermal telemetry helper for gameplay hosts and diagnostics.
 * Observes Android PowerManager thermal status (API 29+) and headroom (API 30+)
 * without silently degrading image quality or modifying player preferences.
 */
internal object ThermalStatusMonitor {
    data class Snapshot(
        val statusCode: Int,
        val statusLabel: String,
        val headroom: Float?,
    ) {
        fun summary(): String =
            if (headroom != null && headroom.isFinite()) {
                "$statusLabel (headroom=${"%.2f".format(java.util.Locale.US, headroom)})"
            } else {
                statusLabel
            }

        val isThrottling: Boolean
            get() = statusCode >= PowerManager.THERMAL_STATUS_MODERATE
    }

    fun labelFor(status: Int): String =
        when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "NONE"
            PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
            PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN"
            else -> "UNKNOWN($status)"
        }

    fun read(context: Context): Snapshot? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val power = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
        val status = runCatching { power.currentThermalStatus }.getOrNull() ?: return null
        val headroom =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { power.getThermalHeadroom(10) }
                    .getOrNull()
                    ?.takeIf { it.isFinite() && !it.isNaN() }
            } else {
                null
            }
        return Snapshot(status, labelFor(status), headroom)
    }
}
