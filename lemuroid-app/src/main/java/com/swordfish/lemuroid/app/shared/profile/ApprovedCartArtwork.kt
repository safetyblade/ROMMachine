package com.swordfish.lemuroid.app.shared.profile

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.swordfish.lemuroid.R
import kotlin.math.roundToInt

internal data class CartArtLayer(
    @DrawableRes val image: Int,
    val tint: Color? = null,
)

private val identityBitmaps =
    object : LruCache<Pair<Int, Int>, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(
            key: Pair<Int, Int>,
            value: ImageBitmap,
        ): Int = value.width * value.height * 4
    }

internal fun DrawScope.drawApprovedCartArtwork(
    resources: Resources,
    layers: List<CartArtLayer>,
): Boolean {
    if (layers.isEmpty()) return false
    val side = size.minDimension.roundToInt()
    if (side <= 0) return true
    val sample = Integer.highestOneBit((512 / side).coerceIn(2, 4))
    val images =
        layers.map { layer ->
            val key = layer.image to sample
            identityBitmaps.get(key) ?: run {
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                val bitmap = BitmapFactory.decodeResource(resources, layer.image, options) ?: return false
                bitmap.asImageBitmap().also { identityBitmaps.put(key, it) }
            }
        }
    val offset = IntOffset(((size.width - side) / 2).roundToInt(), ((size.height - side) / 2).roundToInt())
    val bounds = IntSize(side, side)
    for ((index, layer) in layers.withIndex()) {
        drawImage(
            image = images[index],
            dstOffset = offset,
            dstSize = bounds,
            colorFilter = layer.tint?.let { ColorFilter.tint(it) },
        )
    }
    return true
}

internal fun approvedCartLayers(identity: MiniatureCartIdentity): List<CartArtLayer> {
    // ASSET-11 Wheels/feet geometry remains under Architecture review.
    if (identity.accessory == CartAccessory.WHEELS) return emptyList()
    val shell = Color(identity.colours.shell)
    val accent = Color(identity.colours.accent)
    val accessory = approvedAccessoryLayers(identity.accessory, accent)
    return buildList {
        add(CartArtLayer(approvedBackground(identity.background)))
        if (identity.accessory == CartAccessory.CAPE || identity.accessory == CartAccessory.EXPLORER_PACK) {
            addAll(accessory)
        }
        add(CartArtLayer(R.drawable.cart_arms_outline_shared))
        add(CartArtLayer(R.drawable.cart_arms_tint_shared, accent))
        add(CartArtLayer(R.drawable.cart_arms_highlight_shared))
        add(CartArtLayer(R.drawable.cart_arms_hand_tint_shared, accent))
        add(CartArtLayer(R.drawable.cart_feet_shared))
        val body = approvedBody(identity.body)
        add(CartArtLayer(body.accent, accent))
        add(CartArtLayer(body.outline))
        add(CartArtLayer(body.shell, shell))
        add(CartArtLayer(body.finish))
        add(CartArtLayer(body.detail))
        add(CartArtLayer(R.drawable.cart_faceplate_shared))
        add(CartArtLayer(approvedEyes(identity.expression)))
        add(CartArtLayer(approvedMouth(identity.expression)))
        add(CartArtLayer(R.drawable.cart_cross_shared))
        add(CartArtLayer(R.drawable.cart_lens_shared))
        approvedDecal(identity.decal)?.let { add(CartArtLayer(it)) }
        if (identity.accessory != CartAccessory.CAPE && identity.accessory != CartAccessory.EXPLORER_PACK) {
            addAll(accessory)
        }
    }
}

private data class CartBodyLayers(
    val accent: Int,
    val outline: Int,
    val shell: Int,
    val finish: Int,
    val detail: Int,
)

