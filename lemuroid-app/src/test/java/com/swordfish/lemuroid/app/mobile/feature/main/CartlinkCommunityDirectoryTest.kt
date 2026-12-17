package com.swordfish.lemuroid.app.mobile.feature.main

import android.app.Application
import com.swordfish.lemuroid.app.shared.profile.ManagedProfile
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryState
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryStore
import com.swordfish.lemuroid.lib.library.db.entity.Game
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
import java.io.File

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

    @Test
    fun actualProfileSwitchIsolatesPinsAndJuniorCannotAccessCommunityPacks() {
        val context = RuntimeEnvironment.getApplication()
        val registryFile = File(context.filesDir, "cartdeck/profile-registry.txt")
        val backupFile = File(registryFile.path + ".bak")
        val original = registryFile.takeIf { it.isFile }?.readBytes()
        val originalBackup = backupFile.takeIf { it.isFile }?.readBytes()
        val store = ProfileRegistryStore(registryFile)
        val manager = ManagedProfile("directory-manager", "Manager", ProfileKind.MANAGER)
        val standard = ManagedProfile("directory-standard", "Standard", ProfileKind.STANDARD)
        val junior = ManagedProfile("directory-junior", "Junior", ProfileKind.JUNIOR)
        val profiles = listOf(manager, standard, junior)
        val entry = CartlinkCommunityDirectory.parse(catalogue()).single()
        val game =
            Game(
                id = 1,
                fileName = "directory.gba",
                fileUri = "file:///roms/gba/directory.gba",
                title = "Directory",
                systemId = "gba",
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 1L,
                cartridgeId = "directory-isolation-fixture",
            )

        fun activate(profile: ManagedProfile) {
            store.write(ProfileRegistryState(profiles, profile.profileId))
        }

        fun assignAndBind(): CompanionState {
            CartlinkPreferencesStore.save(
                context,
                game,
                CartlinkCartridgePrefs().withAssignedCompanion(entry.id),
            )
            return CompanionState().also { it.bindWorkspace(context, game, settings(context, game).name) }
        }

        try {
            activate(manager)
            CartlinkPackStore.remove(context, entry.id)
            CartlinkCommunityDirectory.installReviewed(context, entry)
            val managerKey = settings(context, game).name
            val managerState = assignAndBind()
            managerState.reference = CartlinkReference(companionId = entry.id, title = "Manager pin", body = "A")

            activate(standard)
            val standardKey = settings(context, game).name
            assertTrue(managerKey != standardKey)
            assertNull(CartlinkPreferencesStore.activeCompanion(context, game))
            val standardState = assignAndBind()
            assertNull(standardState.reference)
            standardState.reference = CartlinkReference(companionId = entry.id, title = "Standard pin", body = "B")

            activate(junior)
            assertTrue(!CartlinkPackStore.allowed(context))
            assertNull(CartlinkRegistry.installedById(context, entry.id))
            assertTrue(CartlinkCommunityDirectory.load(context).isEmpty())
            assertTrue(runCatching { CartlinkCommunityDirectory.installReviewed(context, entry) }.isFailure)

            activate(manager)
            val restored = CompanionState()
            restored.bindWorkspace(context, game, managerKey)
            assertEquals("Manager pin", restored.reference?.title)
            assertEquals("1.0.0", CartlinkCommunityDirectory.installedVersion(context, entry))
        } finally {
            activate(manager)
            CartlinkPackStore.remove(context, entry.id)
            if (original == null) registryFile.delete() else registryFile.writeBytes(original)
            if (originalBackup == null) backupFile.delete() else backupFile.writeBytes(originalBackup)
        }
    }
}
