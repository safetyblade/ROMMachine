package com.swordfish.lemuroid.app.shared.support

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.product.canonicalPurpleGoldCreamPalette
import com.swordfish.lemuroid.app.mobile.feature.product.resolveSafeSavePalette
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.feature.shelf.shelfMaterials

internal data class SupportPalette(
    val backdrop: Int,
    val panel: Int,
    val accent: Int,
    val onAccent: Int,
    val secondaryAccent: Int,
    val text: Int,
    val muted: Int,
    val border: Int,
    val highlight: Int,
    val isLight: Boolean,
)

/**
 * Canonical CARTDECK surfaces for Support, native recovery, and setup screens.
 *
 * Resolves dynamically against the player's saved ShelfAppearance:
 * - Under default / SIGNATURE appearance: deep amethyst night, royal purple cards,
 *   antique gold accents, and warm cream text (zero legacy hot pink or electric turquoise).
 * - Under alternate saved themes (e.g. Light ivory): adapts automatically with readable contrast.
 */
internal object SupportDesign {
    private val defaultBrand = canonicalPurpleGoldCreamPalette()
    val backdropDefault: Int = defaultBrand.backdrop.toArgb()
    val panelDefault: Int = defaultBrand.surface.toArgb()
    val goldDefault: Int = defaultBrand.goldAccent.toArgb()
    val onGoldDefault: Int = defaultBrand.onGoldAccent.toArgb()
    val textDefault: Int = defaultBrand.creamInk.toArgb()
    val mutedDefault: Int = defaultBrand.mutedInk.toArgb()
    val borderDefault: Int = defaultBrand.border.toArgb()

    fun paletteFor(context: Context): SupportPalette {
        val appearance = ShelfStore.readSavedAppearance(context)
        val palette = resolveSafeSavePalette(appearance, shelfMaterials(appearance))
        val accentArgb = palette.goldAccent.toArgb()
        return SupportPalette(
            backdrop = palette.backdrop.toArgb(),
            panel = palette.surface.toArgb(),
            accent = accentArgb,
            onAccent = palette.onGoldAccent.toArgb(),
            secondaryAccent = palette.goldAccent.toArgb(),
            text = palette.creamInk.toArgb(),
            muted = palette.mutedInk.toArgb(),
            border = palette.border.toArgb(),
            highlight = (accentArgb and 0x00FFFFFF) or 0x55000000,
            isLight = palette.isLight,
        )
    }

    fun Context.dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    fun column(context: Context) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

