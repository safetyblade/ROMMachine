package com.swordfish.lemuroid.lib.storage

import android.net.Uri

data class BaseStorageFile(
    val name: String,
    val size: Long,
    val uri: Uri,
    val path: String? = null,
    /** Pre-parsed metadata for archive members scanned in one sequential archive pass. */
    val parsedStorageFile: StorageFile? = null,
) {
    val extension: String
        get() = name.substringAfterLast('.', "").lowercase(java.util.Locale.US)

    val extensionlessName: String
        get() = name.substringBeforeLast('.', "")
}
