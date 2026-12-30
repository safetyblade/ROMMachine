package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel
import com.swordfish.lemuroid.app.shared.cartvault.ScreenshotLibrary
import com.swordfish.lemuroid.app.shared.cartvault.captureTitle
import com.swordfish.lemuroid.app.shared.cartvault.hasPicture
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.Dialog
import com.swordfish.lemuroid.app.shared.input.DropdownMenu
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ScreenshotGallery(
    games: List<Game> = emptyList(),
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var shots by remember { mutableStateOf<List<ScreenshotLibrary.Shot>?>(null) }
    var selected by remember { mutableStateOf<ScreenshotLibrary.Shot?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var console by rememberSaveable { mutableStateOf<String?>(null) }
    var export by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
            val filename = export
            export = null
            if (uri != null && filename != null) {
                scope.launch {
                    val copied =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val file =
                                    ScreenshotLibrary.active(
                                        context,
                                    ).shots().single { it.file.name == filename }.file
                                file.inputStream().use { input ->
                                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                                        check(input.copyTo(output) == file.length())
                                    }
                                }
                            }.isSuccess
                        }
                    message = if (copied)"Screenshot exported." else "Export failed. Check storage and try again."
                }
            }
        }
    LaunchedEffect(lifecycle, games) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                val result =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val saved = ScreenshotLibrary.active(context).shots()
                            val old = saved.filter { it.console == null }.map { captureTitle(it.title) }.toSet()
                            if (old.isEmpty()) return@runCatching saved
                            val lookup =
                                games.flatMap { game ->
                                    listOf(game.fileName, game.title)
                                        .map { captureTitle(it) }.filter { it in old }.map { it to game }
                                }
                                    .groupBy({ it.first }, { it.second })
                            saved.map { shot ->
                                if (shot.console != null) return@map shot
                                val title = captureTitle(shot.title)
                                val game = lookup[title]?.distinctBy { it.cartridgeId }?.singleOrNull()
                                shot.copy(title = game?.customName ?: title, console = game?.systemId)
                            }
                        }
                    }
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
    val images = shots
    val filtered =
        remember(images, query, console) {
            images?.filter { (console == null || it.console == console) && it.title.contains(query.trim(), true) }
        }
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(166.dp),
        modifier = Modifier.fillMaxSize().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onBack) { Text("‹ Back to CARTVAULT") }
                    com.swordfish.lemuroid.app.mobile.feature.help.TopicHelp("screenshots_gallery", "Help")
                }
                if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 480) {
                    Text("Screenshots", style = MaterialTheme.typography.titleLarge)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                message?.let { Text(it) }
                when {
                    images == null && error == null -> Text("Loading screenshots…")
                    images == null -> Unit
                    images.isEmpty() -> Text("Tap Capture during play to save your first picture.")
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                query,
                                { query = it },
                                Modifier.weight(1f),
                                label = { Text("Find game") },
                                singleLine = true,
                            )
                            Box {
                                var show by remember { mutableStateOf(false) }
                                TextButton(
                                    onClick = { show = true },
                                ) { Text(console?.let(::cartridgeSystemLabel) ?: "All consoles") }
                                DropdownMenu(expanded = show, onDismissRequest = { show = false }) {
                                    DropdownMenuItem(text = { Text("All consoles") }, onClick = {
                                        console = null
                                        show = false
                                    })
                                    images.mapNotNull { it.console }.distinct().sorted().forEach { id ->
                                        DropdownMenuItem(text = { Text(cartridgeSystemLabel(id)) }, onClick = {
                                            console = id
                                            show = false
                                        })
                                    }
                                }
                            }
                        }
                        if (filtered.isNullOrEmpty()) {
                            TextButton(onClick = {
                                query = ""
                                console = null
                            }) {
                                Text("No matches · Clear filters")
                            }
                        }
                    }
                }
            }
        }
        items(filtered.orEmpty(), key = { it.file.name }) { shot ->
            Card(onClick = { selected = shot }) {
                ShotImage(shot, Modifier.fillMaxWidth().aspectRatio(1.6f), false)
                Column(Modifier.padding(8.dp)) {
                    Text(
                        shot.title,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        shot.console?.let(::cartridgeSystemLabel) ?: "Earlier capture",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(date.format(Date(shot.takenAt)), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
    selected?.let { shot ->
        var confirm by remember(shot) { mutableStateOf(false) }
        Dialog(onDismissRequest = { selected = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Card(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = { selected = null }) { Text("Close") }
                    TextButton(onClick = {
                        export = shot.file.name
                        save.launch("${shot.title}.png")
                    }) { Text("Export") }
                    TextButton(onClick = {
                        scope.launch {
                            runCatching {
                                val uri =
                                    withContext(Dispatchers.IO) {
                                        val expiry = System.currentTimeMillis() - 86400000L
                                        val dir = File(context.cacheDir, "shared-screenshots").apply { mkdirs() }
                                        dir.listFiles()?.filter { it.lastModified() < expiry }
                                            ?.forEach { it.delete() }
                                        val copy = shot.file.copyTo(File(dir, shot.file.name), overwrite = true)
                                        FileProvider.getUriForFile(context, "${context.packageName}.support", copy)
                                    }
                                val share =
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                context.startActivity(Intent.createChooser(share, "Share screenshot"))
                            }.onFailure {
                                message = "Unable to share this picture."
                                selected = null
                            }
                        }
                    }) { Text("Share") }
                    TextButton(onClick = { confirm = true }) { Text("Delete") }
                }
                ShotImage(shot, Modifier.weight(1f).fillMaxWidth(), true)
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
                            if (deleted) {
                                shots = shots?.filterNot { it.file == shot.file }
                            } else {
                                error = "Could not delete screenshot."
                            }
                        }
                    }) { Text("Delete") }
                },
            )
        }
    }
}

