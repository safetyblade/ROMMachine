package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var inspection by rememberSaveable { mutableStateOf<String?>(null) }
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
                        val result =
                            withContext(Dispatchers.IO) {
                                runCatching { inspectVitaSelection(context, uri, requireNotNull(operation)) }
                            }
                        result.fold(
                            onSuccess = { summary ->
                                pendingUri = uri.toString()
                                inspection = summary
                            },
                            onFailure = {
                                notice = it.message ?: "Unable to inspect selected file."
                                busy = false
                                operation = null
                            },
                        )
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

    inspection?.let { summary ->
        fun cancelSelection() {
            inspection = null
            pendingUri = null
            operation = null
            busy = false
            notice = "Installation cancelled before changes were made."
        }
        AlertDialog(
            onDismissRequest = ::cancelSelection,
            title = { Text("Review Vita installation") },
            text = { Text(summary) },
            confirmButton = {
                TextButton(onClick = {
                    val selected = pendingUri
                    inspection = null
                    pendingUri = null
                    if (selected == null) {
                        cancelSelection()
                    } else {
                        scope.launch {
                            if (authorise()) {
                                try {
                                    openHost(Uri.parse(selected))
                                } catch (_: Exception) {
                                    cancelSelection()
                                    notice = "Unable to open Vita installer."
                                }
                            } else {
                                cancelSelection()
                                notice = "Manager authorisation required."
                            }
                        }
                    }
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = ::cancelSelection) { Text("Cancel") }
            },
        )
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

private fun inspectVitaSelection(
    context: android.content.Context,
    uri: Uri,
    operation: String,
): String {
    require(uri.scheme == "content") { "Select a local document." }
    val columns = android.provider.OpenableColumns.DISPLAY_NAME to android.provider.OpenableColumns.SIZE
    val (name, size) =
        context.contentResolver.query(uri, arrayOf(columns.first, columns.second), null, null, null)
            ?.use { cursor ->
                require(cursor.moveToFirst()) { "Selected file unavailable." }
                requireNotNull(cursor.getString(0)) to if (cursor.isNull(1)) null else cursor.getLong(1)
            } ?: error("Selected file metadata unavailable.")
    val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
    val accepted =
        when (operation) {
            VitaLaunchContract.GAME -> setOf("vpk", "zip", "pkg")
            VitaLaunchContract.FIRMWARE -> setOf("pup")
            VitaLaunchContract.LICENSE -> setOf("rif", "bin")
            else -> error("Unsupported installation operation.")
        }
    require(extension in accepted) { "Unsupported file type. Select ${accepted.sorted().joinToString()}." }
    val limit = 16L * 1024 * 1024 * 1024
    val reserve = 256L * 1024 * 1024
    if (size != null && size >= 0) {
        require(size in 1..limit) { "Selected file is empty or exceeds the staging limit." }
        require(size <= context.cacheDir.usableSpace - reserve) { "Insufficient storage to stage this file." }
    }
    val header = ByteArray(4)
    val count =
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            var read = 0
            while (read < header.size) {
                val next = input.read(header, read, header.size - read)
                if (next <= 0) break
                read += next
            }
            read
        }
    require(count == 4) { "Selected file is incomplete." }
    when (extension) {
        "vpk", "zip" ->
            require(header[0] == 0x50.toByte() && header[1] == 0x4b.toByte()) {
                "Selected archive does not have a ZIP signature."
            }
        "pkg" ->
            require(header.contentEquals(byteArrayOf(0x7f, 0x50, 0x4b, 0x47))) {
                "Selected file does not have a PlayStation PKG signature."
            }
    }
    return buildString {
        appendLine(name)
        appendLine("Type: ${extension.uppercase(java.util.Locale.ROOT)}")
        appendLine("Size: ${size?.takeIf { it >= 0 }?.let { "$it bytes" } ?: "Unknown"}")
        if (extension == "pkg") appendLine("A matching imported license is required and checked by Vita3K.")
        append("Native installation validates content before admission to Shelf.")
    }
}
