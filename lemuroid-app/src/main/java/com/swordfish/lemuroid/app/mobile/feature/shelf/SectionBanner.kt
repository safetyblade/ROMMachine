package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

private val accents =
    mapOf(
        "Berry" to Color(0xff822854),
        "Ocean" to Color(0xff13517a),
        "Pine" to Color(0xff205c45),
        "Amber" to Color(0xff784300),
    )

@Composable
internal fun SectionBanner(
    title: String,
    banner: ShelfBanner?,
    highContrast: Boolean = false,
) {
    if (banner == null || !banner.enabled) return
    val color = accents[banner.accent]
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clip(MaterialTheme.shapes.small)
            .background(color ?: scheme.primaryContainer),
        contentAlignment = Alignment.CenterStart,
    ) {
        val height = if (banner.compact) 36.dp else 64.dp
        if (banner.image != null && !highContrast) {
            AsyncImage(
                Uri.parse(banner.image),
                null,
                Modifier.fillMaxWidth().height(height),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(Modifier.size(height))
        }
        if (!highContrast && banner.pattern != "none") {
            Box(
                Modifier.matchParentSize().drawBehind {
                    drawCartdeckSurfaceDesign(
                        banner.pattern,
                        "none",
                        Rect(Offset.Zero, size),
                        emptyList(),
                        Color.White.copy(alpha = .32f),
                        Color.White,
                        18.dp.toPx(),
                        0f,
                    )
                },
            )
        }
        Text(
            "${banner.icon}  $title".trim(),
            modifier =
                Modifier.background(if (highContrast) scheme.surface else color ?: scheme.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            color =
                if (highContrast) {
                    scheme.onSurface
                } else if (color == null) {
                    scheme.onPrimaryContainer
                } else {
                    Color.White
                },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
internal fun BannerOptions(
    title: String,
    banner: ShelfBanner?,
    saved: List<ShelfBanner>,
    change: (ShelfBanner?) -> Unit,
) {
    val context = LocalContext.current
    var error by remember { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && banner != null) {
                error =
                    runCatching {
                        require(uri.scheme == "content")
                        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        change(banner.copy(image = uri.toString()))
                    }.isFailure
            }
        }
    Text("Section banner", style = MaterialTheme.typography.titleMedium)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { change(ShelfBanner(icon = "")) }) { Text("Plain") }
        saved.forEachIndexed {
                index,
                style,
            ->
            TextButton(onClick = { change(style) }) { Text("Saved style ${index + 1}") }
        }
        SectionDesigns.styles.forEach { (name, style) -> TextButton(onClick = { change(style) }) { Text(name) } }
    }
    TextButton(onClick = { change((banner ?: ShelfBanner()).copy(enabled = banner?.enabled != true)) }) {
        Text(if (banner?.enabled == true) "Disable banner" else "Show banner")
    }
    if (banner == null) return
    if (banner.enabled) {
        SectionBanner(title, banner)
        Text("Pattern")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            CartdeckSurfaceDesign.patterns.forEach {
                    (id, name) ->
                FilterChip(banner.pattern == id, { change(banner.copy(pattern = id)) }, { Text(name) })
            }
        }
        Text("Icon")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf("", "★", "◆", "♥", "♫", "⚡", "●").forEach { icon ->
                FilterChip(banner.icon == icon, { change(banner.copy(icon = icon)) }, { Text(icon.ifEmpty { "None" }) })
            }
        }
        Text("Accent")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            (listOf("Theme") + accents.keys).forEach { accent ->
                FilterChip(banner.accent == accent, { change(banner.copy(accent = accent)) }, { Text(accent) })
            }
        }
        TextButton(onClick = {
            change(banner.copy(compact = !banner.compact))
        }) { Text(if (banner.compact) "Use taller banner" else "Use compact banner") }
        TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text("Choose banner image") }
        if (error) Text("Choose a local image that allows lasting access.", color = MaterialTheme.colorScheme.error)
        if (banner.image != null) {
            TextButton(
                onClick = { change(banner.copy(image = null)) },
            ) { Text("Remove image") }
        }
    }
    TextButton(onClick = { change(null) }) { Text("Reset banner") }
}

internal object SectionDesigns {
    val styles = ProductionRecipes.sections.associate { it.second to it.third }
}
