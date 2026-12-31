package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.CachePolicy
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PROMPT =
    "Create unbranded 4:3 landscape cartridge artwork at 2048 × 1536 pixels for [title]. " +
        "Show [subject] in [setting] with [style and colours]. Keep the top 7% clear of faces and titles. " +
        "Use a strong silhouette and readable contrast at thumbnail size. " +
        "Use [short title] in large clear lettering or omit text. No console banner, frame, watermark or platform logo."

@Composable
internal fun ArtworkTools(
    game: Game,
    draft: CoverPlacement,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val look = LocalShelfAppearance.current
    val palette = rememberCartridgePalette(look, look.edition)
    val backdrop = MaterialTheme.colorScheme.primaryContainer.toArgb()
    var help by rememberSaveable(game.cartridgeId) { mutableStateOf(false) }
    var pending by rememberSaveable(game.cartridgeId) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember(game.cartridgeId) { mutableStateOf("") }
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
            val placement = pending?.let { CoverPlacement.read(it) }
            pending = null
            if (uri != null && placement != null) {
                busy = true
                scope.launch {
                    try {
                        exportArtwork(context, game, placement, palette, backdrop, uri)
                        message = "Artwork exported"
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        message = "Could not export. Check the image and destination, then try again."
                    } finally {
                        busy = false
                    }
                }
            }
        }
    TextButton(
        enabled = !busy && pending == null,
        onClick = {
            message = ""
            pending = draft.encode()
            try {
                export.launch("CARTDECK-artwork.png")
            } catch (_: android.content.ActivityNotFoundException) {
                pending = null
                message = "No document picker available."
            }
        },
    ) { Text(if (busy) "Exporting…" else "Export preview as PNG") }
    if (message.isNotBlank()) Text(message)
    TextButton(onClick = { help = !help }) { Text("Create Your Own Artwork") }
    if (help) {
        Text("Use 4:3 landscape, ideally 2048 × 1536 pixels. Choose PNG, JPEG or WebP up to 16 MiB.")
        Box(Modifier.width(196.dp).aspectRatio(4f / 3f), contentAlignment = androidx.compose.ui.Alignment.Center) {
            CoverSignature()
            Text("Title and subject", style = MaterialTheme.typography.labelMedium)
        }
        Text(
            "Keep the top 7% clear for the banner. Use a short, high-contrast title and a subject " +
                "you can recognise at thumbnail size.",
        )
        Text("Generate unbranded artwork and let CARTDECK add Signature once. Edit from the original image.")
        Text(PROMPT, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = {
            clipboard.setText(AnnotatedString(PROMPT))
            message = "Prompt copied"
        }) { Text("Copy artwork prompt") }
    }
}

internal suspend fun exportArtwork(
    context: Context,
    game: Game,
    placement: CoverPlacement,
    palette: CartridgeVisualPalette,
    backdrop: Int,
    uri: Uri,
) = withContext(Dispatchers.IO) {
    require(uri.toString() != game.displayCoverUrl())
    val source =
        game.displayCoverUrl()?.let {
            val request =
                cartridgeArtworkRequest(context, game, 0).newBuilder()
                    .size(2048, 2048).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED).build()
            val result = context.imageLoader.execute(request)
            checkNotNull((result.drawable as? BitmapDrawable)?.bitmap)
        }
    val output = Bitmap.createBitmap(2048, 1536, Bitmap.Config.ARGB_8888)
    try {
        drawFinishedCover(
            Canvas(output), 2048f, 1536f, source, placement, game.systemId, palette,
            if (placement.signature) SignatureBanner(context) else null, backdrop,
        )
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
            check(output.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    } finally {
        output.recycle()
    }
}
