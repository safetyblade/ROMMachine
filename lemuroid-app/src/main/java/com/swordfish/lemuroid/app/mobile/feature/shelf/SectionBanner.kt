package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType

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
    tab: Boolean = false,
    selected: Boolean = false,
) {
    if (banner == null || !banner.enabled) return
    val a = LocalShelfAppearance.current
    val effect =
        remember(a, banner.effect) {
            if (banner.effect == 0) {
                a
            } else {
                a.copy(
                    custom = a.custom + mapOf(Adjustment.Atmosphere.key to banner.effect.toLong()),
                )
            }
        }
    val color = accents[banner.accent]
    val scheme = MaterialTheme.colorScheme
    Box(
        (
            if (tab) {
                Modifier.widthIn(
                    min = if (banner.artId == null && banner.image == null)76.dp else 116.dp,
                    max = 220.dp,
                ).heightIn(
                    min = 32.dp,
                )
            } else {
                Modifier.fillMaxWidth().heightIn(
                    min = if (banner.compact)36.dp else 52.dp,
                )
            }
        ).clip(if (tab)MaterialTheme.shapes.small else androidx.compose.ui.graphics.RectangleShape)
            .then(
                if (highContrast || (tab && !selected)) {
                    Modifier
                } else {
                    Modifier.livingFinish(
                        effect,
                        false,
                        title.hashCode(),
                        1,
                    )
                },
            )
            .background(color ?: scheme.primaryContainer),
        contentAlignment = Alignment.CenterStart,
    ) {
        val art = Studio06.shelfArt[banner.artId]
        if (art != null && banner.image == null && !highContrast) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(art),
                null,
                Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterEnd,
            )
        } else if (banner.image != null && !highContrast) {
            AsyncImage(
                Uri.parse(banner.image),
                null,
                Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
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
        val hasImage = art != null || banner.image != null
        val tone = if (highContrast)scheme.surface else color ?: if (hasImage)Color.Black else scheme.primaryContainer
        val ink =
            if (highContrast) {
                scheme.onSurface
            } else if (hasImage || color != null) {
                Color.White
            } else {
                scheme.onPrimaryContainer
            }
        if (hasImage && !highContrast) {
            Box(
                Modifier.matchParentSize().background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        listOf(tone.copy(alpha = .88f), tone.copy(alpha = .12f)),
                    ),
                ),
            )
        }
        Text(
            "${banner.icon}  $title".trim(),
            modifier =
                Modifier.padding(
                    start = 5.dp,
                    end = if (hasImage && tab)32.dp else 5.dp,
                ).background(
                    tone.copy(alpha = if (highContrast)1f else .74f),
                    MaterialTheme.shapes.small,
                ).padding(horizontal = 6.dp, vertical = 2.dp),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style =
                ProductType(LocalShelfAppearance.current.lettering).let { if (tab) it.section else it.nameplate },
        )
        if (selected) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(scheme.primary))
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
    if (banner?.enabled == true) SectionBanner(title, banner, tab = true, selected = true)
    Text("Section Appearance", style = MaterialTheme.typography.titleMedium)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { change(ShelfBanner(icon = "", enabled = false)) }) { Text("Plain") }
        saved.forEachIndexed {
                index,
                style,
            ->
            TextButton(onClick = { change(style) }) { Text("Saved style ${index + 1}") }
        }
    }
    TextButton(onClick = { change((banner ?: ShelfBanner()).copy(enabled = banner?.enabled != true)) }) {
        Text(if (banner?.enabled == true) "Disable banner" else "Show banner")
    }
    val designs =
        cataloguePage("section designs", ProductionRecipes.sections, banner?.artId, { it.first }, { it.second })
    designs.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pair.forEach { (_, label, look) ->
                Surface(
                    onClick = {
                        change(look)
                    },
                    modifier =
                        Modifier.weight(
                            1f,
                        ).heightIn(
                            min = 48.dp,
                        ),
                    shape = MaterialTheme.shapes.small,
                    border =
                        if (banner == look) {
                            androidx.compose.foundation.BorderStroke(
                                2.dp,
                                MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            null
                        },
                ) {
                    SectionBanner(label, look, tab = false)
                }
            }
            if (pair.size == 1)Box(Modifier.weight(1f))
        }
    }
    if (banner == null) return
    if (banner.enabled) {
        var motion by remember { mutableStateOf(false) }
        TextButton(onClick = { motion = !motion }) {
            Text(
                "Nameplate motion · " +
                    if (banner.effect == 0)"Inherit" else Adjustment.Atmosphere.options[banner.effect],
            )
        }
        if (motion) {
            WorkshopTabs(
                Adjustment.Atmosphere.options.indices.toList(),
                banner.effect,
                { if (it == 0)"Inherit" else Adjustment.Atmosphere.options[it] },
            ) { change(banner.copy(effect = it)) }
        }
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
