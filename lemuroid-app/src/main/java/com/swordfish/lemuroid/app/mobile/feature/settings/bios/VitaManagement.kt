package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract
import com.swordfish.lemuroid.app.shared.game.vita.VitaReadiness
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidCardSettingsGroup
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsMenuLink
import kotlinx.coroutines.launch

@Composable
internal fun VitaManagement(
    authorise: suspend () -> Boolean,
    onCatalogueChanged: suspend (Boolean) -> Unit,
    contentManagement: Boolean = false,
    onOpenFirmware: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var operation by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val unavailable = VitaReadiness.runtimeUnavailable(context)
    val host =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val explicit = operation == VitaLaunchContract.GAME
            scope.launch {
                try {
                    notice = result.data?.getStringExtra(VitaLaunchContract.EXTRA_RECEIPT)
                        ?: "Vita operation cancelled or interrupted."
                    if (result.resultCode == Activity.RESULT_OK && contentManagement) onCatalogueChanged(explicit)
                } catch (_: Exception) {
                    notice = "Vita operation returned; Shelf reconciliation requires retry."
                } finally {
                    busy = false
                    operation = null
                }
            }
        }

    fun openHost(uri: Uri?) {
        val intent = Intent().setClassName(context, VitaLaunchContract.ACTIVITY)
        if (operation == null) {
            intent.putExtra(VitaLaunchContract.EXTRA_DISCOVER, true)
        } else {
            intent.putExtra(VitaLaunchContract.EXTRA_OPERATION, operation)
            intent.data = uri
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        host.launch(intent)
    }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) {
                busy = false
                operation = null
            } else {
                scope.launch {
                    if (authorise()) {
                        openHost(uri)
                    } else {
                        notice = "Manager authorisation required."
                        busy = false
                        operation = null
                    }
                }
            }
        }

    fun start(next: String?) {
        if (busy || unavailable != null) return
        busy = true
        operation = next
        if (next != null) {
            picker.launch(arrayOf("*/*"))
        } else {
            scope.launch {
                if (authorise()) {
                    openHost(null)
                } else {
                    busy = false
                    notice = "Manager authorisation required."
                }
            }
        }
    }

    LemuroidCardSettingsGroup(title = { Text("PlayStation Vita") }) {
        Text(
            unavailable ?: when (VitaReadiness.lastFirmwareObservation(context)) {
                true -> "Firmware and fonts verified by Vita3K at last check."
                false -> "Required firmware or fonts missing."
                null -> "Firmware not yet checked. Refresh or install your own firmware."
            },
        )
        if (contentManagement) {
            LemuroidSettingsMenuLink(
                title = { Text("Import game license") },
                subtitle = { Text("Your own matching RIF or BIN license for PKG content.") },
                enabled = !busy && unavailable == null,
                onClick = { start(VitaLaunchContract.LICENSE) },
            )
            LemuroidSettingsMenuLink(
                title = { Text("Install Vita game") },
                subtitle = { Text("Select your own VPK, ZIP or licensed PKG. Adds installed titles to Shelf.") },
                enabled = !busy && unavailable == null,
                onClick = { start(VitaLaunchContract.GAME) },
            )
            LemuroidSettingsMenuLink(
                title = { Text("Refresh installed Vita games") },
                subtitle = { Text("Discover installed titles and reconcile Shelf cartridges.") },
                enabled = !busy && unavailable == null,
                onClick = { start(null) },
            )
            onOpenFirmware?.let { open ->
                LemuroidSettingsMenuLink(
                    title = { Text("Manage firmware & BIOS") },
                    subtitle = { Text("Install or refresh required Vita firmware and fonts.") },
                    enabled = !busy,
                    onClick = open,
                )
            }
        } else {
            LemuroidSettingsMenuLink(
                title = { Text("Install firmware / fonts") },
                subtitle = { Text("Select your own PUP file; install both required components.") },
                enabled = !busy && unavailable == null,
                onClick = { start(VitaLaunchContract.FIRMWARE) },
            )
            LemuroidSettingsMenuLink(
                title = { Text("Refresh firmware readiness") },
                subtitle = { Text("Check required firmware and fonts in Vita3K.") },
                enabled = !busy && unavailable == null,
                onClick = { start(null) },
            )
        }
        if (busy) Text("Vita operation in progress")
        if (notice.isNotBlank()) Text(notice)
    }
}
