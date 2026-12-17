package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CartlinkWebStoreTest {
    private val sample =
        """
        {"schemaVersion":1,"type":"web","id":"test-provider","name":"Test Provider",
        "version":"1.0","entryUrl":"https://example-provider.vercel.app/reference.html",
        "games":["Example Game"],"capabilities":["search","pin","reference"],"license":"CC0"}
        """.trimIndent()

    @Test
    fun validProviderUsesItsOwnOriginAndRequiresV2() {
        val manifest = CartlinkWebStore.parse(sample)
        val spec = manifest.spec()
        assertEquals("test-provider", spec.id)
        assertEquals("https://example-provider.vercel.app/", spec.trustedOrigin)
        assertEquals(manifest.entryUrl, spec.entryUrl)
        assertTrue(spec.externalWeb)
        assertFalse(spec.juniorAllowed)
        assertEquals(2, spec.protocolVersion)
        assertTrue(CartlinkRegistry.isPermittedResource(spec, Uri.parse(manifest.entryUrl), "GET", true))
        assertFalse(CartlinkRegistry.isPermittedResource(spec, Uri.parse("https://other.vercel.app/a"), "GET", false))
        assertFalse(CartlinkRegistry.isPermittedResource(spec, Uri.parse(manifest.entryUrl), "POST", false))
        assertFalse(CartlinkRegistry.isPermittedResource(spec, Uri.parse("file:///data/private"), "GET", false))
    }

    @Test
    fun manifestRejectsReservedIdsUnapprovedOriginsAndInvalidCapabilities() {
        assertTrue(runCatching { CartlinkWebStore.parse(sample.replace("test-provider", "pokedeck")) }.isFailure)
        assertTrue(runCatching { CartlinkWebStore.parse(sample.replace("test-provider", "pack-test")) }.isFailure)
        assertTrue(
            runCatching {
                CartlinkWebStore.parse(sample.replace("example-provider.vercel.app", "pokecartdex.vercel.app"))
            }.isFailure,
        )
        assertTrue(
            runCatching {
                CartlinkWebStore.parse(sample.replace("example-provider.vercel.app", "127.0.0.1"))
            }.isFailure,
        )
        assertTrue(
            runCatching {
                CartlinkWebStore.parse(
                    sample.replace("example-provider.vercel.app", "example-provider.vercel.app.evil.com"),
                )
            }.isFailure,
        )
        assertTrue(runCatching { CartlinkWebStore.parse(sample.replace("https://", "http://")) }.isFailure)
        assertTrue(
            runCatching {
                CartlinkWebStore.parse(sample.replace("reference.html", "../reference.html"))
            }.isFailure,
        )
        assertTrue(runCatching { CartlinkWebStore.parse(sample.replace("\"search\"", "\"unknown\"")) }.isFailure)
    }

    @Test
    fun installedPluginIsDiscoverableAndRemovalRevokesIt() {
        val context = RuntimeEnvironment.getApplication()
        CartlinkWebStore.remove(context, "test-provider")
        try {
            val manifest = CartlinkWebStore.install(context, sample)
            assertEquals(manifest, CartlinkWebStore.find(context, manifest.id))
            assertTrue(CartlinkRegistry.installedById(context, manifest.id)?.externalWeb == true)
            assertTrue(runCatching { CartlinkWebStore.install(context, sample) }.isFailure)
        } finally {
            CartlinkWebStore.remove(context, "test-provider")
        }
        assertNull(CartlinkRegistry.installedById(context, "test-provider"))
    }

    @Test
    fun externalCardsCannotTriggerNativeImageRequests() {
        val spec = CartlinkWebStore.parse(sample).spec()
        val raw =
            """{"v":2,"type":"reference","nonce":"n",""" +
                """"companionId":"test-provider","title":"A","body":"B",""" +
                """"imageUrl":"https://example-provider.vercel.app/a.png"}"""
        assertNull(CartlinkProtocol.parseMessage(raw, "n", spec, true))
    }
}
