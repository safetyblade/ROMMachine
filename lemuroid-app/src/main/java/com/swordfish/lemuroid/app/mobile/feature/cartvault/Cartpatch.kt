package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

private const val MB = 1048576L
private val formats =
    setOf(
        "gb",
        "gbc",
        "gba",
        "nes",
        "sfc",
        "smc",
        "z64",
        "v64",
        "n64",
        "nds",
        "md",
        "gen",
        "sms",
        "gg",
        "pce",
        "a26",
        "a78",
        "ngp",
        "ngc",
        "ws",
        "wsc",
        "gcm",
    )

private fun systems(ext: String) =
    GameSystem.all().filter {
        ext in formats && ext in it.supportedExtensions && NativeGameSystems.active(it.id.dbname)
    }

internal fun editionId(
    system: String,
    source: String,
    delta: String,
) = UUID.nameUUIDFromBytes("cartpatch/$system/$source/$delta".toByteArray()).toString()

internal fun checkRaw(file: File) {
    require(file.length() > 0)
    val header =
        file.inputStream().use { input ->
            val bytes = ByteArray(8)
            val length = input.read(bytes)
            String(bytes, 0, length, Charsets.ISO_8859_1)
        }
    val compressed = listOf("PK\u0003\u0004", "7z¼¯", "Rar!", "MComprHD", "CISO", "WBFS", "\u001f\u008b")
    require(compressed.none { header.startsWith(it) }) {
        "Select an uncompressed single-file game"
    }
}

private fun InputStream.digestTo(
    target: File?,
    tick: (Long) -> Unit,
): String {
    val hash = MessageDigest.getInstance("SHA-256")
    val data = ByteArray(128 * 1024)
    var total = 0L
    target?.outputStream().use { output ->
        while (true) {
            val n = read(data)
            if (n < 0) break
            total += n
            require(total <= 8192 * MB) { "File exceeds 8 GiB" }
            if (total % MB < n && target != null) {
                check(
                    target.parentFile!!.usableSpace > 65 * MB,
                ) { "Insufficient storage" }
            }
            hash.update(data, 0, n)
            output?.write(data, 0, n)
            tick(total)
        }
    }
    require(total > 0) { "Empty file" }
    return hash.digest().joinToString("") { "%02x".format(it) }
}

internal class Editions(context: Context, val db: RetrogradeDatabase) {
    val root = File(context.noBackupFilesDir, "cartpatch")
    private val dao = db.gameDao()

    fun file(game: Game): File {
        require(UUID.fromString(game.cartridgeId).toString() == game.cartridgeId)
        val ext = File(game.fileName).extension
        require(ext in formats && game.fileName == "edition-${game.cartridgeId}.$ext")
        return File(File(root, game.cartridgeId), game.fileName).also {
            require(Uri.fromFile(it).toString() == game.fileUri && it.canonicalFile == it.absoluteFile)
        }
    }

    fun owns(game: Game) = game.fileName.startsWith("edition-") && runCatching { file(game) }.isSuccess

    // An unregistered directory may be detached. Only reclaim work with our pending marker.
    suspend fun recover() {
        check(root.isDirectory || root.mkdirs())
        for (dir in root.listFiles().orEmpty()) {
            if (dir.canonicalFile != dir.absoluteFile) continue
            if (dir.name == "incoming") {
                check(dir.deleteRecursively())
                continue
            }
            val id = dir.name.removeSuffix(".old")
            if (runCatching { UUID.fromString(id).toString() }.getOrNull() != id) continue
            val row = dao.selectByCartridgeId(id)
            val pending = File(dir, "registering")
            if (row == null) {
                if (pending.isFile && pending.readText() == id) check(dir.deleteRecursively())
                continue
            }
            check(owns(row))
            if (pending.exists()) check(pending.delete())
            val live = File(root, id)
            if (dir != live) check(if (live.exists()) dir.deleteRecursively() else dir.renameTo(live))
        }
    }

