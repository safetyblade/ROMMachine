package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
private fun InkSwatch(
    label: String,
    ink: Color,
    action: () -> Unit,
) {
    OutlinedButton(onClick = action) {
        Box(Modifier.size(20.dp).background(ink, MaterialTheme.shapes.small))
        Text("$label · ${studioColourHex(ink)}", Modifier.padding(start = 8.dp))
    }
}

@Composable
internal fun DetailWorkshop(
    draft: ShelfAppearance,
    cartridge: Boolean,
    base: Map<String, Color>,
    pick: (String) -> Unit,
    reset: (String) -> Unit,
    match: (Map<String, Long>) -> Unit,
) {
    var expanded by remember(cartridge) { mutableStateOf(false) }
    val labels = detailLabels.filterKeys { (it == "cartDetailInk") == cartridge }
    val authored = draft.authoredDetails(cartridge)
    OutlinedButton(onClick = { expanded = !expanded }) { Text(if (expanded)"Close details" else "Details · colours") }
    if (!expanded)return
    val effective = draft.forHandheld()

    fun role(name: String) = effective.custom[name]?.let { Color(it.toInt()) } ?: base[name] ?: Color.Gray
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((name, title) in labels) {
            val key = padKeys[name] ?: name
            val ink = draft.detailInk(name)
            val sample = ink ?: role(if (cartridge)"cartSpine" else "accent")
            InkSwatch(title, sample) { pick(key) }
            if (name == "brandLettering" && ink != null && colorContrast(ink, role("secondary")) < 4.5f) {
                Text("Preview uses a higher contrast logo for readability.")
            }
            if (key in draft.custom) {
                TextButton(onClick = { reset(key) }) { Text("Inherit $title") }
            } else {
                Text(if (name in authored)"Collection colour" else "Inherited · swatch suggests a starting colour")
            }
        }
        if (authored.isNotEmpty()) {
            OutlinedButton(onClick = {
                match(authored.filterKeys { it in labels }.mapKeys { padKeys[it.key] ?: it.key })
            }) { Text("Match collection") }
        }
        TextButton(
            onClick = { labels.keys.forEach { reset(padKeys[it] ?: it) } },
        ) { Text("Reset all details in this group") }
    }
}

@Composable
internal fun NeonWorkshop(
    light: CartdeckLighting,
    update: (CartdeckLighting) -> Unit,
    preview: (StudioPreviewMode) -> Unit,
) {
    var selected by remember { mutableStateOf<String?>(null) }
    var picker by remember(selected) { mutableStateOf<String?>(null) }
    val accent = MaterialTheme.colorScheme.primary
    Text("Neon Studio", style = MaterialTheme.typography.titleMedium)
    Text("Intensity controls all lights. Each zone can follow the master colour and finish or use its own.")
    for ((id, label) in CartdeckLighting.availableZones) {
        if (id !in light.zones) continue
        val override = light.zoneOverrides[id]
        val z = override ?: ZoneLight(light.colour ?: studioLongColour(accent), light.baseline, light.finish)
        val rail = id == CartdeckLighting.SHELF_RAIL

        fun set(next: ZoneLight) = update(light.copy(zoneOverrides = light.zoneOverrides + (id to next)))
        OutlinedButton(onClick = {
            selected = if (selected == id)null else id
            preview(
                if (id in shelfZones) StudioPreviewMode.SHELF else StudioPreviewMode.HANDHELD,
            )
        }) {
            Box(Modifier.size(18.dp).background(Color(z.colour.toInt()), MaterialTheme.shapes.small))
            Text(
                "$label · ${light.zone(id).intensity}% · ${if (override == null)"Linked" else z.finish}",
                Modifier.padding(start = 6.dp),
            )
        }
        if (selected != id) continue
        InkSwatch("Colour", Color(z.colour.toInt())) { picker = "Colour" }
        WorkshopTabs(CartdeckLighting.finishes.keys.toList(), z.finish, { CartdeckLighting.finishes.getValue(it) }) {
            set(z.copy(finish = it))
        }
        Text("Zone intensity · ${z.intensity}%")
        Slider(
            value = z.intensity.toFloat(),
            onValueChange = { set(z.copy(intensity = it.toInt())) },
            valueRange = 0f..100f,
        )
        if (rail) {
            WorkshopTabs(listOf("uniform", "split", "alternating-rows"), z.layout, { it.replace('-', ' ') }) {
                set(
                    z.copy(
                        layout = it,
                        secondaryColour = if (it == "uniform")null else z.secondaryColour ?: 0xffffffffL,
                    ),
                )
            }
            z.secondaryColour?.let { other -> InkSwatch("Colour 2", Color(other.toInt())) { picker = "Colour 2" } }
        }
        if (override != null) {
            TextButton(onClick = { update(light.copy(zoneOverrides = light.zoneOverrides - id)) }) {
                Text("Use master settings")
            }
        }
        picker?.let { name ->
            val second = name == "Colour 2"
            StudioColourPickerDialog(
                role = "$label · $name",
                current = Color((if (second)z.secondaryColour ?: z.colour else z.colour).toInt()),
                defaults = listOf(StudioNamedColour("Accent", accent), StudioNamedColour("White", Color.White)),
                onChoose = {
                    val ink = studioLongColour(it)
                    set(if (second)z.copy(secondaryColour = ink) else z.copy(colour = ink))
                    picker = null
                },
                onDismiss = { picker = null },
            )
        }
    }
}