private fun approvedBackground(background: CartBackground): Int =
    when (background) {
        CartBackground.MIDNIGHT -> R.drawable.cart_identity_bg_midnight
        CartBackground.AMETHYST -> R.drawable.cart_identity_bg_amethyst
        CartBackground.OCEAN -> R.drawable.cart_identity_bg_ocean
        CartBackground.SUNSET -> R.drawable.cart_identity_bg_sunset
    }

private fun approvedBody(body: CartBody): CartBodyLayers =
    when (body) {
        CartBody.POCKET ->
            CartBodyLayers(
                R.drawable.cart_shell_accent_tint_pocket,
                R.drawable.cart_shell_outline_pocket,
                R.drawable.cart_shell_base_tint_pocket,
                R.drawable.cart_shell_finish_pocket,
                R.drawable.cart_shell_detail_pocket,
            )
        CartBody.ARCADE ->
            CartBodyLayers(
                R.drawable.cart_shell_accent_tint_arcade,
                R.drawable.cart_shell_outline_arcade,
                R.drawable.cart_shell_base_tint_arcade,
                R.drawable.cart_shell_finish_arcade,
                R.drawable.cart_shell_detail_arcade,
            )
        CartBody.SHIELD ->
            CartBodyLayers(
                R.drawable.cart_shell_accent_tint_shield,
                R.drawable.cart_shell_outline_shield,
                R.drawable.cart_shell_base_tint_shield,
                R.drawable.cart_shell_finish_shield,
                R.drawable.cart_shell_detail_shield,
            )
        CartBody.SPEED ->
            CartBodyLayers(
                R.drawable.cart_shell_accent_tint_speed,
                R.drawable.cart_shell_outline_speed,
                R.drawable.cart_shell_base_tint_speed,
                R.drawable.cart_shell_finish_speed,
                R.drawable.cart_shell_detail_speed,
            )
        CartBody.BUDDY ->
            CartBodyLayers(
                R.drawable.cart_shell_accent_tint_buddy,
                R.drawable.cart_shell_outline_buddy,
                R.drawable.cart_shell_base_tint_buddy,
                R.drawable.cart_shell_finish_buddy,
                R.drawable.cart_shell_detail_buddy,
            )
    }

private fun approvedEyes(expression: CartExpression): Int =
    when (expression) {
        CartExpression.HAPPY -> R.drawable.cart_eyes_happy
        CartExpression.CALM -> R.drawable.cart_eyes_calm
        CartExpression.EXCITED -> R.drawable.cart_eyes_excited
        CartExpression.SLEEPY -> R.drawable.cart_eyes_sleepy
        CartExpression.BRAVE -> R.drawable.cart_eyes_brave
        CartExpression.CHEEKY -> R.drawable.cart_eyes_cheeky
        CartExpression.CURIOUS -> R.drawable.cart_eyes_curious
    }

private fun approvedMouth(expression: CartExpression): Int =
    when (expression) {
        CartExpression.HAPPY -> R.drawable.cart_mouth_smile
        CartExpression.CALM -> R.drawable.cart_mouth_neutral
        CartExpression.EXCITED -> R.drawable.cart_mouth_smile
        CartExpression.SLEEPY -> R.drawable.cart_mouth_dot
        CartExpression.BRAVE -> R.drawable.cart_mouth_neutral
        CartExpression.CHEEKY -> R.drawable.cart_mouth_smile
        CartExpression.CURIOUS -> R.drawable.cart_mouth_dot
    }

private fun approvedDecal(decal: CartDecal): Int? =
    when (decal) {
        CartDecal.NONE -> null
        CartDecal.STAR -> R.drawable.cart_decal_star
        CartDecal.ROCKET -> R.drawable.cart_decal_rocket
        CartDecal.DINO -> R.drawable.cart_decal_dino
        CartDecal.WAVE -> R.drawable.cart_decal_wave
        CartDecal.MOON -> R.drawable.cart_decal_moon
        CartDecal.HEART -> R.drawable.cart_decal_heart
        CartDecal.LIGHTNING -> R.drawable.cart_decal_lightning
        CartDecal.TREASURE -> R.drawable.cart_decal_treasure
        CartDecal.PAW -> R.drawable.cart_decal_paw
        CartDecal.RAINBOW -> R.drawable.cart_decal_rainbow
    }

