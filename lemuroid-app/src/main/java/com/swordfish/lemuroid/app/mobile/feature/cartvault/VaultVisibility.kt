package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** Presentation only: never removes a library row, source, layout position or save. */
internal class VaultVisibility(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("cartvault-visibility-v1", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(prefs.getStringSet("hidden", emptySet()).orEmpty().toSet())
    val hidden = mutable.asStateFlow()

    fun setHidden(
        cartridgeId: String,
        hide: Boolean,
    ): Boolean {
        require(UUID.fromString(cartridgeId).toString() == cartridgeId)
        val next = if (hide) mutable.value + cartridgeId else mutable.value - cartridgeId
        if (!prefs.edit().putStringSet("hidden", next).commit()) return false
        mutable.value = next
        return true
    }
}
