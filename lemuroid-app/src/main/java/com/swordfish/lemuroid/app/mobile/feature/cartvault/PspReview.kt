package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

internal fun pspFolder(
    resolver: ContentResolver,
    tree: Uri,
    sizeHint: (Long?) -> Unit,
    tick: () -> Unit,
) = sequence<Pair<String, Uri>> {
    val seen = mutableSetOf<String>()
    val root = DocumentsContract.getTreeDocumentId(tree)
    val doc = DocumentsContract.buildDocumentUriUsingTree(tree, root)
    val name =
        resolver.query(doc, arrayOf("_display_name"), null, null, null)?.use {
            if (it.moveToFirst())it.getString(0) else null
        }
    val queue = ArrayDeque<Pair<String, String>>()
    val parentName = root.substringAfter(':').substringBeforeLast('/', "").substringAfterLast('/').uppercase()
    val roots = setOf("PSP", "TEXTURES", "SAVEDATA", "CHEATS", "PSP_GAME", "GAME", "USRDIR", "SYSDIR")
    val prefix =
        when {
            name != null && name.uppercase() in roots -> "$name/"
            tree.authority == "com.android.externalstorage.documents" &&
                root.substringAfterLast('/') == name &&
                parentName in setOf("TEXTURES", "SAVEDATA", "GAME") -> "$parentName/$name/"
            else -> ""
        }
    queue.add(root to prefix)
    while (queue.isNotEmpty()) {
        val (id, parent) = queue.removeFirst()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
        requireNotNull(
            resolver.query(children, arrayOf("document_id", "_display_name", "mime_type", "_size"), null, null, null),
        ) { "Cannot list PSP folder. Restore access and select it again." }.use {
                cursor ->
            while (cursor.moveToNext()) {
                tick()
                val child = cursor.getString(0).orEmpty()
                require(
                    child.isNotBlank() && seen.add(child),
                ) { "Repeated or missing document. Select the original ZIP." }
                require(seen.size <= 50000) { "More than 50,000 items in the PSP folder." }
                val label = cursor.getString(1).orEmpty()
                require(
                    label.isNotBlank() &&
                        label !in listOf(".", "..") && '/' !in label && parent.length <= 768,
                ) { "Invalid or overly deep PSP folder. Select the game root directly." }
                if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    yield("$parent$label/" to DocumentsContract.buildDocumentUriUsingTree(tree, child))
                    queue.add(child to "$parent$label/")
                } else {
                    val column = cursor.getColumnIndex("_size")
                    sizeHint(
                        if (column >= 0 && !cursor.isNull(column)) cursor.getLong(column).takeIf { it >= 0 } else null,
                    )
                    yield("$parent$label" to DocumentsContract.buildDocumentUriUsingTree(tree, child))
                }
            }
        }
    }
}

