package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.lib.storage.scanner.DiscImageChecksum
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun mediaKind(name: String): String =
    when (name.substringAfterLast('.', "").lowercase()) {
        "bin", "img", "iso" -> "Disc image"
        "chd", "rvz", "cso", "ciso", "wbfs", "gcz", "wua", "zso", "7z", "zip" -> "Encoded or compressed container"
        "cue", "gdi", "m3u" -> "Descriptor only, excludes track files"
        else -> "Stored file"
    }

internal fun comparison(
    actual: DiscImageChecksum.Checksums,
    value: String,
): String {
    val hash = value.trim()
    if (hash.isBlank()) return "Calculated only. No reference supplied."
    if (!hash.matches(Regex("[0-9a-fA-F]+")) || hash.length !in setOf(8, 32, 40)) {
        return "Enter a hexadecimal CRC32, MD5 or SHA-1."
    }
    val result =
        DiscImageChecksum.verify(
            actual,
            hash.takeIf {
                it.length == 8
            },
            hash.takeIf { it.length == 32 },
            hash.takeIf { it.length == 40 },
        )
    if (result.allSuppliedMatched) return "The supplied checksum matches."
    return "Checksum mismatch. Check the file format and edition."
}

@Composable
internal fun DiscVerification(
    authorise: suspend () -> Boolean,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var expected by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<DiscImageChecksum.Checksums?>(null) }
    val select =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null || job != null || !enabled) return@rememberLauncherForActivityResult
            result = null
            status = "Reading disc image…"
            job =
                scope.launch {
                    try {
                        val (name, hashes) =
                            withContext(Dispatchers.IO) {
                                val name = DocumentFile.fromSingleUri(context, uri)?.name ?: "Selected file"
                                val input = requireNotNull(context.contentResolver.openInputStream(uri))
                                name to input.use { DiscImageChecksum.compute(it) { ensureActive() } }
                            }
                        status = "$name · ${mediaKind(name)}"
                        result = hashes
                    } catch (cancelled: CancellationException) {
                        status = "Check cancelled."
                        throw cancelled
                    } catch (error: Exception) {
                        status = "Could not read this file. Check access and try again."
                    } finally {
                        job = null
                    }
                }
        }
    Text("Check disc image")
    Text(
        "Compare the same edition and format. This checks the file as stored, without unpacking it.",
    )
    Text("These checksums identify files. They do not prove authenticity.")
    OutlinedTextField(
        value = expected,
        onValueChange = { expected = it.take(128) },
        singleLine = true,
        label = { Text("Reference checksum (optional)") },
    )
    if (job == null) {
        Button(enabled = enabled, onClick = { scope.launch { if (authorise()) select.launch(arrayOf("*/*")) } }) {
            Text("Choose file and calculate")
        }
    } else {
        OutlinedButton(onClick = { job?.cancel() }) { Text("Cancel check") }
    }
    if (status.isNotBlank()) Text(status)
    result?.let {
        SelectionContainer { Text("CRC32  ${it.crc32}\nMD5  ${it.md5}\nSHA-1  ${it.sha1}") }
        Text(comparison(it, expected))
    }
}
