package com.swordfish.lemuroid.app.shared.profile

import java.io.File

// B2-09 Profile Manager: the registry store, following PlayerPresentationStore's
// established pattern in pure-JVM form — write to a temp file, keep the previous
// good file as .bak, then rename into place; reads try the main file first and
// fall back to .bak when the main file is missing or fails to decode. A corrupt
// registry is never partially trusted and never silently replaced: read()
// returns null and the caller decides (the lifecycle core refuses to invent
// profiles). Writes are serialized on a process lock like the presentation store.

class ProfileRegistryStore(
    private val file: File,
) {
    fun read(): ProfileRegistryState? {
        synchronized(processLock) {
            readFile(file)?.let { return it }
            return readFile(backupFile())
        }
    }

    /** Refuse stale reviews and backup-only recovery. Compare and commit under the registry lock. */
    internal fun replaceReviewed(
        expected: ProfileRegistryState,
        next: ProfileRegistryState,
    ): Boolean =
        synchronized(processLock) {
            if (readFile(file) != expected || ProfileRegistryCodec.decode(ProfileRegistryCodec.encode(next)) != next) {
                return@synchronized false
            }
            write(next)
            true
        }

    fun write(state: ProfileRegistryState) {
        synchronized(processLock) {
            val bytes = ProfileRegistryCodec.encode(state).toByteArray(Charsets.UTF_8)
            require(bytes.size <= MAX_BYTES) { "Profile registry exceeds size limit" }
            val directory = checkNotNull(file.parentFile) { "Registry file has no parent directory" }
            check(directory.mkdirs() || directory.isDirectory)
            if (file.exists()) file.copyTo(backupFile(), overwrite = true)
            val temp = File(directory, file.name + ".tmp")
            temp.writeBytes(bytes)
            check(temp.renameTo(file)) { "Could not commit profile registry" }
        }
    }

    private fun readFile(candidate: File): ProfileRegistryState? {
        if (!candidate.exists()) return null
        val bytes = runCatching { candidate.readBytes() }.getOrNull() ?: return null
        if (bytes.size > MAX_BYTES) return null
        return ProfileRegistryCodec.decode(bytes.toString(Charsets.UTF_8))
    }

    private fun backupFile(): File = File(file.path + ".bak")

    companion object {
        private const val MAX_BYTES = 1024 * 1024
        private val processLock = Any()
    }
}
