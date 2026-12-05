package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryCodec
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import kotlinx.coroutines.launch
import java.io.File

/** Legacy access is never an authenticated secondary-player session. Fail closed for Junior,
 * Standard, invalid registry data or a future enabled multi-player flag. */
internal object LegacySafeSaveAccess {
    fun credentialRequired(context: Context): Boolean {
        val registry = File(context.applicationContext.filesDir, "cartdeck/profile-registry.txt")
        return registry.exists() || File(registry.path + ".bak").exists()
    }

    fun permitted(context: Context): Boolean =
        runCatching {
            if (PlayerProfile.MULTI_PLAYER_ENABLED ||
                GemRatingLocalStore.open(context).session.profileId != PlayerProfile.LEGACY_OWNER_ID
            ) {
                return@runCatching false
            }
            val root = context.applicationContext.filesDir.canonicalFile
            val registry = File(root, "cartdeck/profile-registry.txt")
            val backup = File(registry.path + ".bak")
            if (!registry.exists() && !backup.exists()) return@runCatching true
            // Do not authorise from a stale backup after a failed profile switch.
            if (registry != registry.canonicalFile || !registry.isFile ||
                registry.length() !in 1L..1048576L
            ) {
                return@runCatching false
            }
            val active = ProfileRegistryCodec.decode(registry.readText())?.active()
            active != null && active.kind == ProfileKind.MANAGER && !active.archived
        }.getOrDefault(false)

    fun requireOwner(context: Context) {
        check(permitted(context)) { "Current local Manager save access is required" }
    }
}

/** The legacy unconfigured install keeps its established behaviour. Once configured,
 * Manager entry requires the existing device credential path for each new visit. */
@Composable
internal fun LegacySaveAccessGate(
    verify: suspend () -> Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var verified by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    when {
        !LegacySafeSaveAccess.permitted(context) -> Text("Save storage is locked for the current profile.")
        !LegacySafeSaveAccess.credentialRequired(context) || verified -> content()
        else -> {
            TextButton(
                enabled = !checking,
                onClick = {
                    checking = true
                    scope.launch {
                        verified =
                            runCatching { verify() }.getOrDefault(false) && LegacySafeSaveAccess.permitted(context)
                        checking = false
                    }
                },
            ) { Text("Verify Manager access") }
        }
    }
}
