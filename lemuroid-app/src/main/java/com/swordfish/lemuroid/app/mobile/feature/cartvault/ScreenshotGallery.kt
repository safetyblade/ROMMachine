package com.swordfish.lemuroid.app.mobile.feature.cartvault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.swordfish.lemuroid.app.shared.cartvault.ScreenshotLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ScreenshotGallery(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var shots by remember { mutableStateOf<List<ScreenshotLibrary.Shot>?>(null) }
    var selected by remember { mutableStateOf<ScreenshotLibrary.Shot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                val result = withContext(Dispatchers.IO) { runCatching { ScreenshotLibrary.active(context).shots() } }
                shots = result.getOrNull()
                if (result.isFailure) error = "Could not load screenshots."
                awaitCancellation()
            } finally {
                selected = null
                shots = null
                error = null
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("‹ Back to CARTVAULT") }
        Text("Screenshots", style = MaterialTheme.typography.titleLarge)
        val images = shots
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            images == null && error == null -> Text("Loading screenshots…")
            images == null -> Unit
            images.isEmpty() -> Text("Choose Take screenshot in the Vita game menu to save your first picture.")
            else -> {
                val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(images, key = { it.file.name }) { shot ->
                        Card(onClick = { selected = shot }) {
                            AsyncImage(shot.file, shot.title, Modifier.fillMaxWidth().aspectRatio(960f / 544))
                            Column(Modifier.padding(10.dp)) {
                                Text(shot.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(date.format(Date(shot.takenAt)), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { shot ->
        var confirm by remember(shot) { mutableStateOf(false) }
        Dialog(onDismissRequest = { selected = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { selected = null }) { Text("Close") }
                    TextButton(onClick = { confirm = true }) { Text("Delete") }
                }
                AsyncImage(shot.file, shot.title, Modifier.fillMaxWidth().aspectRatio(960f / 544))
            }
        }
        if (confirm) {
            AlertDialog(
                onDismissRequest = { confirm = false },
                title = { Text("Delete screenshot?") },
                text = { Text("This picture of ${shot.title} will be permanently removed from CARTVAULT.") },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
                confirmButton = {
                    TextButton(onClick = {
                        confirm = false
                        selected = null
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) { ScreenshotLibrary.active(context).delete(shot) }
                            if (deleted) shots = shots?.minus(shot) else error = "Could not delete screenshot."
                        }
                    }) { Text("Delete") }
                },
            )
        }
    }
}