    suspend fun publish(
        source: Uri,
        delta: Uri,
        ext: String,
        system: String,
        title: String,
        base: Game?,
        previous: Game?,
        open: (Uri) -> InputStream,
        report: (String) -> Unit,
    ): Game {
        require(title.isNotBlank() && systems(ext).any { it.id.dbname == system })
        val job = currentCoroutineContext()
        val work = File(root, "incoming")
        check(work.mkdir())
        var last = ""

        fun tick(
            label: String,
            n: Long,
        ) {
            job.ensureActive()
            val msg = "$label · ${n / MB} MiB"
            if (msg != last) {
                last = msg
                report(msg)
            }
        }
        try {
            val input = File(work, "base")
            val patch = File(work, "patch")
            check(work.usableSpace > 65 * MB) { "Insufficient staging storage" }
            val src = open(source).use { it.digestTo(input) { n -> tick("Reading original", n) } }
            checkRaw(input)
            val diff = open(delta).use { it.digestTo(patch) { n -> tick("Reading patch", n) } }
            val id = previous?.cartridgeId ?: editionId(system, src, diff)
            val name = "edition-$id.$ext"
            val live = File(root, id)
            val uri = Uri.fromFile(File(live, name)).toString()
            val game =
                previous ?: Game(
                    fileName = name,
                    fileUri = uri,
                    title = title.trim(),
                    systemId = system,
                    developer = base?.developer,
                    coverFrontUrl = base?.displayCoverUrl(),
                    lastIndexedAt = System.currentTimeMillis(),
                    cartridgeId = id,
                )
            check(file(game).name == name && game.systemId == system) { "Choose the original console and file type" }
            check(dao.selectByCartridgeId(id)?.id == previous?.id) { "Edition already installed or changed" }
            check(
                root.listFiles().orEmpty().none { dir ->
                    dir != live &&
                        File(dir, "receipt").let {
                            it.isFile &&
                                it.readLines().take(3) == listOf(system, src, diff)
                        }
                },
            ) { "This edition is already installed" }
            val out = File(work, name)
            PatchDecoder().decode(input, patch, out) { offset ->
                tick("Applying patch", offset)
                job.isActive
            }
            checkRaw(out)
            val digest = out.inputStream().use { it.digestTo(null) { n -> tick("Verifying output", n) } }
            require(digest != src) { "Patch made no changes" }
            check(input.delete() && patch.delete())
            File(work, "receipt").writeText(listOf(system, src, diff, digest).joinToString("\n"))
            if (previous == null) File(work, "registering").writeText(id)
            job.ensureActive()
            return withContext(NonCancellable) {
                val backup = File(root, "$id.old")
                if (live.exists()) check(previous != null && live.renameTo(backup))
                try {
                    check(work.renameTo(live))
                    if (previous == null) check(dao.insert(listOf(game)).single() > 0)
                } catch (e: Throwable) {
                    if (!work.exists()) live.renameTo(work)
                    if (backup.exists()) backup.renameTo(live)
                    throw e
                }
                File(live, "registering").delete()
                backup.deleteRecursively()
                checkNotNull(dao.selectByCartridgeId(id))
            }
        } finally {
            work.deleteRecursively()
        }
    }
}

