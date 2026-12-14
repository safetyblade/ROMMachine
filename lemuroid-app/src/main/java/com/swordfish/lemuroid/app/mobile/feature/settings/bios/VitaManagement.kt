package com.swordfish.lemuroid.app.mobile.feature.settings.bios

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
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
    library: @Composable (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var operation by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var retryPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var needsLicense by rememberSaveable { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf("") }
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var inspection by rememberSaveable { mutableStateOf<String?>(null) }
    var authorisedForPending by rememberSaveable { mutableStateOf(false) }
    val unavailable = VitaReadiness.runtimeUnavailable(context)
    val host =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val explicit = operation == VitaLaunchContract.GAME
            scope.launch {
                try {
                    notice = result.data?.getStringExtra(VitaLaunchContract.EXTRA_RECEIPT)
                        ?: "Vita operation cancelled or interrupted."
                    // A cancelled or rejected licence must not unlock the pending package.
                    if (operation == VitaLaunchContract.GAME || result.resultCode == Activity.RESULT_OK) {
                        needsLicense = result.data?.getBooleanExtra(VitaLaunchContract.NEEDS_LICENSE, false) == true
                    }
                    if (result.resultCode == Activity.RESULT_OK && contentManagement && !needsLicense) {
                        if (explicit) notice += " Creating Shelf cartridges…"
                        onCatalogueChanged(explicit)
                        notice = result.data?.getStringExtra(VitaLaunchContract.EXTRA_RECEIPT).orEmpty()
                        if (explicit) notice += " Shelf updated. Choose Play below."
                        if (explicit && !needsLicense) retryPackage = null
                        if (operation == VitaLaunchContract.LICENSE && retryPackage != null) {
                            notice += " Retry the selected package to verify this licence."
                        }
                    }
                } catch (_: Exception) {
                    notice = "Vita operation returned; Shelf reconciliation requires retry."
                } finally {
                    busy = false
                    operation = null
                    authorisedForPending = false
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
        try {
            host.launch(intent)
            if (operation == VitaLaunchContract.GAME) retryPackage = uri?.toString()
        } catch (_: android.content.ActivityNotFoundException) {
            notice = "Vita installer unavailable. Check the installed engine in BIOS Management."
            busy = false
            operation = null
            authorisedForPending = false
        }
    }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) {
                busy = false
                operation = null
                authorisedForPending = false
            } else {
                scope.launch {
                    if (authorise()) {
                        val result =
                            withContext(Dispatchers.IO) {
                                runCatching { inspectVitaSelection(context, uri, requireNotNull(operation)) }
                            }
                        result.fold(
                            onSuccess = { summary ->
                                authorisedForPending = true
                                pendingUri = uri.toString()
                                inspection = summary
                            },
                            onFailure = {
                                notice = it.message ?: "Unable to inspect selected file."
                                busy = false
                                operation = null
                                authorisedForPending = false
                            },
                        )
                    } else {
                        notice = "Manager authorisation required."
                        busy = false
                        operation = null
                        authorisedForPending = false
                    }
                }
            }
        }

    fun start(next: String?) {
        if (busy || unavailable != null) return
        busy = true
        operation = next
        authorisedForPending = false
        notice = if (next == null) "Checking installed titles…" else "Select a file to inspect"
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
            authorisedForPending = false
            notice = "Installation cancelled before changes were made."
        }
        AlertDialog(
            onDismissRequest = ::cancelSelection,
            title = { Text("Review Vita installation") },
            text = { Text(summary) },
            confirmButton = {
                TextButton(onClick = {
                    val selected = pendingUri
                    val alreadyAuthorised = authorisedForPending
                    inspection = null
                    pendingUri = null
                    authorisedForPending = false
                    if (selected == null) {
                        cancelSelection()
                    } else {
                        scope.launch {
                            if (alreadyAuthorised || authorise()) {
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
                }) { Text("Install") }
            },
            dismissButton = {
                TextButton(onClick = ::cancelSelection) { Text("Cancel") }
            },
        )
    }

    val state = VitaReadiness.components(context)

    fun status(value: Boolean?) =
        when (value) {
            true -> "Ready"
            false -> "Missing"
            null -> "Check required"
        }
    if (contentManagement) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        painterResource(com.swordfish.lemuroid.lib.R.drawable.game_system_vita),
                        null,
                        Modifier.size(62.dp),
                        tint = androidx.compose.ui.graphics.Color.Unspecified,
                    )
                    Column {
                        Text("PlayStation Vita", style = MaterialTheme.typography.titleLarge)
                        Text(
                            unavailable ?: if (state.ready) "System files verified" else "Setup required",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Text(
                    "Firmware · ${status(state.firmware)}    Fonts · ${status(state.fonts)}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && (state.ready || onOpenFirmware != null),
                    onClick = { if (state.ready) start(VitaLaunchContract.GAME) else onOpenFirmware?.invoke() },
                ) {
                    Text(if (state.ready) "Install Game" else "Complete Setup")
                }
                Text(
                    if (state.ready) {
                        "Select a VPK, ZIP or PKG. Installed games appear on Shelf."
                    } else {
                        "Check firmware and fonts in BIOS Management before installing games."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary)
        if (needsLicense) {
            Button(onClick = { start(VitaLaunchContract.LICENSE) }, enabled = !busy) {
                Text("Select matching licence")
            }
        }
        if (retryPackage != null && !busy && state.ready && !needsLicense) {
            OutlinedButton(onClick = {
                val selected = retryPackage ?: return@OutlinedButton
                busy = true
                scope.launch {
                    try {
                        if (authorise()) {
                            val uri = Uri.parse(selected)
                            val summary =
                                withContext(Dispatchers.IO) {
                                    inspectVitaSelection(context, uri, VitaLaunchContract.GAME)
                                }
                            operation = VitaLaunchContract.GAME
                            authorisedForPending = true
                            pendingUri = selected
                            inspection = summary
                        } else {
                            busy = false
                        }
                    } catch (_: Exception) {
                        notice = "Select the package again to renew file access."
                        busy = false
                        retryPackage = null
                    }
                }
            }) { Text("Retry selected package") }
        }
        library(!busy && state.ready)
        Text("Manage Vita", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy && unavailable == null,
            onClick = { start(null) },
        ) {
            Text("Refresh installed Vita games")
        }
        TextButton(onClick = { start(VitaLaunchContract.LICENSE) }, enabled = !busy && unavailable == null) {
            Text("Import licence · RIF or BIN")
        }
        onOpenFirmware?.let {
            TextButton(
                onClick = it,
                enabled = !busy,
            ) { Text("BIOS Management · firmware and fonts") }
        }
    } else {
        LemuroidCardSettingsGroup(title = { Text("PlayStation Vita") }) {
            GuidedSetup(
                included = unavailable ?: "Vita engine included · Experimental (off by default)",
                required =
                    "Download official PS Vita system software (PSVUPDAT.PUP) and the official font package " +
                        "(PSP2UPDAT.PUP) from PlayStation Support.",
                receipt =
                    "Firmware · ${status(state.firmware)}   Fonts · ${status(state.fonts)}\n" +
                        VitaReadiness.firmwareEvidenceSummary(context),
                ready = state.ready && unavailable == null,
                next =
                    if (state.ready && unavailable == null) {
                        "Install a game in CARTVAULT. Add its matching licence if requested, then launch from Shelf."
                    } else {
                        "Select each required PUP separately below, then refresh to verify both components."
                    },
            )
            TextButton(onClick = {
                val url = "https://www.playstation.com/en-us/support/hardware/psvita/system-software/"
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure {
                        notice = "Open PlayStation Support in your browser and choose PS Vita system software."
                    }
            }) { Text("Get official PS Vita firmware") }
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
        val copies = if (operation == VitaLaunchContract.GAME) 2 else 1
        require(size * copies <= context.cacheDir.usableSpace - reserve) { "Insufficient storage to stage this file." }
    }
    val header = ByteArray(5)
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
    require(count >= 4) { "Selected file is incomplete." }
    when (extension) {
        "vpk", "zip" ->
            require(header[0] == 0x50.toByte() && header[1] == 0x4b.toByte()) {
                "Selected archive does not have a ZIP signature."
            }
        "pkg" ->
            require(
                header[0] == 0x7f.toByte() &&
                    header[1] == 0x50.toByte() &&
                    header[2] == 0x4b.toByte() &&
                    header[3] == 0x47.toByte(),
            ) {
                "Selected file does not have a PlayStation PKG signature."
            }
        "pup" ->
            require(
                count == 5 &&
                    header.contentEquals(byteArrayOf(0x53, 0x43, 0x45, 0x55, 0x46)),
            ) {
                "Selected file is not a valid PlayStation PUP firmware archive."
            }
    }
    return buildString {
        appendLine(name)
        appendLine("Type: ${extension.uppercase(java.util.Locale.ROOT)}")
        appendLine("Size: ${size?.takeIf { it >= 0 }?.let { "$it bytes" } ?: "Unknown"}")
        appendLine("Available storage · ${context.filesDir.usableSpace / 1048576} MiB")
        if (extension == "pkg") appendLine("We’ll check for a matching licence before installing.")
        append("Native installation validates content before admission to Shelf.")
    }
}
