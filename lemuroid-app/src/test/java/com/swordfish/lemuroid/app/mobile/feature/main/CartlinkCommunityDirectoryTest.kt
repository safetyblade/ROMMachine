package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkCommunityDirectoryTest {
    private val raw =
        """
        {"schemaVersion":1,"type":"data","id":"pack-directory-fixture","name":"Original fixture",
        "version":"1.0.0","games":["Example Game"],"license":"CC0","records":[
        {"id":"first","category":"Moves","title":"Sample","body":"Original reference"}]}
        """.trimIndent()

    private fun catalogue(payload: String = raw): String {
        val row =
            JSONObject()
                .put("id", "pack-directory-fixture")
                .put("version", "1.0.0")
                .put("type", "data")
                .put("publisher", "Fixture publisher")
                .put("sha256", CartlinkCommunityDirectory.digest(raw))
                .put("payload", payload)
        return JSONObject().put("schemaVersion", 1).put("entries", JSONArray().put(row)).toString()
    }

    @Test
    fun reviewedPayloadMustMatchDigestAndNativeContract() {
        val entry = CartlinkCommunityDirectory.parse(catalogue()).single()
        assertEquals("Original fixture", entry.name)
        assertEquals(listOf(entry), CartlinkCommunityDirectory.search(listOf(entry), "example game"))
        assertTrue(CartlinkCommunityDirectory.search(listOf(entry), "different").isEmpty())
        assertTrue(runCatching { CartlinkCommunityDirectory.parse(catalogue(raw + " ")) }.isFailure)
    }

    @Test
    fun directoryInstallPersistsAndRejectsDuplicate() {
        val context = RuntimeEnvironment.getApplication()
        val entry = CartlinkCommunityDirectory.parse(catalogue()).single()
        CartlinkPackStore.remove(context, entry.id)
        try {
            assertNull(CartlinkCommunityDirectory.installedVersion(context, entry))
            CartlinkCommunityDirectory.installReviewed(context, entry)
            assertEquals("1.0.0", CartlinkCommunityDirectory.installedVersion(context, entry))
            assertEquals("Sample", CartlinkPackStore.find(context, entry.id)?.records?.single()?.title)
            assertTrue(runCatching { CartlinkCommunityDirectory.installReviewed(context, entry) }.isFailure)
        } finally {
            CartlinkPackStore.remove(context, entry.id)
        }
        assertNull(CartlinkCommunityDirectory.installedVersion(context, entry))
    }

    @Test
    fun packagedCatalogueLoadsAndUnlistedFixtureCannotInstallThroughPublicEntryPoint() {
        val context = RuntimeEnvironment.getApplication()
        val entries = CartlinkCommunityDirectory.load(context)
        assertTrue(entries.none { it.id == "pack-directory-fixture" })
        assertTrue(
            runCatching {
                CartlinkCommunityDirectory.install(context, "pack-directory-fixture", "1.0.0")
            }.isFailure,
        )
    }
}