@Composable
internal fun Cartpatch(
    games: List<Game>,
    database: RetrogradeDatabase?,
    enabled: Boolean,
    authorise: suspend() -> Boolean,
    play: (Game) -> Unit,
    view: (Game) -> Unit,
    shelf: () -> Unit,
) {
    val context = LocalContext.current
    Text("CARTPATCH", style = MaterialTheme.typography.titleLarge)
    if (database == null) {
        Text("Open the library to manage cartridges.")
        return
    }
    val editions = remember(database) { Editions(context, database) }
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var source by remember { mutableStateOf<Uri?>(null) }
    var delta by remember { mutableStateOf<Uri?>(null) }
    var ext by remember { mutableStateOf("") }
    var system by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var fmt by remember { mutableStateOf("") }
    var base by remember { mutableStateOf<Game?>(null) }
    var previous by remember { mutableStateOf<Game?>(null) }
    var result by remember { mutableStateOf<Game?>(null) }
    var creating by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Game?>(null) }

    fun open(uri: Uri) = requireNotNull(resolver.openInputStream(uri)) { "Select the file again" }

    fun operation(block: suspend () -> Unit) {
        if (job != null) return
        job =
            scope.launch {
                try {
                    check(authorise()) { "Installation was not authorised" }
                    withContext(Dispatchers.IO) {
                        check(
                            GameProcessLock.withIdleAccess(context) {
                                editions.recover()
                                block()
                            },
                        ) { "Close gameplay first" }
                    }
                } catch (e: Exception) {
                    status = if (!isActive) "Cancelled" else e.message ?: "Invalid or truncated patch"
                } finally {
                    job = null
                }
            }
    }
    LaunchedEffect(editions) {
        withContext(Dispatchers.IO) {
            runCatching {
                GameProcessLock.withIdleAccess(context) {
                    editions.recover()
                }
            }.onFailure { status = "Check managed storage before installing." }
        }
    }

    fun select(
        uri: Uri,
        label: String,
        game: Game?,
    ) {
        source = uri
        base = game
        ext = File(label).extension.lowercase()
        val choices = systems(ext)
        system = game?.systemId ?: choices.singleOrNull()?.id?.dbname.orEmpty()
        name = previous?.displayName() ?: (game?.displayName() ?: File(label).nameWithoutExtension) + " edition"
        status = if (choices.isEmpty()) "Choose a supported raw single-file game" else label
    }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                runCatching {
                    val label =
                        resolver.query(uri, arrayOf("_display_name"), null, null, null)?.use {
                            if (it.moveToFirst()) it.getString(0) else null
                        }
                    select(uri, requireNotNull(label), null)
                }.onFailure { status = "Cannot read this file" }
            }
        }
    val patch =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                delta = null
                job =
                    scope.launch {
                        try {
                            fmt =
                                withContext(Dispatchers.IO) {
                                    java.io.DataInputStream(open(uri)).use {
                                        when (it.readInt()) {
                                            0x55505331 -> "UPS · Forward CRC checks"
                                            0x42505331 -> "BPS · Source and output CRC checked during install"
                                            0x50415443 -> {
                                                require(it.readUnsignedByte() == 72)
                                                "IPS · Revision unverified"
                                            }
                                            0xd6c3c400.toInt() -> "Xdelta · Revision unverified"
                                            else -> error("Unsupported patch")
                                        }
                                    }
                                }
                            delta = uri
                        } catch (e: Exception) {
                            status = "Choose a raw Xdelta, IPS, UPS or BPS patch"
                        } finally {
                            job = null
                        }
                    }
            }
        }
    if (status.isNotBlank()) Text(status)
    if (job != null) {
        OutlinedButton(onClick = { job?.cancel() }) { Text("Cancel") }
        return
    }
    if (!enabled) {
        Text("Available after library refresh")
        return
    }
    result?.let { game ->
        Text(game.displayName(), style = MaterialTheme.typography.titleMedium)
        Button(onClick = { play(game) }) { Text("Play Now") }
        OutlinedButton(onClick = { view(game) }) { Text("View Cartridge") }
        OutlinedButton(onClick = shelf) { Text("Return to Shelf") }
        OutlinedButton(onClick = { result = null }) { Text("Manage editions") }
        return
    }

    fun start(old: Game?) {
        previous = old
        creating = true
        source = null
        delta = null
        status = ""
        remove = null
    }
    if (!creating) {
        Text("Offline editions · Originals and saves stay separate")
        Text("Xdelta / VCDIFF, IPS, BPS and forward UPS. No LZMA or FGK.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = { start(null) }) { Text("Create patched cartridge") }
        games.filter(editions::owns).forEach { game ->
            Column {
                Text(game.displayName(), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { view(game) }) { Text("View Cartridge") }
                OutlinedButton(onClick = {
                    operation {
                        val file = editions.file(game)
                        val expected = File(file.parentFile, "receipt").readLines().last()
                        val task = currentCoroutineContext()
                        check(
                            file.inputStream().use {
                                it.digestTo(null) { task.ensureActive() }
                            } == expected,
                        ) { "Checksum changed. Repair this edition." }
                        status = "Verified · SHA-256 $expected"
                    }
                }) { Text("Verify installation") }
                OutlinedButton(onClick = { start(game) }) { Text("Repair or update") }
                OutlinedButton(onClick = {
                    if (remove != game) {
                        remove = game
                    } else {
                        operation {
                            val dao = database.gameDao()
                            check(dao.selectById(game.id)?.fileUri == game.fileUri)
                            dao.delete(listOf(game))
                            check(editions.file(game).parentFile!!.deleteRecursively())
                            status = "Edition removed · Saves retained"
                        }
                    }
                }) { Text(if (remove == game) "Confirm removal · Keep saves" else "Remove edition") }
            }
        }
        return
    }
    Text(
        previous?.let {
            "Replace ${it.displayName()} · Keep identity and saves"
        } ?: "Create patched cartridge",
        style = MaterialTheme.typography.titleMedium,
    )
    Text("Use an uncompressed single-file game. No archives, encrypted images or disc sets.")
    OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Choose base file") }
    var query by remember { mutableStateOf("") }
    OutlinedTextField(query, { query = it }, label = { Text("Find an existing cartridge") })
    if (query.isNotBlank()) {
        games.filter {
            it.displayName().contains(query, true) &&
                File(it.fileName).extension.lowercase() in formats &&
                Uri.parse(it.fileUri).scheme in listOf("file", "content")
        }.take(12).forEach {
            OutlinedButton(onClick = { select(Uri.parse(it.fileUri), it.fileName, it) }) { Text(it.displayName()) }
        }
    }
    if (source != null) {
        systems(ext).forEach { option ->
            OutlinedButton(onClick = {
                system = option.id.dbname
            }) { Text((if (system == option.id.dbname)"✓ " else "") + context.getString(option.titleResId)) }
        }
        OutlinedButton(onClick = { patch.launch(arrayOf("*/*")) }) { Text("Choose patch") }
        if (delta != null) {
            Text(fmt)
            OutlinedTextField(name, { name = it }, enabled = previous == null, label = { Text("Cartridge name") })
            Text("Managed storage · .$ext · ${context.noBackupFilesDir.usableSpace / MB} MiB available")
            Button(enabled = name.isNotBlank() && system.isNotBlank(), onClick = {
                operation {
                    result =
                        editions.publish(
                            source!!,
                            delta!!,
                            ext,
                            system,
                            name,
                            base,
                            previous,
                            ::open,
                        ) { status = it }
                    status = "Installation successful"
                    creating = false
                }
            }) { Text(if (previous == null)"Apply and install" else "Replace edition") }
        }
    }
    OutlinedButton(onClick = { creating = false }) { Text("Cancel") }
}
