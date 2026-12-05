package com.swordfish.lemuroid.lib.saves.safesave

import android.content.Context
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.mods.ModArchive
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File

/**
 * Play! exposes folder-backed shared PS2 card slots, not a raw card image.
 * Import one explicit native save directory, never replace the whole shared bank.
 * Caller holds SaveStorageLease and has verified the legacy owner.
 */
object PlayFolderCards {
    const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024
    private val component = Regex("[A-Za-z0-9_ .!()+-]{1,32}")

    private fun validName(name: String): Boolean =
        component.matches(name) && name != "." && name != ".." && name == name.trim()

    private fun cardRoot(
        saves: File,
        slot: Int,
    ): File {
        require(slot in 0..1)
        val root = File(saves.canonicalFile, "native/ps2/Play Data Files/vfs/mc$slot")
        require(root == root.canonicalFile && root.isDirectory) {
            "Initialise this Play! memory card before importing"
        }
        return root
    }

    internal fun isPrivateCardPath(
        saves: File,
        file: File,
    ): Boolean =
        runCatching {
            val group = requireNotNull(file.parentFile)
            val card = requireNotNull(group.parentFile)
            val slot =
                when (card.name) {
                    "mc0" -> 0
                    "mc1" -> 1
                    else -> return@runCatching false
                }
            card == cardRoot(saves, slot) && group == group.canonicalFile &&
                file == file.canonicalFile && validName(group.name) && validName(file.name)
        }.getOrDefault(false)

    internal fun matchesReceipt(
        context: Context,
        receipt: BoundSaveRestore.NativeReceipt,
        files: List<File>,
    ): Boolean =
        runCatching {
            if (receipt.cartridgeId != null || receipt.systemRoot || files.isEmpty()) return@runCatching false
            val parts = receipt.relativePath.split('/')
            if (parts.size != 2 || !validName(parts[1])) return@runCatching false
            val slot = parts[0].toIntOrNull() ?: return@runCatching false
            val card = cardRoot(DirectoriesManager(context).getSavesDirectory(), slot)
            val group = File(card, parts[1])
            require(group == group.canonicalFile && group.isDirectory)
            val current = checkNotNull(group.listFiles())
            require(current.all { it.isFile && it == it.canonicalFile && validName(it.name) })
            current.toSet() == files.toSet()
        }.getOrDefault(false)

    /** ZIP contains the contents of one native Play! save group, not mc0/mc1 or a raw card dump. */
    fun importGroup(
        context: Context,
        archive: File,
        slot: Int,
        groupName: String,
    ): Int {
        require(validName(groupName)) { "Invalid native save directory name" }
        check(!BoundSaveRestore.recoveryPending(context))
        val inspector =
            ModArchive(
                ModArchive.Limits(
                    entries = 128,
                    compressedBytes = MAX_ARCHIVE_BYTES,
                    expandedBytes = MAX_ARCHIVE_BYTES,
                    ratio = 2000,
                ),
            )
        val entries = inspector.inspect(archive)
        require(entries.all { !it.directory && validName(it.path) }) {
            "ZIP must contain only the flat files of one native Play! save directory"
        }
        val staged = inspector.extract(archive, context.cacheDir.canonicalFile, ::validName)
        try {
            val icon = File(staged, "icon.sys")
            val validIcon =
                icon.isFile && icon.length() >= 4L &&
                    icon.inputStream().use {
                        val header = ByteArray(4)
                        it.read(header) == 4 && header.contentEquals("PS2D".toByteArray(Charsets.US_ASCII))
                    }
            require(validIcon) { "Native PS2 icon.sys signature is missing" }
            val card = cardRoot(DirectoriesManager(context).getSavesDirectory(), slot)
            val group = File(card, groupName)
            require(group == group.canonicalFile && (!group.exists() || group.isDirectory))
            val incomingNames = entries.map { it.path }.toSet()
            if (group.exists()) {
                val existing =
                    checkNotNull(group.listFiles()) { "Cannot inspect existing save group" }
                require(existing.all { it.isFile && it == it.canonicalFile && it.name in incomingNames }) {
                    "Existing group contains files absent from the archive; import refused to avoid mixing saves"
                }
            } else {
                check(group.mkdir()) { "Cannot create native save directory" }
            }
            val replacements =
                entries.map { entry ->
                    val source = File(staged, entry.path)
                    val destination = File(group, entry.path)
                    BoundSaveRestore.Replacement(
                        destination,
                        source,
                        CartSaveArchive.artifact(CartSaveArchive.Kind.MEMORY_CARD, source, entry.path, null),
                    )
                }
            BoundSaveRestore(context).restore(
                replacements,
                nativeReceipt =
                    BoundSaveRestore.NativeReceipt(
                        ownerId = PlayerProfile.LEGACY_OWNER_ID,
                        family = "PLAY",
                        relativePath = "$slot/$groupName",
                    ),
            )
            return replacements.size
        } finally {
            staged.deleteRecursively()
        }
    }
}
