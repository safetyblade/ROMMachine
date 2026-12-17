package com.swordfish.lemuroid.app.mobile.feature.game

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.touchinput.radial.settings.TouchControllerID
import kotlinx.coroutines.flow.collect
import java.io.File
import java.security.MessageDigest

internal enum class GripArcDirectionSize(val label: String, val multiplier: Float?) {
    AUTO("Automatic", null),
    ORIGINAL("Original", 1f),
    LARGE("Large (+25%)", 1.25f),
    MAXIMUM("Extra large (+50%)", 1.5f),
}

internal class GripArcDirectionStore(context: Context) {
    private val profile = ProfileRuntimeResolver.activeIdentity(context).profileId
    private val key =
        MessageDigest.getInstance("SHA-256").digest(profile.toByteArray())
            .joinToString("") { "%02x".format(it) }
    private val store = DisplaySettingsStore(File(context.filesDir, "cartdeck/dpad-size/$key"))

    fun observe() = store.observe(null)

    fun selection(
        snapshot: DisplaySettingsStore.Snapshot,
        system: SystemID,
    ): GripArcDirectionSize {
        val stored = snapshot.effective.engineOptions["dpad:${system.name}"]
        return GripArcDirectionSize.entries.firstOrNull { it.name == stored } ?: GripArcDirectionSize.AUTO
    }

    fun save(
        system: SystemID,
        value: GripArcDirectionSize,
    ) {
        store.setEngineOption(
            null,
            "dpad",
            system.name,
            value.name,
            GripArcDirectionSize.entries.map { it.name }.toSet(),
        )
    }
}

internal fun supportsDirectionSize(controller: TouchControllerID?): Boolean =
    StandaloneGripArcLayout.supports(controller) &&
        controller !in
        setOf(TouchControllerID.WII_SIDEWAYS, TouchControllerID.WII_NUNCHUK, TouchControllerID.WII_CLASSIC)

@Composable
internal fun rememberGripArcDirectionSize(system: SystemID): State<GripArcDirectionSize> {
    val context = LocalContext.current
    val profile = ProfileRuntimeResolver.activeIdentity(context).profileId
    val store = remember(context, profile) { GripArcDirectionStore(context) }
    return produceState(GripArcDirectionSize.AUTO, store, system) {
        store.observe().collect { value = store.selection(it, system) }
    }
}