@Composable
internal fun PspReview(
    plan: PspPlan,
    updating: Boolean,
    binary: Boolean,
    enabled: Boolean,
    onChange: (PspPlan) -> Unit,
) {
    var details by remember(plan.parts) { mutableStateOf(false) }
    Text(
        "PPSSPP — Recommended · ${plan.disc.id} · ${plan.disc.version ?: "Revision unknown"}",
        style = MaterialTheme.typography.titleMedium,
    )
    Text(plan.inspection.method.label, style = MaterialTheme.typography.titleSmall)
    if (plan.inspection.input > 0) {
        val size = (plan.inspection.input + MB - 1) / MB
        val expanded = (plan.inspection.staged + MB - 1) / MB
        Text("Selected · $size MiB   Unpacked · $expanded MiB")
    }
    if (plan.inspection.method != DiscMethod.DIRECTORY) {
        plan.image?.let {
            Text("Prepared game · ${(it.bytes + MB - 1) / MB} MiB")
        }
    }
    if (plan.inventory == null) {
        Text("DLC adds game content. Textures change images. Check roster changes in the game.")
        if (plan.availableSaves.isEmpty()) Text("No bundled save found.")
        val saves = plan.availableSaves
        val selected = if (plan.includeSave) saves.count { it in plan.enabled } else 0
        val counts = plan.resources.groupingBy { it.path.substringBefore('/') }.eachCount()
        val textures = counts["TEXTURES"] ?: 0
        Text("Save folders $selected/${saves.size} · Textures $textures · Cheats ${counts["Cheats"] ?: 0}")
        if (selected > 0) {
            Text(
                "Included rosters, unlocks and configuration install on empty Memory Sticks only.",
            )
        }
        if (plan.needsSaveChoice) Text("Choose one variant per save slot below, or select Fresh progress.")
        if (saves.isNotEmpty() && selected < saves.size && plan.saveChoices.isEmpty()) {
            if (selected == 0) Text("Bundled saves are off. Some mods need them for the full roster.")
            TextButton(enabled = enabled, onClick = { onChange(plan.useBundledSaves()) }) {
                Text(if (saves.size == 1) "Use included save" else "Use all ${saves.size} included saves")
            }
        }
    }
    if (plan.selectedAliases.isNotEmpty()) {
        Text("Custom saves · folder and internal name differ")
        for ((group, declared) in plan.selectedAliases) {
            Text("${group.substringAfter('/')} · inside save: $declared")
        }
        Text("Keep the mod’s folder names and original files. Only the game can confirm it loads these saves.")
        TextButton(enabled = enabled, onClick = {
            onChange(plan.copy(namesApproved = !plan.namesApproved, replaceApproved = false))
        }) {
            Text(if (plan.namesApproved) "✓ Keep supplied folder names" else "Keep supplied folder names")
        }
    }
    if (plan.parts.any { it.path.startsWith("Cheats/") }) {
        Text("Cheats start off. Enable edition cheats in CARTPATCH after installation.")
    }
    if (plan.overlayCount > 0) {
        Text(
            "Checked ${plan.overlayCount} changes · ${plan.inspection.empty} empty files. Fixed sectors need an ISO.",
        )
    }
    if (plan.additions > 0) Text("Replaced ${plan.overlayCount - plan.additions} · Added ${plan.additions}")
    if (plan.assembledCount > 0) {
        val kind = if (plan.inspection.method == DiscMethod.DIRECTORY)"Extracted disc" else "Assembled disc"
        Text("$kind · ${plan.assembledCount} files verified. Only supplied files are included.")
        Text("For a partial mod, select the original ISO first. Fixed-sector mods need a prebuilt image.")
        TextButton(enabled = enabled, onClick = { onChange(plan.copy(completeConfirmed = !plan.completeConfirmed)) }) {
            Text(if (plan.completeConfirmed)"✓ Complete disc confirmed" else "Confirm this is a complete disc")
        }
    }
    Text("Choose the folders for this edition. A matching ID alone cannot verify a modified base.")
    if (plan.excluded.isNotEmpty()) Text("Other game or region · ${plan.excluded.size} folders excluded")
    if (plan.parts.any { it.variant != null }) {
        Text("DLC · ms0:/PSP/GAME/${plan.disc.id}/", style = MaterialTheme.typography.titleMedium)
        Text("Choose one overlapping version. Check the author’s instructions and licence.")
    }
    if (plan.inventory != null) {
        Text("Keep selected components. Deselect installed DLC to remove it. Saves, textures and the disc stay intact.")
    }
    plan.groups.forEach { (group, parts) ->
        if (plan.inventory != null && !parts.first().path.startsWith("GAME/")) return@forEach
        val conflicts = plan.conflicts(group)
        if (conflicts.isNotEmpty()) {
            Text("Shares a path or content slot with ${conflicts.joinToString()}. Selecting this replaces that choice.")
            Text("To keep both, create separate cartridges from your base game.")
        }
        val picked = group in plan.enabled && (plan.includeSave || !group.startsWith("SAVEDATA/"))
        val allowed = group !in plan.excluded || binary
        TextButton(enabled = enabled && allowed, onClick = {
            onChange(
                if (binary && group in plan.excluded) {
                    plan.copy(
                        enabled = if (picked)plan.enabled - group else plan.enabled + group,
                        includeSave = plan.includeSave || group.startsWith("SAVEDATA/"),
                        copyGroup = if (group.startsWith("SAVEDATA/")) "" else plan.copyGroup,
                        replaceApproved = false,
                    )
                } else {
                    plan.toggle(group)
                },
            )
        }) {
            Text(
                (
                    if (!allowed) {
                        "Excluded · "
                    } else if (picked) {
                        "✓ "
                    } else {
                        "+ "
                    }
                ) + group + " · " + parts.size + " files",
            )
        }
        if (parts.first().variant != null && allowed) {
            Text(
                if (parts.any {
                        it.targetId == null
                    }
                ) {
                    "Target unconfirmed · check before selecting"
                } else {
                    "Matching content ID"
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (plan.instructions.isNotEmpty()) {
        var show by remember(plan.instructions) { mutableStateOf(false) }
        TextButton(onClick = { show = !show }) { Text(if (show)"Hide instructions" else "Package instructions") }
        if (show) {
            plan.instructions.forEach { (folder, note) ->
                Text(folder, style = MaterialTheme.typography.labelLarge)
                Text(note, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (plan.mismatch.isNotEmpty()) {
        Text(
            if (binary) "Check texture IDs after patching." else "Choose the matching disc or deselect textures.",
            color = MaterialTheme.colorScheme.error,
        )
    }
    if (plan.inventory != null) {
        val removed = plan.removed
        if (removed.isNotEmpty()) Text("Remove · " + removed.joinToString())
        val added =
            plan.enabled.filter {
                !it.startsWith("Installed · ") && plan.groups.getValue(it).first().path.startsWith("GAME/")
            }
        if (added.isNotEmpty()) Text("Install · " + added.joinToString())
        if (removed.isNotEmpty() || added.isNotEmpty()) {
            TextButton(enabled = enabled, onClick = { onChange(plan.copy(replaceApproved = !plan.replaceApproved)) }) {
                Text(if (plan.replaceApproved)"✓ DLC changes approved" else "Confirm these DLC changes")
            }
        } else {
            Text("Choose a component to add, replace or remove.")
        }
        return
    }
    if (updating) {
        TextButton(enabled = enabled, onClick = { onChange(plan.copy(replaceApproved = !plan.replaceApproved)) }) {
            Text((if (plan.replaceApproved)"✓ " else "") + "Replace the existing resource set, including DLC")
        }
        Text("Replace resources. Included saves retry on an empty stick only. Use a new edition for other progress.")
    }
    if (!updating || plan.groups.keys.any { it.startsWith("SAVEDATA/") }) {
        Text("Starting progress", style = MaterialTheme.typography.titleMedium)
        TextButton(enabled = enabled, onClick = {
            onChange(plan.copy(includeSave = false, copyGroup = "", namesApproved = false, replaceApproved = false))
        }) { Text(if (!plan.includeSave && plan.copyGroup.isEmpty()) "✓ Fresh progress" else "Fresh progress") }
        if (plan.includeSave) Text("✓ Use selected save folders on an empty Memory Stick")
        if (!plan.includeSave && !updating) {
            OutlinedTextField(plan.copyGroup, {
                onChange(plan.copy(copyGroup = it.take(64)))
            }, enabled = enabled, singleLine = true, label = { Text("Optional existing save group ID") })
            Text(
                "Copy your own Modern group once. Retained progress takes priority.",
            )
        }
    }
    TextButton(onClick = { details = !details }) { Text(if (details)"Hide details" else "Installation details") }
    if (details) {
        Text("Textures · DLC · Saves\n${plan.ignored} files ignored · ${plan.bytes} selected bytes")
        if (plan.ignored > 0) {
            Text("Skipped files · ${plan.inspection.skippedBytes} bytes")
            plan.inspection.skipped.forEach { (reason, count) -> Text("$reason · $count") }
        }
        plan.resources.take(
            8,
        ).forEach { Text(it.path + " · " + it.hash.take(12), style = MaterialTheme.typography.bodySmall) }
    }
}
