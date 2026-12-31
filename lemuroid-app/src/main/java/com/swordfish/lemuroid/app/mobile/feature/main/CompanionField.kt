package com.swordfish.lemuroid.app.mobile.feature.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.swordfish.lemuroid.app.shared.input.AdaptiveControllers
import com.swordfish.lemuroid.app.shared.input.Dialog
import com.swordfish.lemuroid.app.shared.input.controllerFocusRing
import com.swordfish.lemuroid.app.shared.input.controllerNavigation

/** A system IME cannot be moved above the grip by resizing the app window. */
@Composable
internal fun CompanionField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    clipped: Boolean = AdaptiveControllers.clipped,
) {
    if (!clipped) {
        OutlinedTextField(
            value,
            onValueChange,
            modifier,
            label = label,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
        )
        return
    }
    var editing by remember { mutableStateOf(false) }
    val caption: @Composable () -> Unit = { if (label != null) label() else Text("Edit text") }
    Surface(
        onClick = { editing = true },
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp)) {
            caption()
            Text(value.ifEmpty { "Select to type" }, maxLines = if (singleLine)1 else 4)
        }
    }
    if (!editing)return
    Dialog(onDismissRequest = { editing = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var draft by remember { mutableStateOf(value) }
        var symbols by remember { mutableStateOf(keyboardOptions.keyboardType == KeyboardType.Number) }
        var caps by remember { mutableStateOf(false) }
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().controllerNavigation().verticalScroll(rememberScrollState()).padding(6.dp)) {
                caption()
                Text(draft.takeLast(90) + "▏", modifier = Modifier.padding(8.dp), maxLines = 3)
                val rows =
                    if (symbols) {
                        listOf("1234567890", "-.:/?!@#", "&+%'(),_")
                    } else {
                        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
                    }
                for (row in rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in row) {
                            val key = if (caps)c.uppercase() else c.toString()
                            Text(
                                key,
                                Modifier.weight(1f).heightIn(min = 48.dp).controllerFocusRing().clickable {
                                    if (draft.length < 4096)draft += key
                                }.padding(vertical = 12.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    TextButton({ symbols = !symbols }) { Text(if (symbols)"ABC" else "123") }
                    TextButton({ caps = !caps }) { Text(if (caps)"abc" else "ABC") }
                    TextButton({ if (draft.length < 4096)draft += " " }, Modifier.weight(1f)) { Text("Space") }
                    TextButton({
                        if (draft.isNotEmpty()) {
                            val end = Character.offsetByCodePoints(draft, draft.length, -1)
                            draft = draft.substring(0, end)
                        }
                    }) { Text("Delete") }
                }
                Row {
                    TextButton({ editing = false }) { Text("Cancel") }
                    TextButton({ draft = "" }) { Text("Clear") }
                    TextButton({
                        onValueChange(draft)
                        editing = false
                    }) { Text("Done") }
                }
            }
        }
    }
}
