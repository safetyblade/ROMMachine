package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest

internal data class CartlinkDirectoryEntry(
    val id: String,
    val name: String,
    val version: String,
    val type: String,
    val publisher: String,
    val games: List<String>,
    val license: String,
    val sha256: String,
    val payload: String,
)

internal object CartlinkCommunityDirectory {
    private const val ASSET = "cartlink-community-catalogue.json"
    private const val MAX_CATALOGUE_BYTES = 16 * 1024 * 1024
    private val digestPattern = Regex("[a-f0-9]{64}")
    private val versionPattern = Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")

    internal fun digest(raw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    // The APK contains only build-time verified entries. Never accept arbitrary catalogue URLs/files.
    fun load(context: Context): List<CartlinkDirectoryEntry> {
        if (!CartlinkPackStore.allowed(context)) return emptyList()
        val raw =
            context.assets.open(ASSET).use { stream ->
                val bytes = stream.readNBytesBounded()
                bytes.toString(Charsets.UTF_8)
            }
        return parse(raw)
    }

    private fun java.io.InputStream.readNBytesBounded(): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= MAX_CATALOGUE_BYTES)
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    internal fun parse(raw: String): List<CartlinkDirectoryEntry> {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_CATALOGUE_BYTES)
        val root = JSONObject(raw)
        require(root.getInt("schemaVersion") == 1)
        val rows = root.getJSONArray("entries")
        require(rows.length() <= 1000)
        val entries =
            (0 until rows.length()).map { index ->
                val row = rows.getJSONObject(index)
                val payload = row.getString("payload")
                val hash = row.getString("sha256")
                require(digestPattern.matches(hash) && digest(payload) == hash)
                val type = row.getString("type")
                val publisher = row.getString("publisher")
                require(publisher.isNotBlank() && publisher.length <= 80 && publisher.none { it.isISOControl() })
                val entry =
                    when (type) {
                        "data" -> {
                            val pack = CartlinkPackStore.parse(payload)
                            CartlinkDirectoryEntry(
                                pack.id, pack.name, pack.version, type, publisher, pack.games,
                                pack.license, hash, payload,
                            )
                        }
                        "web" -> {
                            val web = CartlinkWebStore.parse(payload)
                            CartlinkDirectoryEntry(
                                web.id, web.name, web.version, type, publisher, web.games,
                                web.license, hash, payload,
                            )
                        }
                        else -> error("Unsupported plugin type")
                    }
                require(versionPattern.matches(entry.version))
                require(row.getString("id") == entry.id && row.getString("version") == entry.version)
                entry
            }
        require(entries.map { it.id }.distinct().size == entries.size)
        return entries
    }

    fun installedVersion(
        context: Context,
        entry: CartlinkDirectoryEntry,
    ): String? =
        when (entry.type) {
            "data" -> CartlinkPackStore.find(context, entry.id)?.version
            "web" -> CartlinkWebStore.find(context, entry.id)?.version
            else -> null
        }

    fun install(
        context: Context,
        id: String,
        version: String,
    ) {
        require(CartlinkPackStore.allowed(context)) { "Manager approval required." }
        val entry =
            load(context).singleOrNull { it.id == id && it.version == version }
                ?: error("Plugin is no longer in the reviewed catalogue.")
        installReviewed(context, entry)
    }

    internal fun installReviewed(
        context: Context,
        entry: CartlinkDirectoryEntry,
    ) {
        require(CartlinkPackStore.allowed(context)) { "Manager approval required." }
        require(digest(entry.payload) == entry.sha256)
        require(installedVersion(context, entry) == null) { "Remove the installed version before replacing it." }
        when (entry.type) {
            "data" -> {
                val pack = CartlinkPackStore.parse(entry.payload)
                require(pack.id == entry.id && pack.version == entry.version)
                CartlinkPackStore.install(context, entry.payload)
            }
            "web" -> {
                val manifest = CartlinkWebStore.parse(entry.payload)
                require(manifest.id == entry.id && manifest.version == entry.version)
                CartlinkWebStore.install(context, entry.payload)
            }
            else -> error("Unsupported plugin type")
        }
    }

    internal fun search(
        entries: List<CartlinkDirectoryEntry>,
        query: String,
    ): List<CartlinkDirectoryEntry> =
        entries.filter { entry ->
            val fields = listOf(entry.name, entry.id, entry.publisher, entry.type) + entry.games
            fields.any { it.contains(query.trim(), ignoreCase = true) }
        }
}

@Composable
internal fun CartlinkDirectoryPanel(
    authorise: suspend () -> Boolean,
    onInstalled: () -> Unit,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(emptyList<CartlinkDirectoryEntry>()) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<CartlinkDirectoryEntry?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf(emptyMap<String, String?>()) }
    LaunchedEffect(Unit) {
        try {
            val result =
                withContext(Dispatchers.IO) {
                    val catalogue = CartlinkCommunityDirectory.load(context)
                    val installedVersions =
                        catalogue.associate { entry ->
                            entry.id to CartlinkCommunityDirectory.installedVersion(context, entry)
                        }
                    catalogue to installedVersions
                }
            entries = result.first
            installed = result.second
        } catch (_: Exception) {
            message = "Reviewed catalogue could not be loaded."
        } finally {
            loaded = true
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Community directory", style = MaterialTheme.typography.titleLarge)
        Text("Reviewed releases included with this CARTDECK build. New catalogue releases require an app update.")
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it.take(100)
                selected = null
            },
            label = { Text("Search plugins, games or publishers") },
            singleLine = true,
            enabled = enabled && !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        val matches = remember(entries, query) { CartlinkCommunityDirectory.search(entries, query) }
        if (!loaded) Text("Loading reviewed catalogue…")
        if (loaded && matches.isEmpty() && message.isEmpty()) {
            Text(
                if (entries.isEmpty()) {
                    "No reviewed companions in this build. You can import a trusted pack instead."
                } else {
                    "No reviewed plugins match."
                },
            )
        }
        for (entry in matches.take(30)) {
            val current = installed[entry.id]
            OutlinedButton(
                enabled = enabled && !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = { selected = entry },
            ) {
                Text("${entry.name} · ${entry.version}" + if (current == null) "" else " · Installed $current")
            }
        }
        if (matches.size > 30) Text("Refine your search to see more results.")
        selected?.let { entry ->
            Text(entry.name, style = MaterialTheme.typography.titleMedium)
            Text("${entry.publisher} · ${entry.type} · ${entry.version}")
            Text("Games: ${entry.games.joinToString()}")
            Text("License: ${entry.license}")
            Text("Publisher verified at build time. Device and web runtime acceptance are not established.")
            if (entry.type == "web") Text("Third-party hosted code may change after review.")
            if (installed[entry.id] != null) {
                Text("Already installed. Remove the existing version explicitly before reinstalling.")
            } else {
                OutlinedButton(
                    enabled = enabled && !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                if (!authorise() || !CartlinkPackStore.allowed(context)) {
                                    message = "Manager approval required."
                                } else {
                                    withContext(Dispatchers.IO) {
                                        CartlinkCommunityDirectory.install(context, entry.id, entry.version)
                                    }
                                    installed = installed + (entry.id to entry.version)
                                    onInstalled()
                                    message = "${entry.name} installed. Assign it from the Game Menu."
                                }
                            } catch (_: Exception) {
                                message = "Plugin not installed. Refresh the management screen and review the entry."
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Approve and install reviewed plugin") }
            }
            OutlinedButton(enabled = !busy, onClick = { selected = null }) { Text("Close listing") }
        }
        if (message.isNotBlank()) Text(message)
    }
}
