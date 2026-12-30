package com.swordfish.lemuroid.app.shared.input

import android.view.Gravity
import android.view.View
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** Dialogs have their own decor, input dispatcher and measure pass, independent of activity padding. */
@Composable
internal fun MountedDialogWindow(explicit: android.view.Window? = null) {
    val view = LocalView.current
    val pad = AdaptiveControllers.owner ?: return
    val window =
        explicit ?: (
            generateSequence<View>(view) { it.parent as? View }
                .filterIsInstance<DialogWindowProvider>().firstOrNull()
        )?.window ?: return
    DisposableEffect(window, pad) {
        val release = adapt(window, pad)
        onDispose { release() }
    }
}

/** Non-Compose prompts, including native host confirmation and recovery dialogs. */
internal object NativeDialogs {
    private val dialogs = mutableMapOf<android.view.Window, () -> Unit>()

    fun watch(dialog: android.app.Dialog) {
        val window = dialog.window ?: return
        if (window in dialogs) return
        dialogs[window] = {}
        window.decorView.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit

                override fun onViewDetachedFromWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    dialogs.remove(window)?.invoke()
                }
            },
        )
        refresh(window)
    }

    fun refreshAll() = dialogs.keys.toList().forEach(::refresh)

    private fun refresh(window: android.view.Window) {
        dialogs[window]?.invoke()
        val pad = AdaptiveControllers.owner
        dialogs[window] = if (pad == null) ({}) else adapt(window, pad)
    }
}

private fun adapt(
    window: android.view.Window,
    pad: MountedPad,
): () -> Unit {
    val decor = window.decorView
    val original = window.callback
    val adapter = AdaptiveInput(original, null, decor)
    val height = window.attributes.height
    val gravity = window.attributes.gravity
    val offset = window.attributes.y
    window.callback = adapter

    fun fit() {
        if (pad.visible == 100) return
        val bounds = IntArray(2)
        decor.getLocationOnScreen(bounds)
        val available = decor.resources.displayMetrics.let { pad.boundary(it.heightPixels, it.ydpi) }
        val attrs = window.attributes
        val inset = decor.rootWindowInsets?.systemWindowInsetTop ?: 0
        val max = (available - maxOf(inset, bounds[1].coerceIn(0, available / 4))).coerceAtLeast(1)
        if (decor.height > max && attrs.height != max) window.setLayout(attrs.width, max)
    }
    val resize = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
    if (pad.visible < 100) {
        window.setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        decor.addOnLayoutChangeListener(resize)
        decor.post { if (window.callback === adapter) fit() }
    }
    return {
        decor.removeOnLayoutChangeListener(resize)
        adapter.release()
        if (window.callback === adapter) window.callback = original
        if (pad.visible < 100) {
            window.attributes =
                window.attributes.apply {
                    this.gravity = gravity
                    this.height = height
                    y = offset
                }
        }
    }
}

@Composable
internal fun Dialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest, properties) {
        MountedDialogWindow()
        content()
    }
}

@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = AlertDialogDefaults.containerColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    properties: DialogProperties = DialogProperties(),
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            MountedDialogWindow()
            confirmButton()
        },
        modifier = modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        containerColor = containerColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        properties = properties,
    )
}
