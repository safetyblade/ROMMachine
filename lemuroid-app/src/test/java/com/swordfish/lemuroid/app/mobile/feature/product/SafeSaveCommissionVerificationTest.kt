package com.swordfish.lemuroid.app.mobile.feature.product

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.lib.library.SystemID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.safesave.BoundSaveRestore
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Stage 3B.03 (SafeSave visual compliance) + Stage 3B.04 (Universal Save Import & Final Fire GBA)
 * production UI and end-to-end persistence/rollback verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SafeSaveCommissionVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun finalFireGame(): Game =
        Game(
            id = 42,
            fileName = "final-fire.gba",
            fileUri = "file:///roms/gba/final-fire.gba",
            title = "Final Fire",
            systemId = SystemID.GBA.dbname,
            developer = "Intelligent Systems",
            coverFrontUrl = null,
            lastIndexedAt = 1_000L,
            cartridgeId = "11111111-1111-4111-8111-111111111142",
        )

    private fun sampleInventory(): List<SaveInventoryRow> =
        listOf(
            SaveInventoryRow(
                id = "11111111-1111-4111-8111-111111111142",
                title = "Final Fire",
                system = SystemID.GBA.dbname,
                gameSaves = 1,
                manualStates = 0,
                resumeStates = 1,
                cards = 0,
                summary = "1 battery save · 1 resume state",
            ),
            SaveInventoryRow(
                id = "22222222-2222-4222-8222-222222222201",
                title = "Ape Escape",
                system = SystemID.PSX.dbname,
                gameSaves = 0,
                manualStates = 2,
                resumeStates = 1,
                cards = 1,
                summary = "1 memory card · 2 manual states",
            ),
        )

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun safeSaveCentreRendersCanonicalPurpleGoldCreamWithZeroTurquoise() {
        val canonicalBackdrop = canonicalPurpleGoldCreamPalette().backdrop.toArgb()
        compose.setContent {
            CartridgeLibraryTheme(appearance = ShelfAppearance(curatedDesignId = CartdeckCuratedDesigns.SIGNATURE_ID)) {
                SafeSaveSurface(
                    playerName = "Jonathan (Manager)",
                    inventory = sampleInventory(),
                    onBackUp = {},
                    onRestore = {},
                    availableActions =
                        listOf(
                            ProductAction("Import native save", "Raw battery saves and supported PlayStation cards") {},
                            ProductAction(
                                "Native console storage",
                                "Import engine-native cards, title and PC savedata",
                            ) {},
                            ProductAction("Backup library", "Review recorded SafeSave snapshots and import history") {},
                        ),
                    onDetails = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("CARTDECK · SAFESAVE").assertIsDisplayed()
        compose.onNodeWithText("Save Centre").assertIsDisplayed()
        compose.onNodeWithText("Back Up Everything").assertIsDisplayed()
        compose.onNodeWithText("Restore Backup").assertIsDisplayed()

        val bitmap = capture("safesave-centre-purple-gold", expectedBackdrop = canonicalBackdrop)
        assertZeroElectricTurquoise(bitmap)
        bitmap.recycle()
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun safeSaveCentreDisplaysStructuredFinalFireImportReceipt() {
        val receipt =
            SaveImportReceipt(
                outcome = SaveImportOutcome.IMPORTED_SUCCESSFULLY,
                gameTitle = "Final Fire",
                consoleLabel = "Game Boy Advance",
                profileLabel = "Local Manager",
                saveType = "GBA battery save",
                existingProgressStatus = "Existing save backed up automatically before replacement.",
                verificationDetail =
                    "128 KB written to final-fire.srm and SHA-256 verified; recorded in Backup Library.",
                readyToLoadNote =
                    "File verified on device. Launch Final Fire to confirm the game loads this save.",
                nextActionNote = "Launch Final Fire from Shelf, or undo from Backup Library if needed.",
            )
        val canonicalBackdrop = canonicalPurpleGoldCreamPalette().backdrop.toArgb()
        compose.setContent {
            CartridgeLibraryTheme(appearance = ShelfAppearance(curatedDesignId = CartdeckCuratedDesigns.SIGNATURE_ID)) {
                SafeSaveSurface(
                    playerName = "Jonathan (Manager)",
                    inventory = sampleInventory(),
                    onBackUp = {},
                    onRestore = {},
                    availableActions =
                        listOf(
                            ProductAction("Import native save", "Raw battery saves and supported PlayStation cards") {},
                            ProductAction("Backup library", "Review recorded SafeSave snapshots and import history") {},
                        ),
                    onDetails = {},
                    latestReceipt = receipt,
                    onDismissReceipt = {},
                    onOpenLibrary = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Save imported successfully").assertIsDisplayed()
        compose.onNodeWithText("Final Fire").assertIsDisplayed()
        compose.onNodeWithText("Game Boy Advance").assertIsDisplayed()
        compose.onNodeWithText("File verified on device", substring = true).assertIsDisplayed()

        val bitmap = capture("safesave-centre-receipt-finalfire", expectedBackdrop = canonicalBackdrop)
        assertZeroElectricTurquoise(bitmap)
        bitmap.recycle()
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun safeSaveCentreRespectsSavedLightPlayerAppearance() {
        val lightAppearance = ShelfAppearance(curatedDesignId = CartdeckCuratedDesigns.LIGHT_ID)
        compose.setContent {
            CartridgeLibraryTheme(appearance = lightAppearance) {
                SafeSaveSurface(
                    playerName = "Jonathan (Manager)",
                    inventory = sampleInventory(),
                    onBackUp = {},
                    onRestore = {},
                    availableActions = emptyList(),
                    onDetails = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Save Centre").assertIsDisplayed()
        val bitmap = capture("safesave-centre-light-theme", expectedBackdrop = null)
        // Verify light theme actually renders a bright backdrop (not forced dark purple).
        val corner = bitmap.getPixel(0, 0)
        val luma = (Color.red(corner) * 299 + Color.green(corner) * 587 + Color.blue(corner) * 114) / 1000
        assertTrue("Expected bright backdrop for LIGHT_ID theme, got luma=$luma", luma > 180)
        assertZeroElectricTurquoise(bitmap)
        bitmap.recycle()
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun nativeStorageImportScreenRendersInCanonicalPurpleGoldCream() {
        val context = compose.activity.applicationContext
        val dirs = DirectoriesManager(context)
        val games = listOf(finalFireGame())
        val binding = CartridgeSaveBinding(dirs, installedGames = { games })
        val canonicalBackdrop = canonicalPurpleGoldCreamPalette().backdrop.toArgb()
        compose.setContent {
            CartridgeLibraryTheme(appearance = ShelfAppearance(curatedDesignId = CartdeckCuratedDesigns.SIGNATURE_ID)) {
                NativeStorageImportScreen(
                    games = games,
                    binding = binding,
                    modifier = Modifier.fillMaxSize(),
                    onBack = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("CARTDECK · NATIVE CONSOLE STORAGE").assertIsDisplayed()
        val bitmap = capture("safesave-native-storage", expectedBackdrop = canonicalBackdrop)
        assertZeroElectricTurquoise(bitmap)
        bitmap.recycle()
    }

    @Test
    fun finalFireGbaSaveImportInspectsCommitsBacksUpRollsBackAndRefusesInvalidFiles() =
        runBlocking {
            val context = compose.activity.applicationContext
            val dirs = DirectoriesManager(context)
            val finalFire = finalFireGame()
            val games = listOf(finalFire)
            val binding = CartridgeSaveBinding(dirs, installedGames = { games })
            val destination = NativeSaveTarget.GBA.destination(context, binding, finalFire)
            destination.delete()

            // 1. Inspect valid 128 KB Final Fire .sav (no existing save yet)
            val save128kBytes = ByteArray(128 * 1024) { ((it * 31) and 0xFF).toByte() }
            val save128kFile = File(context.cacheDir, "final-fire-slot1.sav").apply { writeBytes(save128kBytes) }
            val inspectFirst =
                inspectNativeCandidate(
                    context = context,
                    binding = binding,
                    game = finalFire,
                    uri = Uri.fromFile(save128kFile),
                    target = NativeSaveTarget.GBA,
                )
            assertTrue(
                "Expected valid 128 KB GBA save to pass inspection: ${inspectFirst.refusalReason}",
                inspectFirst.compatible,
            )
            assertEquals(128L * 1024L, inspectFirst.sourceBytes)
            assertEquals(null, inspectFirst.existingBytes)

            // 2. Commit valid 128 KB save -> verify bytes, SHA-256, history recorded
            val commitFirst =
                importNativeSave(
                    context = context,
                    binding = binding,
                    game = finalFire,
                    uri = Uri.fromFile(save128kFile),
                    approvedOwner = PlayerProfile.LEGACY_OWNER_ID,
                    target = NativeSaveTarget.GBA,
                )
            assertEquals(128L * 1024L, commitFirst.bytesWritten)
            assertFalse(commitFirst.replacedExisting)
            assertTrue(commitFirst.historyRecorded)
            assertTrue(destination.isFile)
            assertArrayEquals(save128kBytes, destination.readBytes())

            // 3. Invalid 123-byte file -> inspect refuses with GBA size guidance & preserves live save untouched
            val invalidFile =
                File(
                    context.cacheDir,
                    "final-fire-corrupt.sav",
                ).apply { writeBytes(ByteArray(123) { 0x7A }) }
            val inspectInvalid =
                inspectNativeCandidate(
                    context = context,
                    binding = binding,
                    game = finalFire,
                    uri = Uri.fromFile(invalidFile),
                    target = NativeSaveTarget.GBA,
                )
            assertFalse(inspectInvalid.compatible)
            assertNotNull(inspectInvalid.refusalReason)
            assertTrue(inspectInvalid.refusalReason.orEmpty().contains("128 KB"))
            assertArrayEquals(
                "Existing Final Fire save must remain untouched after refusal",
                save128kBytes,
                destination.readBytes(),
            )

            // 4. Unreadable / missing file URI -> inspect refuses cleanly without throwing
            val missingUri = Uri.fromFile(File(context.cacheDir, "does-not-exist-final-fire.sav"))
            val inspectMissing =
                inspectNativeCandidate(
                    context = context,
                    binding = binding,
                    game = finalFire,
                    uri = missingUri,
                    target = NativeSaveTarget.GBA,
                )
            assertFalse(inspectMissing.compatible)
            assertNotNull(inspectMissing.refusalReason)

            // 5. Second valid 64 KB Final Fire save -> detects existing save, backs up, replaces & rolls back!
            val save64kBytes = ByteArray(64 * 1024) { ((it * 17 + 5) and 0xFF).toByte() }
            val save64kFile = File(context.cacheDir, "final-fire-slot2.sav").apply { writeBytes(save64kBytes) }
            val inspectSecond =
                inspectNativeCandidate(
                    context = context,
                    binding = binding,
                    game = finalFire,
                    uri = Uri.fromFile(save64kFile),
                    target = NativeSaveTarget.GBA,
                )
            assertTrue(inspectSecond.compatible)
            assertEquals(128L * 1024L, inspectSecond.existingBytes)

            val commitSecond =
                importNativeSave(
                    context = context,
                    binding = binding,
                    game = finalFire,
                    uri = Uri.fromFile(save64kFile),
                    approvedOwner = PlayerProfile.LEGACY_OWNER_ID,
                    target = NativeSaveTarget.GBA,
                )
            assertTrue(commitSecond.replacedExisting)
            assertEquals(64L * 1024L, commitSecond.bytesWritten)
            assertArrayEquals(save64kBytes, destination.readBytes())

            // 6. Rollback restores the original 128 KB Final Fire save byte-for-byte!
            val restore = BoundSaveRestore(context)
            assertTrue(restore.canRollbackCommitted(commitSecond.importId, destination, commitSecond.sha256))
            restore.rollbackCommitted(commitSecond.importId, destination, commitSecond.sha256)
            assertArrayEquals(save128kBytes, destination.readBytes())
        }

    private fun capture(
        name: String,
        expectedBackdrop: Int?,
    ): Bitmap {
        lateinit var captured: Bitmap
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue(view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val image = File("build/reports/product-screens", "$name.png")
            check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
            image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            if (expectedBackdrop != null) {
                assertEquals("Unexpected top-left backdrop pixel", expectedBackdrop, bitmap.getPixel(0, 0))
                assertEquals(
                    "Unexpected bottom-right backdrop pixel",
                    expectedBackdrop,
                    bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
                )
            }
            captured = bitmap
        }
        return captured
    }

    private fun assertZeroElectricTurquoise(bitmap: Bitmap) {
        var turquoisePixels = 0
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                // Electric turquoise (#19F5DA and near-cyan Material defaults): low red, high green+blue
                if (r < 80 && g > 190 && b > 180) {
                    turquoisePixels++
                }
            }
        }
        assertEquals(
            "SafeSave rendered $turquoisePixels forbidden electric turquoise pixels!",
            0,
            turquoisePixels,
        )
    }
}
