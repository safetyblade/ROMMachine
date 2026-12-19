package com.swordfish.lemuroid.app.shared.game.vita

/** Installed title binding; never infer native identity from a filename. */
object VitaLaunchContract {
    const val SYSTEM_ID = "vita"
    const val ENGINE_ID = "vita3k"
    const val ACTIVITY = "com.swordfish.lemuroid.app.vita.VitaRuntimeGateActivity"
    const val EXTRA_VERIFY_REMOVED = "cartdeck.vita.verify_removed"
    const val EXTRA_REPLACE = "cartdeck.vita.replace"
    const val EXTRA_TITLE_ID = "title_id"
    const val EXTRA_DISCOVER = "cartdeck.vita.discover"
    const val EXTRA_OPERATION = "cartdeck.vita.operation"
    const val EXTRA_RECEIPT = "cartdeck.vita.receipt"
    const val NEEDS_LICENSE = "cartdeck.vita.needs_license"
    const val FIRMWARE = "firmware"
    const val GAME = "game"
    const val LICENSE = "license"
    private const val PREFIX = "cartdeck-vita://title/"
    private val titleIdPattern = Regex("[A-Za-z0-9_-]{1,64}")

    /** Only native catalogue identifiers may be converted to a Shelf binding. */
    fun installedTitleUri(titleId: String): String? = titleId.takeIf(titleIdPattern::matches)?.let { PREFIX + it }

    fun titleId(
        systemId: String,
        fileUri: String,
    ): String? {
        if (systemId != SYSTEM_ID || !fileUri.startsWith(PREFIX)) return null
        return fileUri.removePrefix(PREFIX).takeIf(titleIdPattern::matches)
    }
}
