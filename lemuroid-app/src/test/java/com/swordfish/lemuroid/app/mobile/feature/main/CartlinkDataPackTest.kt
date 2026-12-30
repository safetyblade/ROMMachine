package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkDataPackTest {
    @Test fun helpExampleIsImportable() {
        val json = com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreCatalog.creatorExample
        assertEquals(
            "Roll and time",
            CartlinkPackStore.parse(
                com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreCatalog.panelExample,
            ).records.single().title,
        )
        assertEquals("Opening", CartlinkPackStore.parse(json).records.single().title)
    }

    private val example =
        """
        {"schemaVersion":1,"type":"data","id":"pack-test-example","name":"Example","version":"1",
        "games":["Example Game"],"license":"CC0","records":[
        {"id":"first","category":"Moves","title":"Sample","body":"Original example",
        "attributes":[{"k":"Goal","v":"Practice"}]}]}
        """.trimIndent()

    @Test
    fun parseAndValidatePack() {
        val pack = CartlinkPackStore.parse(example)
        assertEquals("pack-test-example", pack.id)
        assertEquals("Sample", pack.records.single().title)
        assertEquals("Practice", pack.records.single().attributes.single().second)
        assertTrue(!pack.spec().juniorAllowed)
    }

    @Test
    fun rejectReservedIdsWrongSchemaAndExcessRecords() {
        assertTrue(runCatching { CartlinkPackStore.parse(example.replace("pack-test-example", "pokedeck")) }.isFailure)
        assertTrue(
            runCatching {
                CartlinkPackStore.parse(example.replace("\"type\":\"data\"", "\"type\":\"web\""))
            }.isFailure,
        )
        assertTrue(
            runCatching {
                CartlinkPackStore.parse(example.replace("\"schemaVersion\":1", "\"schemaVersion\":2"))
            }.isFailure,
        )
        assertTrue(
            runCatching {
                CartlinkPackStore.readBounded(ByteArray(CartlinkPackStore.MAX_BYTES + 1).inputStream())
            }.isFailure,
        )
    }

    @Test
    fun installFindAndRemove() {
        val context = RuntimeEnvironment.getApplication()
        CartlinkPackStore.remove(context, "pack-test-example")
        try {
            val pack = CartlinkPackStore.install(context, example)
            assertTrue(CartlinkPackStore.isInstalled(context, pack.id))
            assertEquals(pack, CartlinkPackStore.find(context, pack.id))
            assertTrue(runCatching { CartlinkPackStore.install(context, example) }.isFailure)
        } finally {
            CartlinkPackStore.remove(context, "pack-test-example")
        }
        assertTrue(!CartlinkPackStore.isInstalled(context, "pack-test-example"))
    }
}