    fun applyWindowBarContrast(activity: androidx.activity.ComponentActivity) {
        val p = paletteFor(activity)
        @Suppress("DEPRECATION")
        activity.window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        activity.window.navigationBarColor = android.graphics.Color.TRANSPARENT
        androidx.core.view.WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = p.isLight
            isAppearanceLightNavigationBars = p.isLight
        }
    }

    fun frame(
        context: Context,
        content: LinearLayout,
    ): View {
        val p = paletteFor(context)
        return ScrollView(context).apply {
            setBackgroundColor(p.backdrop)
            isFillViewport = true
            isFocusableInTouchMode = true
            clipToPadding = false
            val width = context.resources.displayMetrics.widthPixels
            val side = maxOf(context.dp(16), (width - context.dp(680)) / 2)
            setPadding(side, context.dp(16), side, context.dp(28))
            addView(content, ViewGroup.LayoutParams(-1, -2))
            protectSystemBars(this, includeKeyboard = true)
            requestFocus()
        }
    }

    fun protectSystemBars(
        view: View,
        includeKeyboard: Boolean = false,
    ) {
        val left = view.paddingLeft
        val top = view.paddingTop
        val right = view.paddingRight
        val bottom = view.paddingBottom
        val bars = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        val types = if (includeKeyboard) bars or WindowInsetsCompat.Type.ime() else bars
        ViewCompat.setOnApplyWindowInsetsListener(view) { target, insets ->
            val safe = insets.getInsets(types)
            target.setPadding(left + safe.left, top + safe.top, right + safe.right, bottom + safe.bottom)
            insets
        }
        if (view.isAttachedToWindow) {
            ViewCompat.requestApplyInsets(view)
        } else {
            view.addOnAttachStateChangeListener(
                object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        v.removeOnAttachStateChangeListener(this)
                        ViewCompat.requestApplyInsets(v)
                    }

                    override fun onViewDetachedFromWindow(v: View) = Unit
                },
            )
        }
    }

    fun LinearLayout.header(
        title: String,
        subtitle: String? = null,
    ) {
        val p = paletteFor(context)
        card().apply {
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.cartdeck_wordmark_native)
                    imageTintList = ColorStateList.valueOf(p.text)
                    scaleType = ImageView.ScaleType.FIT_START
                    contentDescription = "CARTDECK"
                },
                LinearLayout.LayoutParams(context.dp(160), context.dp(34)),
            )
            label(title, 26, p.accent, bold = true)
            subtitle?.let { label(it, 14, p.muted) }
        }
    }

    fun LinearLayout.card(): LinearLayout {
        val p = paletteFor(context)
        return column(context).also {
            it.background = shape(context, p.panel, p.border)
            it.setPadding(context.dp(16), context.dp(12), context.dp(16), context.dp(12))
            addView(it, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = context.dp(12) })
        }
    }

    fun LinearLayout.label(
        value: String,
        size: Int = 15,
        color: Int? = null,
        bold: Boolean = false,
    ): TextView {
        val p = paletteFor(context)
        return TextView(context).also {
            it.text = value
            it.textSize = size.toFloat()
            it.setTextColor(color ?: p.text)
            it.setTypeface(Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL))
            it.setPadding(0, context.dp(4), 0, context.dp(6))
            addView(it, LinearLayout.LayoutParams(-1, -2))
        }
    }

    fun LinearLayout.action(
        label: String,
        primary: Boolean = false,
        onClick: () -> Unit,
    ): Button =
        Button(context).also {
            it.text = label
            style(it, primary)
            it.setOnClickListener { onClick() }
            addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(5) })
        }

    fun style(
        button: Button,
        primary: Boolean = false,
    ) {
        val context = button.context
        val p = paletteFor(context)
        button.isAllCaps = false
        button.isFocusable = true
        button.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        button.minHeight = context.dp(48)
        button.setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(8))
        button.setTextColor(if (primary) p.onAccent else p.text)
        button.backgroundTintList = null
        val fill = if (primary) p.accent else p.panel
        button.background =
            StateListDrawable().apply {
                val focusedStroke = if (primary) p.text else p.accent
                addState(intArrayOf(android.R.attr.state_focused), shape(context, fill, focusedStroke, 3))
                addState(intArrayOf(android.R.attr.state_pressed), shape(context, fill, p.accent, 3))
                addState(intArrayOf(android.R.attr.state_selected), shape(context, p.panel, p.accent, 2))
                addState(intArrayOf(), shape(context, fill, if (primary) p.accent else p.border))
            }
    }

    fun input(field: EditText) {
        val context = field.context
        val p = paletteFor(context)
        field.background = shape(context, p.backdrop, p.border)
        field.setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
        field.setTextColor(p.text)
        field.setHintTextColor(p.muted)
        field.backgroundTintList = null
        field.highlightColor = p.highlight
    }

    fun style(dialog: AlertDialog) {
        val p = paletteFor(dialog.context)
        dialog.window?.setBackgroundDrawable(shape(dialog.context, p.backdrop, p.border))
        for (kind in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
            dialog.getButton(kind)?.let { style(it, kind == AlertDialog.BUTTON_POSITIVE) }
        }
        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(p.text)
        dialog.window?.decorView?.let { decor ->
            val id = dialog.context.resources.getIdentifier("alertTitle", "id", "android")
            if (id != 0) decor.findViewById<TextView>(id)?.setTextColor(p.accent)
        }
    }

    private fun shape(
        context: Context,
        fill: Int,
        edge: Int,
        stroke: Int = 1,
    ) = GradientDrawable().apply {
        color = ColorStateList.valueOf(fill)
        cornerRadius = context.dp(13).toFloat()
        setStroke(context.dp(stroke), edge)
    }
}
