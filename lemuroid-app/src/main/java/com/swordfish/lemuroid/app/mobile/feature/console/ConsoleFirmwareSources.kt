package com.swordfish.lemuroid.app.mobile.feature.console

/**
 * Verified legitimate firmware and system-file acquisition metadata.
 * CARTDECK never bundles or redistributes proprietary Sony firmware.
 */
internal object ConsoleFirmwareSources {
    data class SourceEntry(
        val id: String,
        val consoleName: String,
        val componentName: String,
        val expectedFilename: String,
        val sourceLabel: String,
        val officialUrl: String,
        val guidance: String,
        val validationNote: String,
    )

    val VITA_MAIN_FIRMWARE =
        SourceEntry(
            id = "vita_main_firmware",
            consoleName = "PlayStation Vita",
            componentName = "Main system software",
            expectedFilename = "PSVUPDAT.PUP",
            sourceLabel = "PlayStation Support — PS Vita system software",
            officialUrl = "https://www.playstation.com/en-us/support/hardware/psvita/system-software/",
            guidance =
                "Download the official PlayStation Vita system software update (PSVUPDAT.PUP) from " +
                    "PlayStation Support. This package supplies the core system firmware only; " +
                    "system fonts are installed separately.",
            validationNote =
                "CARTDECK checks the firmware file before installing and confirms that " +
                    "the main Vita system files are installed.",
        )

    val VITA_FONT_PACKAGE =
        SourceEntry(
            id = "vita_font_package",
            consoleName = "PlayStation Vita",
            componentName = "System font package",
            expectedFilename = "PSP2UPDAT.PUP",
            sourceLabel = "Vita3K Quickstart — Official PS Vita font package guide",
            officialUrl = "https://vita3k.org/quickstart.html",
            guidance =
                "The standard PlayStation Support firmware page only supplies PSVUPDAT.PUP. " +
                    "Obtain the separate official Sony PlayStation Vita font package (PSP2UPDAT.PUP) " +
                    "referenced in the Vita3K quickstart guide, then install it below.",
            validationNote =
                "CARTDECK checks the font package file before installing and confirms " +
                    "separately that Vita system fonts are ready.",
        )

    val PS3_SYSTEM_FIRMWARE =
        SourceEntry(
            id = "ps3_system_firmware",
            consoleName = "PlayStation 3",
            componentName = "PS3 system software",
            expectedFilename = "PS3UPDAT.PUP",
            sourceLabel = "PlayStation Support — PS3 system software",
            officialUrl = "https://www.playstation.com/en-us/support/hardware/ps3/system-software/",
            guidance =
                "Download the official PlayStation 3 system software update (PS3UPDAT.PUP) from " +
                    "PlayStation Support. One official PUP file works for both ARMSX3 and RPCS3 Libretro, " +
                    "while each engine keeps its own installed firmware and game storage.",
            validationNote =
                "CARTDECK checks the firmware file before installing and confirms required " +
                    "system files are ready after setup.",
        )

    val allSources: List<SourceEntry> =
        listOf(
            VITA_MAIN_FIRMWARE,
            VITA_FONT_PACKAGE,
            PS3_SYSTEM_FIRMWARE,
        )
}
