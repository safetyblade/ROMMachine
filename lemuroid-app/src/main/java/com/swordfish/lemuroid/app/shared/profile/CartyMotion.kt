package com.swordfish.lemuroid.app.shared.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.shelf.Adjustment
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartEvent
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalStudioClock

// -1 reads a pre-CUSTOM-11 design override. Zero explicitly follows the collection.
internal data class CartyMotion(
    val personality: Int = -1,
    val speed: Int = 100,
    val intensity: Int = 100,
    val parts: Int = 63,
    val reactions: Int = 511,
    val extra: Int = 3,
) {
    init {
        require(
            personality in -1..17 && speed in 25..175 && intensity in 0..125 && parts in 0..63 &&
                reactions in 0..511 && extra in 0..3,
        )
    }

    fun active(bit: Int) = parts and (1 shl bit) != 0

    fun permits(event: CartEvent) =
        active(2) &&
            when (event) {
                CartEvent.LAUNCH -> extra and 1 != 0
                CartEvent.APPLIED -> extra and 2 != 0
                CartEvent.DEMO -> false
                else -> reactions and (1 shl event.ordinal) != 0
            }

    fun toggle(event: CartEvent) =
        when (event) {
            CartEvent.LAUNCH -> copy(extra = extra xor 1)
            CartEvent.APPLIED -> copy(extra = extra xor 2)
            CartEvent.DEMO -> this
            else -> copy(reactions = reactions xor (1 shl event.ordinal))
        }

    fun encode() =
        "$personality,$speed,$intensity,$parts" +
            (if (reactions == 511) "" else ",r$reactions") + (if (extra == 3) "" else ",x$extra")

    companion object {
        val names =
            listOf(
                "Collection", "Classic", "Playful", "Relaxed", "Arcade", "Robot", "Floating", "Still",
                "Confident", "Curious", "Mischievous", "Champion", "Explorer", "Dreamer", "Energetic", "Elegant",
                "Friendly", "Adventurous",
            )

        fun decode(s: String): CartyMotion {
            val extra = s.substringAfter(",x", "3").toInt()
            val v = s.substringBefore(",x").replace(",r", ",").split(',').map { it.toInt() }
            require(v.size in 4..5)
            return CartyMotion(v[0], v[1], v[2], v[3], v.getOrElse(4) { 511 }, extra).also { require(it.encode() == s) }
        }
    }
}

@Composable
internal fun CartyMotionEditor(
    identity: CartProfileIdentity,
    enabled: Boolean,
    update: (CartProfileIdentity) -> Unit,
) {
    val appearance = LocalShelfAppearance.current
    val clock = LocalStudioClock.current?.takeUnless { appearance.reducedMotion || appearance.highContrast }
    val motion = identity.motion
    val selected = motion.personality.takeIf { it >= 0 } ?: Adjustment.Character.read(LocalShelfAppearance.current)

    fun change(next: CartyMotion) {
        if (enabled) update(identity.copy(motion = next))
    }
    if (identity.icon != null) Text("Previewing your CARTY. Your illustrated icon stays selected.")
    Text("Personality · " + CartyMotion.names[selected])
    if (selected != 7) {
        TextButton(onClick = { clock?.signal(CartEvent.DEMO) }, enabled = clock != null && motion.intensity > 0) {
            Text("Demonstrate personality")
        }
    }
    Text("Collection follows your design. A personal choice follows this player.")
    val columns = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f) 1 else 2
    CartyMotion.names.indices.toList().chunked(columns).forEach { group ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            group.forEach { i ->
                FilterChip(
                    selected == i,
                    {
                        change(motion.copy(personality = i))
                        if (i != 7) clock?.signal(CartEvent.DEMO)
                    },
                    { Text(CartyMotion.names[i]) },
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                )
            }
        }
    }
    TextButton(onClick = { change(motion.copy(personality = 0)) }, enabled = enabled) { Text("Follow collection") }
    if (selected != 7) {
        Text("Speed · ${motion.speed}%")
        Slider(
            motion.speed.toFloat(),
            { change(motion.copy(speed = it.toInt())) },
            enabled = enabled,
            valueRange = 25f..175f,
        )
        TextButton(onClick = { change(motion.copy(speed = 100)) }, enabled = enabled) { Text("Reset speed") }
        Text("Movement · ${motion.intensity}%")
        Slider(motion.intensity.toFloat(), {
            change(motion.copy(intensity = it.toInt()))
        }, enabled = enabled, valueRange = 0f..125f)
        TextButton(onClick = { change(motion.copy(intensity = 100)) }, enabled = enabled) { Text("Reset movement") }
        listOf("Idle poses", "Eyes and expressions", "Reactions", "Accessories", "Background", "Highlights")
            .forEachIndexed { i, title ->
                val active = motion.active(i)
                FilterChip(
                    active,
                    { change(motion.copy(parts = motion.parts xor (1 shl i))) },
                    { Text("$title · " + if (active)"On" else "Off") },
                    enabled = enabled,
                )
            }
    }
    if (selected != 7 && motion.active(2)) {
        Text("Contextual reactions")
        CartEvent.entries.filter { it != CartEvent.DEMO }.forEach { event ->
            Row(Modifier.fillMaxWidth()) {
                FilterChip(motion.permits(event), {
                    change(motion.toggle(event))
                }, { Text(event.label) }, modifier = Modifier.weight(1f), enabled = enabled)
                TextButton(
                    onClick = { clock?.signal(event) },
                    enabled = clock != null && motion.permits(event),
                ) { Text("Preview") }
            }
        }
    }
    TextButton(onClick = { change(CartyMotion(0)) }, enabled = enabled) { Text("Reset character motion") }
}