internal fun loadCapture(
    file: File,
    limit: Int,
): Bitmap? {
    require(limit > 0)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    if (longest !in 1..8192) return null
    val opts =
        BitmapFactory.Options().apply {
            inSampleSize = 1
            inPremultiplied = false
            while (longest / inSampleSize > limit) inSampleSize *= 2
        }
    val bitmap = BitmapFactory.decodeFile(file.path, opts) ?: return null
    bitmap.setHasAlpha(false)
    if (hasPicture(bitmap)) return bitmap
    bitmap.recycle()
    return null
}

@Composable
private fun ShotImage(
    shot: ScreenshotLibrary.Shot,
    modifier: Modifier,
    full: Boolean,
) {
    var original by remember(shot.file) { mutableStateOf(false) }
    val picture by produceState<Result<Pair<Bitmap, Bitmap?>?>?>(null, shot.file, full, shot.console) {
        value =
            withContext(Dispatchers.IO) {
                runCatching {
                    loadCapture(shot.file, if (full)2560 else 640)?.let { image ->
                        val legacy = '.' !in shot.file.nameWithoutExtension.substringAfter('_').substringBefore('_')
                        image to if (legacy) legacyFrame(image, shot.console) else null
                    }
                }
            }
    }
    Column(modifier.background(androidx.compose.ui.graphics.Color.Black)) {
        val pair = picture?.getOrNull()
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val bitmap = if (original) pair?.first else pair?.second ?: pair?.first
            when {
                picture == null -> CircularProgressIndicator(Modifier.size(24.dp))
                bitmap == null -> Text("Picture unavailable", color = androidx.compose.ui.graphics.Color.White)
                else ->
                    Image(
                        bitmap.asImageBitmap(),
                        shot.title,
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
            }
        }
        if (full && pair?.second != null) {
            androidx.compose.material3.FilledTonalButton(onClick = {
                original = !original
            }, modifier = Modifier.align(Alignment.End)) {
                Text(if (original) "Frame game" else "Show original")
            }
        }
    }
}

// Only a single, sharply bounded landscape picture surrounded by substantial black padding.
internal fun legacyFrame(
    image: Bitmap,
    console: String?,
): Bitmap? {
    val w = image.width
    val h = image.height
    if (h <= w || w < 80 || console in listOf("nds", "ds", "3ds", "n3ds", "wiiu")) return null
    val row = IntArray(w)
    val columns = IntArray(w)
    val rows = IntArray(h)
    for (y in 0 until h) {
        image.getPixels(row, 0, w, 0, y, w, 1)
        for (x in row.indices) {
            val color = row[x]
            if (color and 0x00f8f8f8 != 0) {
                columns[x]++
                rows[y]++
            }
        }
    }
    val top = rows.indexOfFirst { it > 0 }
    if (top < 0) return null
    val left = columns.indexOfFirst { it > 0 }
    val width = columns.indexOfLast { it > 0 } - left + 1
    val height = rows.indexOfLast { it > 0 } - top + 1
    val ratio = width.toFloat() / height
    if (height > h * 0.58f || width < w * 0.48f ||
        (kotlin.math.abs(ratio - 4f / 3) > 0.035f && kotlin.math.abs(ratio - 16f / 9) > 0.035f)
    ) {
        return null
    }

    fun solid(
        lines: IntArray,
        from: Int,
        count: Int,
        span: Int,
    ): Boolean =
        lines[from] > span / 3 && lines[from + count - 1] > span / 3 &&
            (from until from + count).all { lines[it] > span / 40 }
    if (!solid(rows, top, height, width) || !solid(columns, left, width, height)) return null
    return Bitmap.createBitmap(image, left, top, width, height)
}