private fun approvedAccessoryLayers(
    accessory: CartAccessory,
    accent: Color,
): List<CartArtLayer> =
    when (accessory) {
        CartAccessory.NONE -> emptyList()
        CartAccessory.CAPE ->
            listOf(
                CartArtLayer(R.drawable.cart_accessory_cape_base),
            )
        CartAccessory.EXPLORER_PACK ->
            listOf(
                CartArtLayer(R.drawable.cart_accessory_explorer_pack_base),
                CartArtLayer(R.drawable.cart_accessory_explorer_pack_accent_mask, accent),
                CartArtLayer(R.drawable.cart_accessory_explorer_pack_finish),
            )
        CartAccessory.HEADPHONES ->
            listOf(
                CartArtLayer(R.drawable.cart_accessory_headphones_base),
                CartArtLayer(R.drawable.cart_accessory_headphones_accent_mask, accent),
                CartArtLayer(R.drawable.cart_accessory_headphones_finish),
            )
        CartAccessory.ANTENNA ->
            listOf(
                CartArtLayer(R.drawable.cart_accessory_antenna_base),
            )
        CartAccessory.RIBBON ->
            listOf(
                CartArtLayer(R.drawable.cart_accessory_ribbon_base),
            )
        CartAccessory.WHEELS ->
            listOf(
                CartArtLayer(R.drawable.cart_accessory_wheels_base),
            )
    }

internal fun approvedIconLayers(
    icon: CartIllustratedIcon,
    colourway: CartColourway,
): List<CartArtLayer> {
    val shell = Color(colourway.shell)
    val glyph =
        when (icon) {
            CartIllustratedIcon.STAR ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_star_outline),
                    CartArtLayer(R.drawable.cart_icon_star_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_star_detail),
                )
            CartIllustratedIcon.ROCKET ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_rocket_outline),
                    CartArtLayer(R.drawable.cart_icon_rocket_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_rocket_detail),
                )
            CartIllustratedIcon.DINO ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_dino_outline),
                    CartArtLayer(R.drawable.cart_icon_dino_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_dino_detail),
                )
            CartIllustratedIcon.MOON ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_moon_outline),
                    CartArtLayer(R.drawable.cart_icon_moon_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_moon_detail),
                )
            CartIllustratedIcon.TREASURE ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_treasure_outline),
                    CartArtLayer(R.drawable.cart_icon_treasure_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_treasure_detail),
                )
            CartIllustratedIcon.PAW ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_paw_outline),
                    CartArtLayer(R.drawable.cart_icon_paw_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_paw_detail),
                )
            CartIllustratedIcon.RAINBOW ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_rainbow_art),
                )
            CartIllustratedIcon.WHALE ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_whale_outline),
                    CartArtLayer(R.drawable.cart_icon_whale_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_whale_detail),
                )
            CartIllustratedIcon.TURTLE ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_turtle_outline),
                    CartArtLayer(R.drawable.cart_icon_turtle_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_turtle_detail),
                )
            CartIllustratedIcon.CAT ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_cat_outline),
                    CartArtLayer(R.drawable.cart_icon_cat_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_cat_detail),
                )
            CartIllustratedIcon.CLOUD ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_cloud_outline),
                    CartArtLayer(R.drawable.cart_icon_cloud_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_cloud_detail),
                )
            CartIllustratedIcon.PUZZLE ->
                listOf(
                    CartArtLayer(R.drawable.cart_icon_puzzle_outline),
                    CartArtLayer(R.drawable.cart_icon_puzzle_shell_mask, shell),
                    CartArtLayer(R.drawable.cart_icon_puzzle_detail),
                )
        }
    return listOf(CartArtLayer(R.drawable.cart_icon_badge_shared)) + glyph
}
