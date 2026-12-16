package com.swordfish.lemuroid.app.shared.game.vita

import org.junit.Assert.assertEquals
import org.junit.Test

class VitaInstalledCatalogueTest {
    @Test
    fun retainsNativeIdentityAndSanitisesDisplayName() {
        val result =
            VitaInstalledCatalogue.validated(
                listOf(
                    VitaInstalledCatalogue.Title("PCSE00001", "  Game title  "),
                    VitaInstalledCatalogue.Title("PCSE00002", ""),
                ),
            )
        assertEquals(
            listOf(
                VitaInstalledCatalogue.Title("PCSE00001", "Game title"),
                VitaInstalledCatalogue.Title("PCSE00002", "PCSE00002"),
            ),
            result,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateNativeIds() {
        VitaInstalledCatalogue.validated(
            listOf(
                VitaInstalledCatalogue.Title("PCSE00001", "First"),
                VitaInstalledCatalogue.Title("PCSE00001", "Second"),
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidNativeIds() {
        VitaInstalledCatalogue.validated(listOf(VitaInstalledCatalogue.Title("../title", "Invalid")))
    }

    @Test
    fun acceptsAnEmptyCatalogue() {
        assertEquals(emptyList<VitaInstalledCatalogue.Title>(), VitaInstalledCatalogue.validated(emptyList()))
    }
}
