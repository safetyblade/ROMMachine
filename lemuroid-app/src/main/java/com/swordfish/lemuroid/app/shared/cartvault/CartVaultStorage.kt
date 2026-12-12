package com.swordfish.lemuroid.app.shared.cartvault

/**
 * PREP-03 foundation: shared CARTVAULT product-layer data models — persistent console
 * identity, virtual storage volumes (HDD / NAND / memory cards), installed content
 * (games, DLC, updates) and profile ownership isolation. Interfaces only at the storage
 * boundary: no native engine modification is required or implied.
 */

data class ConsoleIdentity(
    val consoleId: String,
    val persistentId: String,
    val displayName: String,
)

enum class VolumeKind { VIRTUAL_HDD, VIRTUAL_NAND, MEMORY_CARD }

data class StorageVolume(
    val volumeId: String,
    val consolePersistentId: String,
    val kind: VolumeKind,
    val capacityBytes: Long,
    val ownerProfileId: String,
)

enum class ContentKind { GAME, DLC, UPDATE }

data class InstalledContent(
    val contentId: String,
    val volumeId: String,
    val kind: ContentKind,
    val title: String,
    val sizeBytes: Long,
    val baseGameId: String?,
)

interface CartVaultStore {
    fun volumesForConsole(consolePersistentId: String): List<StorageVolume>

    fun contentOnVolume(volumeId: String): List<InstalledContent>

    fun putContent(content: InstalledContent): Boolean

    fun removeContent(contentId: String): Boolean
}

class InMemoryCartVaultStore(
    volumes: List<StorageVolume>,
) : CartVaultStore {
    private val volumes = volumes.associateBy { it.volumeId }
    private val content = mutableMapOf<String, InstalledContent>()

    override fun volumesForConsole(consolePersistentId: String): List<StorageVolume> =
        volumes.values.filter { it.consolePersistentId == consolePersistentId }.sortedBy { it.volumeId }

    override fun contentOnVolume(volumeId: String): List<InstalledContent> =
        content.values.filter { it.volumeId == volumeId }.sortedBy { it.contentId }

    override fun putContent(content: InstalledContent): Boolean {
        val volume = volumes[content.volumeId] ?: return false
        if (content.sizeBytes < 0) return false
        if (usedBytes(content.volumeId) + content.sizeBytes > volume.capacityBytes) return false
        if (content.kind != ContentKind.GAME && content.baseGameId == null) return false
        this.content[content.contentId] = content
        return true
    }

    override fun removeContent(contentId: String): Boolean = content.remove(contentId) != null

    fun usedBytes(volumeId: String): Long = contentOnVolume(volumeId).sumOf { it.sizeBytes }
}

/** Storage isolation: a profile may only touch volumes and content it owns. */
object CartVaultAccess {
    fun canAccessVolume(
        profileId: String,
        volume: StorageVolume,
    ): Boolean = volume.ownerProfileId == profileId

    fun canAccessContent(
        profileId: String,
        content: InstalledContent,
        store: CartVaultStore,
        volumes: List<StorageVolume>,
    ): Boolean {
        val volume = volumes.firstOrNull { it.volumeId == content.volumeId } ?: return false
        return canAccessVolume(profileId, volume) &&
            store.contentOnVolume(volume.volumeId).any {
                it.contentId == content.contentId
            }
    }
}
