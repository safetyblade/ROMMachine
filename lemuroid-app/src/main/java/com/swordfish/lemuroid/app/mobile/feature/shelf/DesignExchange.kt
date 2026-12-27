package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal class DesignExchange(
    val incoming: Uri?,
    val consumed: () -> Unit,
    val styles: List<ShelfBanner>,
    val save: suspend (NamedAppearance) -> Unit,
)

@Composable
internal fun DesignTransfer(
    exchange: DesignExchange,
    draft: ShelfAppearance,
    carty: CartProfileIdentity,
    onAdded: (NamedAppearance) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val assets = remember { CartdeckDecalStore(context) }
    var name by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<PortableDesign?>(null) }
    var selectedStyle by remember { mutableStateOf<ShelfBanner?>(null) }
    var mode by remember { mutableStateOf(StudioPreviewMode.SHELF) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun perform(
        message: String,
        action: suspend () -> Unit,
    ) {
        if (busy) return
        busy = true
        error = null
        notice = null
        scope.launch {
            try {
                action()
            } catch (
                cancel: kotlinx.coroutines.CancellationException,
            ) {
                throw cancel
            } catch (failure: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }

    fun load(uri: Uri) {
        perform("Could not open this design. Choose a complete CARTDECK v1 file with supported artwork.") {
            val candidate =
                withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    context.contentResolver.openInputStream(uri)!!.use(DesignPackage::read)
                }
            preview = candidate
        }
    }
    LaunchedEffect(exchange.incoming, busy) {
        if (!busy) {
            exchange.incoming?.let {
                exchange.consumed()
                load(it)
            }
        }
    }

    fun export(uri: Uri?) {
        perform("Could not save the design. Check its name, artwork and destination space.") {
            val share =
                withContext(Dispatchers.IO) {
                    val pack =
                        DesignPackage.write(
                            PortableDesign(
                                name.trim(),
                                draft,
                                carty,
                                selectedStyle,
                                draft.decal?.let {
                                    assets.portableImage(it.assetId)
                                },
                            ),
                        )
                    if (uri != null) {
                        require(uri.scheme == "content")
                        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(pack) }
                        null
                    } else {
                        val folder = File(context.cacheDir, "shared-designs").apply { mkdirs() }
                        folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }
                            ?.forEach { it.delete() }
                        val file = File.createTempFile("Design-", DesignPackage.EXT, folder)
                        file.writeBytes(pack)
                        FileProvider.getUriForFile(context, "${context.packageName}.support", file)
                    }
                }
            if (share != null) {
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = DesignPackage.MIME
                            putExtra(Intent.EXTRA_STREAM, share)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        },
                        "Share design",
                    ),
                )
            } else {
                notice = "Design exported."
            }
            exporting = false
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::load) }
    val writer =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(DesignPackage.MIME),
        ) { uri -> uri?.let(::export) }
    Row {
        TextButton(enabled = !busy, onClick = {
            error = null
            name = ""
            selectedStyle = null
            exporting = true
        }) { Text("Export Design") }
        TextButton(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) { Text("Import Design") }
    }
    if (busy) LinearProgressIndicator()
    notice?.let { Text(it) }
    if (!exporting && preview == null) error?.let { Text(it) }
    if (exporting || preview != null) {
        val item = preview
        val appearance = item?.appearance ?: draft
        val valid =
            name.isNotBlank() &&
                name.none {
                    it.isISOControl() ||
                        it == '/' ||
                        it == '\\' ||
                        it == '[' ||
                        it == '{'
                }

        fun close() {
            if (!busy) {
                exporting = false
                preview = null
                error = null
            }
        }
        AlertDialog(onDismissRequest = ::close, title = { Text(item?.name ?: "Export Design") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (item == null) {
                    OutlinedTextField(value = name, onValueChange = {
                        name = it.take(60)
                    }, label = { Text("Design name") }, singleLine = true)
                }
                PlayerBannerCard(
                    CartdeckBannerCatalogue.byId(appearance.bannerId),
                    "Design preview",
                    item?.identity ?: carty,
                    "Player banner and CARTY",
                )
                CoordinatedLivePreview(appearance, mode, { mode = it })
                Text(
                    "Includes hardware, cartridge, Shelf, colours, decoration and lighting.",
                )
                if (appearance.decal != null) {
                    Text(
                        if (item == null) {
                            "Includes your decal. Check sharing rights."
                        } else {
                            "Includes a personal decal."
                        },
                    )
                    item?.image?.let { bytes ->
                        val bitmap =
                            remember(
                                bytes,
                            ) {
                                android.graphics.BitmapFactory.decodeByteArray(
                                    bytes,
                                    0,
                                    bytes.size,
                                ).asImageBitmap()
                            }
                        androidx.compose.foundation.Image(bitmap, "Decal", Modifier.height(88.dp))
                    }
                }
                if (item == null && exchange.styles.isNotEmpty()) {
                    Text("Optional section style • no names, photos or games")
                    TextButton(onClick = {
                        selectedStyle = null
                    }) { Text(if (selectedStyle == null) "✓ No section style" else "No section style") }
                    exchange.styles.forEachIndexed {
                            index,
                            style,
                        ->
                        TextButton(onClick = {
                            selectedStyle = style
                        }) {
                            SectionBanner(
                                if (style == selectedStyle) "✓ Style ${index + 1}" else "Style ${index + 1}",
                                style,
                            )
                        }
                    }
                }
                item?.style?.let { SectionBanner("Section style", it) }
                if (item != null) {
                    Text(
                        "Adds a copy to My designs. Your active design stays unchanged.",
                    )
                }
                error?.let { Text(it) }
                if (busy) LinearProgressIndicator()
            }
        }, dismissButton = { TextButton(enabled = !busy, onClick = ::close) { Text("Cancel") } }, confirmButton = {
            if (item == null) {
                TextButton(enabled = valid && !busy, onClick = { export(null) }) { Text("Share") }
                Button(
                    enabled = valid && !busy,
                    onClick = { writer.launch(name.trim() + DesignPackage.EXT) },
                ) { Text("Save file") }
            } else {
                Button(enabled = !busy, onClick = {
                    perform("Could not add the design. Check available space and retry.") {
                        val id =
                            withContext(
                                Dispatchers.IO,
                            ) { item.image?.let { assets.stageImage(it).also(assets::promote) } }
                        val saved = item.saved(id)
                        exchange.save(saved)
                        onAdded(saved)
                        preview = null
                        notice = "Saved ${item.name} in My designs."
                    }
                }) { Text("Save new design") }
            }
        })
    }
}
