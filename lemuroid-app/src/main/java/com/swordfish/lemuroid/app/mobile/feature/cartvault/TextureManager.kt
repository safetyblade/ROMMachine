package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.PspEdition
import com.swordfish.lemuroid.lib.saves.PspTexturePacks
import com.swordfish.lemuroid.lib.saves.safesave.PspSavedataAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

@Composable
internal fun TextureManager(
    game: Game,
    editions: Editions,
    busy: Boolean,
    refresh: Int,
    change: (suspend () -> Unit) -> Unit,
    isCurrent: suspend () -> Boolean,
) {
    val context = LocalContext.current
    val player = remember(game, refresh) { ProfileRuntimeResolver.activeIdentity(context) }
    var open by remember(game, player.profileId) { mutableStateOf(false) }
    OutlinedButton(enabled = !busy, onClick = {
        open = !open
    }) { Text(if (open)"Close Texture Add-ons" else "Manage Texture Add-ons") }
    if (!open)return
    var packs by remember(game, player.profileId) { mutableStateOf(emptyList<PspTexturePacks.Pack>()) }
    var pending by remember(game, player.profileId) { mutableStateOf<Pair<String, PspTexturePacks.Conflict>?>(null) }
    var remove by remember(game, player.profileId) { mutableStateOf<String?>(null) }
    var error by remember(game) { mutableStateOf(false) }
    val installation = editions.file(game).parentFile!!

    fun store(): PspTexturePacks {
        check(ProfileRuntimeResolver.activeIdentity(context).profileId == player.profileId)
        val owner =
            if (player is ProfileRuntimeResolver.ActiveIdentity.LegacyOwner) {
                File(
                    checkNotNull(context.getExternalFilesDir(null)),
                    "saves/engines/${PspSavedataAdapter.ENGINE_ID}",
                )
            } else {
                checkNotNull(
                    ProfileRuntimeResolver.storageForProfile(context, player.profileId, game, CoreID.PPSSPP_MODERN),
                ).nativeDirectory("save")
            }
        return PspTexturePacks(PspEdition.stick(context, game, owner), installation)
    }
    LaunchedEffect(game, refresh, player.profileId) {
        try {
            packs = withContext(Dispatchers.IO) { store().list() }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException)throw e
            error = true
        }
    }
    Text(
        "${player.displayName} · Packs start off. Launch fresh after changes. Recheck packs after repair.",
    )
    if (error) {
        Text("Cannot read this player's add-ons. Check storage and profile access.")
        return
    }

    fun edit(block: suspend (PspTexturePacks) -> Unit) {
        change {
            check(isCurrent())
            val store = store()
            block(store)
            packs = store.list()
        }
    }

    fun importPack(
        uri: Uri?,
        tree: Boolean,
    ) {
        if (uri == null)return
        edit { store ->
            val task = currentCoroutineContext()
            val resolver = context.contentResolver
            val doc =
                if (tree) {
                    DocumentsContract.buildDocumentUriUsingTree(
                        uri,
                        DocumentsContract.getTreeDocumentId(uri),
                    )
                } else {
                    uri
                }
            val name =
                resolver.query(doc, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst())it.getString(0) else null
                } ?: "Textures"
            val staging = Files.createTempDirectory(context.cacheDir.toPath(), "textures-").toFile().canonicalFile
            try {
                val pack = PspPackage(staging) { _, _ -> task.ensureActive() }
                pack.textureImport(
                    File(installation, "psp-receipt").bufferedReader().use {
                        check(it.readLine() == "PSP-1")
                        checkNotNull(it.readLine())
                    },
                )
                val entries = if (tree)pspFolder(resolver, uri, {}) { task.ensureActive() } else sequenceOf(name to uri)
                for ((path, item) in entries) {
                    task.ensureActive()
                    if (!path.endsWith("/"))checkNotNull(resolver.openInputStream(item)).use { pack.add(path, it) }
                }
                val groups = pack.textureGroups()
                val added = mutableListOf<String>()
                try {
                    for ((group, files) in groups) {
                        task.ensureActive()
                        val label = listOf(name, group).filter { it.isNotBlank() }.joinToString(" · ")
                        added += store.install(label, files)
                    }
                } catch (e: Exception) {
                    added.forEach { store.remove(it) }
                    throw e
                }
            } finally {
                staging.deleteRecursively()
            }
        }
    }
    val archive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { importPack(it, false) }
    val directory =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { importPack(it, true) }
    TextButton(enabled = !busy, onClick = { archive.launch(arrayOf("*/*")) }) { Text("Import ZIP or 7z") }
    TextButton(enabled = !busy, onClick = { directory.launch(null) }) { Text("Import texture folder") }
    for (pack in packs) {
        val id = pack.id
        Text(pack.label)
        TextButton(enabled = !busy, onClick = {
            edit { store ->
                pending = store.setEnabled(id, !pack.active)?.let { id to it }
            }
        }) { Text(if (pack.active) "Disable pack" else "Enable pack") }
        pending?.takeIf { it.first == id }?.second?.let { conflict ->
            Text(
                "${conflict.count} overlaps including ${conflict.example}. Give this pack priority until disabled?",
            )
            TextButton(enabled = !busy, onClick = {
                edit {
                        store ->
                    pending = store.setEnabled(id, true, conflict.token)?.let { id to it }
                }
            }) { Text("Use these replacements") }
            TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancel") }
        }
        TextButton(enabled = !busy, onClick = {
            if (remove == id) {
                edit {
                    it.remove(id)
                    remove = null
                }
            } else {
                remove = id
            }
        }) { Text(if (remove == id)"Confirm removal" else "Remove pack") }
        if (remove == id)TextButton(onClick = { remove = null }) { Text("Keep pack") }
    }
}
