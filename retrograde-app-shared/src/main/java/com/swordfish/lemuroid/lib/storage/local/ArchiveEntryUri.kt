package com.swordfish.lemuroid.lib.storage.local

import android.net.Uri

/**
 * Encodes an archive member in a URI fragment without changing the source archive identity.
 *
 * Fragments are not sent to the Storage Access Framework provider. They are an app-owned
 * discriminator so multiple members in one archive can have distinct, stable library identities.
 */
internal object ArchiveEntryUri {
    private const val FRAGMENT_PREFIX = "cartdeck-archive-entry:"

    fun withEntry(
        uri: Uri,
        entryName: String,
    ): Uri {
        require(isSafeLookup(entryName)) { "Unsafe archive member name" }
        return source(uri).buildUpon()
            .fragment(FRAGMENT_PREFIX + Uri.encode(entryName))
            .build()
    }

    fun entry(uri: Uri): String? {
        val fragment = uri.fragment ?: return null
        if (!fragment.startsWith(FRAGMENT_PREFIX)) return null
        val name = Uri.decode(fragment.removePrefix(FRAGMENT_PREFIX))
        require(isSafeLookup(name)) { "Unsafe archive member reference" }
        return name
    }

    fun source(uri: Uri): Uri =
        if (uri.fragment?.startsWith(FRAGMENT_PREFIX) == true) {
            uri.buildUpon().fragment(null).build()
        } else {
            uri
        }

    // A lookup key inside an archive only. Never use this as the cache filename.
    fun isSafeLookup(name: String): Boolean = name.length <= 1024 && name.split('/').all(::isSafeMemberName)

    fun isSafeMemberName(name: String): Boolean {
        if (name.isBlank() || name.length > 255) return false
        if (name == "." || name == "..") return false
        if (name.startsWith("/") || name.startsWith("\\") || name.contains('/') || name.contains('\\')) {
            return false
        }
        if (name.startsWith("~") || Regex("^[A-Za-z]:").containsMatchIn(name)) return false
        if (name.any { it.code < 0x20 || it.code == 0x7f }) return false
        return true
    }
}
