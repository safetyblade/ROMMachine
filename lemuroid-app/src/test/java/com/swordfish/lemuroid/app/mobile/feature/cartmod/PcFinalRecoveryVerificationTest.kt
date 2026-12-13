package com.swordfish.lemuroid.app.mobile.feature.cartmod

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.gamecrash.GameCrashActivity
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import com.swordfish.lemuroid.lib.library.pc.PcWineCartridges
import com.swordfish.lemuroid.lib.library.pc.PcWineExecution
import com.swordfish.lemuroid.lib.library.pc.PcWineFolderBundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * PC-FINAL acceptance & recovery verification suite covering:
 * - Fast SAF folder traversal, progress, cancellation, metadata filtering, case collisions, >4096 files
 * - Binary MZ / PE32 / PE64 / NE16 / DOS executable classification
 * - Shandalar multi-file folder import, workspace persistence & save roundtrip
 * - DOSBox Pure ISO isolation & non-regression
 * - Wine recovery diagnostic classification (Windows PC / Wine 10 ARM64, never bare dos)
 * - Runtime cache repair preserving cartridges & saves
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PcFinalRecoveryVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun peBytes(
        machine: Int,
        offset: Int = 64,
    ): ByteArray =
        ByteBuffer.allocate(offset + 64).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x5a4d.toShort())
            putInt(60, offset)
            putInt(offset, 0x00004550)
            putShort(offset + 4, machine.toShort())
        }.array()

    private fun ne16Bytes(): ByteArray =
        ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x5a4d.toShort())
            putInt(60, 64)
            put(64, 0x4e.toByte())
            put(65, 0x45.toByte())
        }.array()

    private fun dosMzBytes(): ByteArray =
        ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0, 0x5a4d.toShort())
            putInt(60, 0)
        }.array()

    private fun minimalIso9660(): ByteArray {
        val bytes = ByteArray(40 * 1024)
        bytes[0x8000] = 1
        "CD001".toByteArray(Charsets.US_ASCII).copyInto(bytes, 0x8001)
        bytes[0x8006] = 1
        return bytes
    }

    @Test
    fun folderProviderWorkRunsOffMainThread() =
        runBlocking {
            assertEquals(Looper.getMainLooper(), Looper.myLooper())
            val ranOnMainThread = readPcFolder { Looper.myLooper() == Looper.getMainLooper() }
            assertFalse("SAF permission and folder reads must run off the Compose main thread", ranOnMainThread)
        }

    @Test
    fun unresponsiveFolderProviderDoesNotHoldImportScreenPastDeadline() =
        runBlocking {
            val workerStarted = CountDownLatch(1)
            val releaseProvider = CountDownLatch(1)
            try {
                val error =
                    runCatching {
                        readPcFolder(timeoutMillis = 500) {
                            workerStarted.countDown()
                            while (releaseProvider.count != 0L) {
                                try {
                                    releaseProvider.await(1, TimeUnit.SECONDS)
                                } catch (_: InterruptedException) {
                                    // Model a provider that ignores cancellation while in a blocking call.
                                }
                            }
                        }
                    }.exceptionOrNull()
                assertEquals(0L, workerStarted.count)
                assertTrue(error is TimeoutCancellationException)
            } finally {
                releaseProvider.countDown()
            }
        }

    @Test
    fun classifiesPe32Pe64Arm64Ne16DosMzAndUnknownFormatsAccurately() {
        assertEquals(
            PcWineExecution.ExecutableFormat.PE32,
            PcWineExecution.classifyExecutable(peBytes(0x014c).inputStream()),
        )
        assertEquals(
            PcWineExecution.ExecutableFormat.PE64,
            PcWineExecution.classifyExecutable(peBytes(0x8664).inputStream()),
        )
        assertEquals(
            PcWineExecution.ExecutableFormat.PE_ARM64,
            PcWineExecution.classifyExecutable(peBytes(0xaa64).inputStream()),
        )
        assertEquals(
            PcWineExecution.ExecutableFormat.NE_16BIT,
            PcWineExecution.classifyExecutable(ne16Bytes().inputStream()),
        )
        assertEquals(
            PcWineExecution.ExecutableFormat.DOS_MZ,
            PcWineExecution.classifyExecutable(dosMzBytes().inputStream()),
        )
        assertEquals(
            PcWineExecution.ExecutableFormat.UNKNOWN,
            PcWineExecution.classifyExecutable("plain text".toByteArray().inputStream()),
        )
    }

    @Test
    fun findsWindowsGameAfterManyUnsupportedExecutablesAndALargeDosStub() {
        val folder = Files.createTempDirectory("pc-late-executable").toFile()
        try {
            repeat(49) { index -> File(folder, "Helper$index.EXE").writeBytes(dosMzBytes()) }
            File(folder, "Shandalar.exe").writeBytes(peBytes(0x014c, offset = 8192))
            val selection = PcWineFolderTree.scan(compose.activity, DocumentFile.fromFile(folder))
            assertEquals(
                listOf("Shandalar.exe"),
                selection.exeCandidates.filter { it.supportedForWine }.map { it.path },
            )
            assertEquals(
                "Shandalar.exe",
                choosePreferredPcExecutable(selection.title, selection.exePaths, selection.exeCandidates).selectedExe,
            )
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun folderScanHandlesNestedShandalarLayoutProgressMetadataFilteringAndDuplicateDetection() {
        val tempRoot = Files.createTempDirectory("pc-final-shandalar-folder").toFile()
        val appFiles = Files.createTempDirectory("pc-final-app-files").toFile()
        try {
            val gameDir = File(tempRoot, "Korath Plus").apply { mkdirs() }
            File(gameDir, "Shandalar.exe").writeBytes(peBytes(0x014c))
            File(gameDir, "Helper64.exe").writeBytes(peBytes(0x8664))
            File(gameDir, "Setup16.exe").writeBytes(ne16Bytes())
            File(gameDir, "Shandalar.dll").writeBytes("dll-bytes".toByteArray())
            File(gameDir, "Shandalar.ini").writeText("[video]\nwidth=640\n")
            File(gameDir, ".DS_Store").writeText("mac-junk")
            File(gameDir, "Thumbs.db").writeText("win-junk")
            File(gameDir, "art/cards").apply { mkdirs() }
            File(gameDir, "art/cards/black_lotus.bmp").writeBytes(byteArrayOf(1, 2, 3, 4))

            val progressUpdates = mutableListOf<PcWineFolderTree.ScanProgress>()
            val selection =
                PcWineFolderTree.scan(
                    context = compose.activity,
                    root = DocumentFile.fromFile(gameDir),
                    onProgress = { progressUpdates += it },
                )
            assertEquals("Korath Plus", selection.title)
            assertEquals(2, selection.skippedMetadataCount)
            assertTrue("Scan must emit progress updates", progressUpdates.isNotEmpty())
            assertEquals(6, selection.files.size)
            assertEquals(listOf("Helper64.exe", "Setup16.exe", "Shandalar.exe"), selection.exePaths)

            // Preferred executable must pick compatible PE32 Shandalar.exe over PE64/NE16!
            val preferred = choosePreferredPcExecutable(selection.title, selection.exePaths, selection.exeCandidates)
            assertEquals("Shandalar.exe", preferred.selectedExe)
            assertTrue(preferred.autoSelected)

            val copyProgress = mutableListOf<Int>()
            val entry =
                PcWineFolderBundle.importFolder(
                    filesRoot = appFiles,
                    title = "Shandalar",
                    files = selection.files,
                    selectedExecutable = "Shandalar.exe",
                    onProgress = { copied, _, _ -> copyProgress += copied },
                )
            assertTrue(copyProgress.isNotEmpty())
            assertEquals(6, copyProgress.last())
            assertTrue(PcWineCartridges.isWine(entry))

            val store = PcCartridgeStore(appFiles)
            val workspace = store.workspace(entry)
            val contract = PcWineCartridges.describe(entry, workspace)
            assertEquals(PcWineCartridges.RuntimeType.WINE_PE32_FOLDER, contract.runtimeType)
            assertEquals("Shandalar.exe", contract.executableEntryPoint)
            assertEquals(".", contract.workingDirectory)
            assertEquals(6, contract.fileCount)

            // Duplicate check detects same title + executable
            assertNotNull(PcWineFolderBundle.findDuplicate(appFiles, "Shandalar", "Shandalar.exe"))

            // First launch stages full folder; save survives relaunch
            val stagedExe = PcWineCartridges.prepareExecutable(entry, workspace)
            assertArrayEquals(peBytes(0x014c), stagedExe.readBytes())
            val saveFile =
                File(contract.saveDestination, "saves/deck.sav").apply {
                    parentFile?.mkdirs()
                    writeText("mox-pearl-deck")
                }
            assertEquals(stagedExe, PcWineCartridges.prepareExecutable(entry, store.workspace(entry)))
            assertEquals("mox-pearl-deck", saveFile.readText())
        } finally {
            tempRoot.deleteRecursively()
            appFiles.deleteRecursively()
        }
    }

    @Test
    fun folderScanReportsTypedErrorsForEmptyMissingExePermissionAndCancellation() {
        val tempRoot = Files.createTempDirectory("pc-final-errors").toFile()
        try {
            val emptyDir = File(tempRoot, "Empty").apply { mkdirs() }
            val emptyErr =
                runCatching { PcWineFolderTree.scan(compose.activity, DocumentFile.fromFile(emptyDir)) }
                    .exceptionOrNull() as? PcWineFolderTree.ScanException
            assertEquals(PcWineFolderTree.FailureReason.EMPTY_FOLDER, emptyErr?.reason)

            val noExeDir = File(tempRoot, "NoExe").apply { mkdirs() }
            File(noExeDir, "readme.txt").writeText("hello")
            val noExeErr =
                runCatching { PcWineFolderTree.scan(compose.activity, DocumentFile.fromFile(noExeDir)) }
                    .exceptionOrNull() as? PcWineFolderTree.ScanException
            assertEquals(PcWineFolderTree.FailureReason.NO_EXECUTABLES, noExeErr?.reason)

            val notDir = File(tempRoot, "plain.txt").apply { writeText("not a folder") }
            val notDirErr =
                runCatching { PcWineFolderTree.scan(compose.activity, DocumentFile.fromFile(notDir)) }
                    .exceptionOrNull() as? PcWineFolderTree.ScanException
            assertEquals(PcWineFolderTree.FailureReason.NOT_A_DIRECTORY, notDirErr?.reason)

            val revokedErr =
                runCatching {
                    PcWineFolderTree.scan(compose.activity, Uri.parse("content://invalid.provider/tree/missing"))
                }.exceptionOrNull() as? PcWineFolderTree.ScanException
            assertEquals(PcWineFolderTree.FailureReason.PERMISSION_DENIED, revokedErr?.reason)

            val cancelDir = File(tempRoot, "CancelMe").apply { mkdirs() }
            File(cancelDir, "game.exe").writeBytes(peBytes(0x014c))
            val cancelErr =
                runCatching {
                    PcWineFolderTree.scan(
                        compose.activity,
                        DocumentFile.fromFile(cancelDir),
                        checkCancellation = { throw CancellationException("user cancelled") },
                    )
                }.exceptionOrNull()
            assertTrue(cancelErr is CancellationException)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun providerAliasesCannotDoubleCountOrEscape() {
        val budget = PcWineFolderTree.ScanBudget()
        assertTrue(budget.accept("42", "card.dat", "cards/"))
        assertFalse(budget.accept("42", "card.dat", "cards/"))
        assertTrue(runCatching { budget.accept("42", "alias.dat", "") }.isFailure)
        assertTrue(runCatching { budget.accept("43", "../unsafe", "") }.isFailure)
        assertTrue(runCatching { budget.accept("44", "CARD.DAT", "cards/") }.isFailure)
    }

    @Test
    fun largePortableGameFolderExceedingLegacy16384FileLimitImportsCleanly() {
        val appFiles = Files.createTempDirectory("pc-final-large-folder").toFile()
        try {
            val folder = File(appFiles, "Shandalar").apply { mkdirs() }
            File(folder, "Shandalar.exe").writeBytes(peBytes(0x014c))
            val cards = File(folder, "cards").apply { mkdirs() }
            for (i in 1..17000) File(cards, "card_$i.dat").writeBytes(byteArrayOf(42))
            val scan = PcWineFolderTree.scan(compose.activity, DocumentFile.fromFile(folder))
            assertEquals(17001, scan.files.size)
            assertEquals(1, scan.depth)
            val sources = scan.files
            val entry = PcWineFolderBundle.importFolder(appFiles, "Shandalar 1997", sources, "Shandalar.exe")
            val meta = PcWineFolderBundle.inspect(entry)
            assertNotNull(meta)
            assertEquals(17001, meta?.fileCount)
            assertEquals("Shandalar.exe", meta?.selectedExecutable)
        } finally {
            appFiles.deleteRecursively()
        }
    }

    @Test
    fun dosboxIsoCartridgeRemainsIsolatedFromWineRouting() {
        val appFiles = Files.createTempDirectory("pc-final-dosbox").toFile()
        try {
            val store = PcCartridgeStore(appFiles)
            val isoEntry = store.importIso("Classic DOS Game", minimalIso9660().inputStream())
            assertFalse("DOSBox ISO must never be misclassified as Wine", PcWineCartridges.isWine(isoEntry))
            val contract = PcWineCartridges.describe(isoEntry, store.workspace(isoEntry))
            assertEquals(PcWineCartridges.RuntimeType.DOSBOX_PURE, contract.runtimeType)
            assertEquals("DOS PC", contract.runtimeType.systemLabel)
        } finally {
            appFiles.deleteRecursively()
        }
    }

    @Test
    fun wineFailureRecoveryIdentifiesWindowsPcAndWineEngineInsteadOfDos() {
        val host = compose.activity
        val report =
            SupportReport.create(
                source = "failure recovery",
                category = "Game stopped unexpectedly",
                diagnostic =
                    "requestedEngine=Wine 10 ARM64\n" +
                        "lastVerifiedStage=WINE_PREPARATION\n" +
                        "Windows PC runtime (Wine 10 ARM64) startup failed (Runtime manifest invalid). " +
                        "Existing data retained.",
                gameTitle = "Shandalar",
                system = "Windows PC",
                engine = SupportReport.UNKNOWN,
            )
        GameCrashActivity.launchReport(host, report)
        val intent = shadowOf(host).nextStartedActivity
        val controller = Robolectric.buildActivity(GameCrashActivity::class.java, intent)
        controller.get().setTheme(R.style.LemuroidMaterialTheme_Game)
        val activity = controller.setup().get()
        try {
            val detail = activity.findViewById<TextView>(R.id.text2).text.toString()
            assertTrue(
                "Must display Windows PC · Wine 10 ARM64, got: $detail",
                detail.contains("Windows PC · Wine 10 ARM64"),
            )
            assertTrue(
                "Must surface actionable Wine startup failure detail, got: $detail",
                detail.contains("Windows PC runtime (Wine 10 ARM64) startup failed"),
            )
            assertFalse(
                "Must never mislabel Windows Wine recovery as bare dos, got: $detail",
                detail.lines().any {
                    it.trim() == "dos"
                },
            )
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun runtimeStatusUsesSameLengthFramedInstallKeyAsNativeWine() {
        val manifest = "N\tsha\tpath\tlib\t1\n".toByteArray(Charsets.UTF_8)
        val expected = "64cc649141842d343804ec975f6f9247a9f6083334763e7a8b7b9a2589efce19"
        assertEquals(expected, PcWineRuntimeStatus.computeInstallKey(manifest, "/data/app/old/lib/arm64"))
        assertFalse(expected == PcWineRuntimeStatus.computeInstallKey(manifest, "/data/app/new/lib/arm64"))
    }

    @Test
    fun runtimeStatusRepairClearsOnlyRuntimeCacheWithoutTouchingCartridgesOrSaves() =
        runBlocking {
            val context = compose.activity
            val pcCartridges = File(context.filesDir, "pc-cartridges-v1/keep-me").apply { mkdirs() }
            val keepSave = File(pcCartridges, "save.dat").apply { writeText("intact") }
            val runtimeCache = File(context.filesDir, "pc-wine-native/old-version").apply { mkdirs() }
            File(runtimeCache, "dummy.txt").writeText("stale")

            val status = PcWineRuntimeStatus.inspect(context, buildEnabled = false)
            assertEquals(PcWineRuntimeStatus.State.NOT_PACKAGED, status.state)

            assertTrue(
                GameProcessLock.withIdleAccess(context) {
                    assertFalse(
                        "Repair must refuse an active storage operation",
                        PcWineRuntimeStatus.repairRuntimeCache(context),
                    )
                    assertTrue(runtimeCache.exists())
                },
            )
            assertTrue(PcWineRuntimeStatus.repairRuntimeCache(context))
            assertFalse("Stale runtime cache must be cleared", runtimeCache.exists())
            assertTrue("Cartridges and saves must remain untouched", keepSave.isFile && keepSave.readText() == "intact")
        }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port")
    fun incompatible64BitExecutableShowsClearExplanationAndDisablesCreateCartridge() {
        val selection =
            PcWineFolderTree.Selection(
                title = "ModernGame64",
                files = listOf(PcWineFolderBundle.Source("Game64.exe") { peBytes(0x8664).inputStream() }),
                exePaths = listOf("Game64.exe"),
                exeCandidates =
                    listOf(
                        PcWineFolderTree.ExecutableCandidate(
                            path = "Game64.exe",
                            format = PcWineExecution.ExecutableFormat.PE64,
                            sizeBytes = 128L,
                        ),
                    ),
                totalBytes = 128L,
            )
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    PcWineImportSettings(
                        enabled = true,
                        onImported = {},
                        initialSelection = selection,
                        onOpenShelf = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("not supported by ARM64 Wine PE32", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Confirm & Create Cartridge").assertIsNotEnabled()
    }
}
