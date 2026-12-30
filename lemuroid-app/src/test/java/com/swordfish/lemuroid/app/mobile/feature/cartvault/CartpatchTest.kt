package com.swordfish.lemuroid.app.mobile.feature.cartvault

import android.net.Uri
import androidx.room.Room
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.CRC32

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CartpatchTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun largeDiscPackageAndMemberCrossFormerLimit() {
        val archive = temp.newFile()
        java.util.zip.ZipOutputStream(archive.outputStream().buffered()).use { zip ->
            zip.setLevel(0)
            zip.putNextEntry(java.util.zip.ZipEntry("Plus v3.3/fixture.ips"))
            zip.write("PATCH".toByteArray())
            val block = ByteArray(65535)
            val header = byteArrayOf(0, 0, 0, -1, -1)
            repeat(8193) {
                zip.write(header)
                zip.write(block)
            }
            zip.write("EOF".toByteArray())
            zip.closeEntry()
        }
        val scratch = temp.newFolder()
        assertTrue(archive.length() > 512L * 1048576)
        val steps = mutableMapOf<String, Long>()
        val choice =
            archive.inputStream().use { input ->
                PatchInputs.read(input, "Double Dash Plus.zip", scratch) { name, count -> steps[name] = count }.single()
            }
        assertEquals("fixture.ips", choice.label)
        assertTrue(steps.getValue("Extracting fixture.ips") > 512L * 1048576)
        assertTrue(scratch.listFiles()!!.isEmpty())
    }

    private fun ips() = "PATCH".toByteArray() + byteArrayOf(0, 0, 1, 0, 1, 90) + "EOF".toByteArray()

    @Test fun bpsChecksEveryChecksumAndDiscardsIncompleteOutput() {
        val original = temp.newFile().apply { writeText("ABC") }

        fun crc(bytes: ByteArray): ByteArray {
            val n = CRC32().apply { update(bytes) }.value
            return ByteArray(4) { (n shr (8 * it)).toByte() }
        }
        val body =
            "BPS1".toByteArray() +
                byteArrayOf(-125, -125, -128, -119) +
                "XYZ".toByteArray() +
                crc(original.readBytes()) +
                crc("XYZ".toByteArray())
        val delta = temp.newFile().apply { writeBytes(body + crc(body)) }
        val output = File(temp.root, "copy")
        PatchDecoder().decode(original, delta, output) { true }
        assertEquals("XYZ", output.readText())
        check(output.delete())

        fun reject(
            limit: Long = 99,
            go: Boolean = true,
        ) {
            assertTrue(runCatching { PatchDecoder(limit).decode(original, delta, output) { go } }.isFailure)
            assertFalse(output.exists())
        }
        reject(2)
        reject(go = false)
        delta.writeBytes(body + ByteArray(4))
        reject()
        delta.writeBytes(ips().dropLast(1).toByteArray())
        reject()
        assertEquals("ABC", original.readText())
        val ups =
            "UPS1".toByteArray() + byteArrayOf(-125, -125, -127, 24, 0) +
                crc(original.readBytes()) + crc("AZC".toByteArray())
        delta.writeBytes(ups + crc(ups))
        PatchDecoder().decode(original, delta, output) { true }
        assertEquals("AZC", output.readText())
    }

    @Test fun stagedCartridgeSurvivesRecoveryAndDuplicateInstall() =
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val db =
                Room.inMemoryDatabaseBuilder(
                    context,
                    RetrogradeDatabase::class.java,
                ).allowMainThreadQueries().build()
            try {
                val alias =
                    object : android.content.ContextWrapper(context) {
                        override fun getNoBackupFilesDir() = File(context.noBackupFilesDir, ".")
                    }
                val editions = Editions(alias, db)
                val original = temp.newFile().apply { writeText("ABC") }
                val delta = temp.newFile().apply { writeBytes(ips()) }
                val console = GameSystem.all().first { "gba" in it.supportedExtensions }.id.dbname

                val session = PatchSession(context)
                val source = Uri.fromFile(original)
                val change = Uri.fromFile(delta)
                val reviewed = session.stageBase(source, "sample.gba") {}
                val pick = session.stagePackage(change, "sample.ips") { _, _ -> }.single()

                suspend fun publish() =
                    editions.publish(
                        source, change, "gba", console, "Edition", null, null, session, {}, pick, reviewed,
                    )
                editions.recover()
                val game = publish()
                val oldPath = File(alias.noBackupFilesDir, "cartpatch/${game.cartridgeId}/${game.fileName}")
                assertFalse(oldPath.canonicalFile == oldPath.absoluteFile)
                assertEquals(editions.file(game), editions.file(game.copy(fileUri = Uri.fromFile(oldPath).toString())))
                assertEquals("AZC", editions.file(game).readText())
                assertTrue(runCatching { publish() }.isFailure)
                val dir = editions.file(game).parentFile!!
                check(dir.renameTo(File(dir.path + ".old")))
                editions.recover()
                assertEquals("AZC", editions.file(game).readText())
                assertEquals("ABC", original.readText())
                assertEquals(game, db.gameDao().selectByCartridgeId(game.cartridgeId))
            } finally {
                db.close()
            }
        }

    @Test fun cancellingPreparationRetainsEarlierSelectionAndCleansOnlyScratch() {
        val context = RuntimeEnvironment.getApplication()
        val game = temp.newFile("original.gba").apply { writeText("ABC") }
        val patch = temp.newFile("change.ips").apply { writeBytes(ips()) }
        val compressed =
            temp.newFile("unknown.bin").apply {
                val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val raw = ByteArray(32768)
                java.nio.ByteBuffer.wrap(raw).putInt(28, 0xc2339f3d.toInt())
                header.putInt(0xb10bc001.toInt()).putInt(0).putLong(32768).putLong(32768)
                header.putInt(32768).putInt(1).putLong(Long.MIN_VALUE)
                header.putInt(java.util.zip.Adler32().apply { update(raw) }.value.toInt())
                writeBytes(header.array() + raw)
            }
        val source = Uri.fromFile(game)
        val delta = Uri.fromFile(patch)
        val root = File(context.cacheDir, "cartpatch-inputs")
        PatchSession(context) { File(it.path!!).inputStream() }.use { session ->
            val first = session.stageBase(source, game.name) {}
            val choice = session.stagePackage(delta, patch.name) { _, _ -> }
            val prior = root.list()!!.toSet()
            val stopped =
                runCatching {
                    session.stageBase(Uri.fromFile(compressed), compressed.name) {
                        throw kotlinx.coroutines.CancellationException()
                    }
                }
            assertTrue(stopped.exceptionOrNull() is kotlinx.coroutines.CancellationException)
            assertEquals(prior, root.list()!!.toSet())
            assertEquals("ABC", session.inputs(source, delta, first, choice.single()).first.readText())
            assertEquals("GCZ", session.stageBase(Uri.fromFile(compressed), compressed.name) {}.prepared)
        }
        assertTrue(root.list()!!.isEmpty())
        assertEquals("ABC", game.readText())
        assertEquals(32812L, compressed.length())
    }

    @Test fun abbreviations() {
        assertTrue(consoleMatch("ps2", "PlayStation 2"))
        assertTrue(consoleMatch("gc", "Nintendo GameCube"))
        assertFalse(consoleMatch("wii", "Nintendo DS"))
    }

    @Test fun archiveDisguiseAndLargeSparseSource() {
        val original = temp.newFile()
        original.writeBytes(byteArrayOf(80, 75, 3, 4))
        assertTrue(runCatching { checkRaw(original) }.isFailure)
        java.io.RandomAccessFile(original, "rw").use { it.setLength(3L shl 30) }
        val output = File(temp.root, "out")
        val patch = temp.newFile().apply { writeBytes(ips()) }
        assertTrue(runCatching { PatchDecoder(1024).decode(original, patch, output) { true } }.isFailure)
        assertFalse(output.exists())
        assertEquals(3L shl 30, original.length())
    }

    private fun bundle(vararg entries: Pair<String, ByteArray>): File =
        temp.newFile().apply {
            java.util.zip.ZipOutputStream(outputStream()).use { zip ->
                for ((name, bytes) in entries) {
                    zip.putNextEntry(java.util.zip.ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
        }

    private fun inspect(file: File) =
        file.inputStream().use { stream ->
            PatchInputs.read(stream, "opaque", temp.newFolder()) { _, _ -> }
        }

    @Test fun packageDiscoveryIsSignatureBasedAndRejectsUnsafePaths() {
        val raw = temp.newFile().apply { writeBytes(ips()) }
        val choices = inspect(bundle("run.exe" to ips(), "folder/a" to ips(), "b.ips" to ips()))
        assertEquals(listOf("folder/a", "b.ips"), choices.map { it.entry })
        assertEquals(inspect(raw).single().hash, choices.first().hash)
        listOf("../a", "/b", "drive:c", "a/../b").forEach {
            assertTrue(runCatching { inspect(bundle(it to ips())) }.isFailure)
        }
        assertTrue(runCatching { inspect(bundle("run.sh" to ips())) }.isFailure)
        assertTrue(runCatching { inspect(bundle("a" to ips(), "A" to ips())) }.isFailure)
        val base = PatchInputs.base("game.gba", "ABC".byteInputStream()) {}
        assertTrue(choices.first().copy(sourceCrc = 2).mismatch(base)!!.contains("CRC32"))
        assertTrue(choices.first().copy(requiredSource = 4).mismatch(base)!!.contains("larger"))
    }

    @Test fun selectedGameCubeIsoPatchPublishesOnlyAfterVerification() = publication(true)

    @Test fun selectedZ64PatchPublishesOnlyAfterVerification() = publication(false)

    private fun publication(gc: Boolean) =
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val db =
                Room.inMemoryDatabaseBuilder(
                    context,
                    RetrogradeDatabase::class.java,
                ).allowMainThreadQueries().build()
            try {
                val editions = Editions(context, db)
                editions.recover()
                val bytes = ByteArray(131072)
                val console = if (gc) "gc" else "n64"
                val ext = if (gc) "iso" else "z64"
                val header = java.nio.ByteBuffer.wrap(bytes)
                if (gc) header.putInt(28, 0xc2339f3d.toInt()) else header.putInt(0, 0x80371240.toInt())
                val original = temp.newFile("disc.$ext").apply { writeBytes(bytes) }
                val delta =
                    bundle(
                        "scripts/run.cmd" to ips(),
                        "patches/one.ips" to ips(),
                        "patches/two.ips" to
                            ips().also {
                                it[7] = 66
                                it[10] = 89
                            },
                    )
                var opens = 0
                val session =
                    PatchSession(context) {
                        check(++opens <= 2) { "Provider access expired" }
                        File(it.path!!).inputStream()
                    }
                val inspected = session.stageBase(Uri.fromFile(original), original.name) {}
                assertEquals(console, inspected.detected)
                val patch = session.stagePackage(Uri.fromFile(delta), "bundle.zip") { _, _ -> }.last()
                val (input, deltaFile) = session.inputs(Uri.fromFile(original), Uri.fromFile(delta), inspected, patch)
                val output = File(temp.newFolder(), "output")
                PatchDecoder().decode(input, deltaFile, output) { true }
                assertEquals(89, output.readBytes()[66].toInt())
                if (gc && GameSystem.all().none { it.id.dbname == "gc" }) {
                    assertTrue(systems("iso").none { it.id.dbname == "gc" })
                    return@runBlocking
                }

                suspend fun publish(
                    pick: PatchChoice = patch,
                    cancel: Boolean = false,
                ) = editions.publish(
                    Uri.fromFile(original), Uri.fromFile(delta), ext, console, "Test edition", null, null,
                    session, {
                        if (cancel && it.startsWith("Verifying")) throw kotlinx.coroutines.CancellationException()
                    }, pick, inspected,
                )
                assertTrue(runCatching { publish(patch.copy(hash = "changed")) }.isFailure)
                val good = deltaFile.readBytes()
                deltaFile.writeBytes(good.reversedArray())
                val reason = runCatching { publish() }.exceptionOrNull()?.message.orEmpty()
                assertTrue(reason, reason.contains("two.ips"))
                assertFalse(File(editions.root, "incoming").exists())
                deltaFile.writeBytes(good)
                assertTrue(
                    runCatching {
                        publish(
                            cancel = true,
                        )
                    }.exceptionOrNull() is kotlinx.coroutines.CancellationException,
                )
                assertFalse(File(editions.root, "incoming").exists())
                val game = publish()
                assertEquals(2, opens)
                session.close()
                assertFalse(input.exists())
                assertFalse(deltaFile.exists())
                assertEquals(89, editions.file(game).readBytes()[66].toInt())
                assertTrue(original.readBytes().contentEquals(bytes))
                Editions(context, db).recover()
                assertEquals(game, db.gameDao().selectByCartridgeId(game.cartridgeId))
                assertTrue(runCatching { publish() }.isFailure)
            } finally {
                db.close()
            }
        }

    @Test fun stagedUpsCancelsWithoutRegistrationAndRetriesFromPrivateCopies() =
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val db =
                Room.inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
                    .allowMainThreadQueries().build()
            try {
                val editions = Editions(context, db)
                editions.recover()
                // The connected build registers GameCube. Exercise publication on the base
                // Android flavour as well, using its supported raw cartridge format.
                val gc = systems("iso").any { it.id.dbname == "gc" }
                val system = if (gc) "gc" else "gba"
                val ext = if (gc) "iso" else "gba"
                val bytes =
                    java.nio.ByteBuffer.allocate(65536).apply {
                        put("TEST01".toByteArray())
                        if (gc) putInt(28, 0xc2339f3d.toInt())
                    }.array()
                val changed = bytes.clone().apply { this[64] = 42 }
                val original = temp.newFile().apply { writeBytes(bytes) }
                val delta = temp.newFile()
                val body = java.io.ByteArrayOutputStream()

                fun checkSum(data: ByteArray) {
                    val crc = CRC32().apply { update(data) }.value
                    repeat(4) { body.write((crc ushr (8 * it)).toInt()) }
                }
                body.write("UPS1".toByteArray())
                repeat(2) { body.write(byteArrayOf(0, 127, -126)) }
                body.write(byteArrayOf(-64, 42, 0))
                checkSum(bytes)
                checkSum(changed)
                checkSum(body.toByteArray())
                delta.writeBytes(body.toByteArray())
                val src = Uri.fromFile(original)
                val mod = Uri.fromFile(delta)
                PatchSession(context).use { session ->
                    val base = session.stageBase(src, "fixture.$ext") {}
                    val pick = session.stagePackage(mod, "fixture.ups") { _, _ -> }.single()
                    var cancel = true

                    suspend fun install() =
                        editions.publish(
                            src, mod, ext, system, "UPS edition", null, null, session, {
                                if (cancel && it.startsWith("Checking UPS output")) {
                                    throw kotlinx.coroutines.CancellationException()
                                }
                            }, pick, base,
                        )
                    val result = runCatching { install() }
                    assertTrue(result.toString(), result.exceptionOrNull() is kotlinx.coroutines.CancellationException)
                    assertFalse(File(editions.root, "incoming").exists())
                    assertTrue(db.gameDao().selectByCartridgeId(editionId(system, base.sha256, pick.hash)) == null)
                    cancel = false
                    val game = install()
                    editions.recover()
                    assertEquals(game, db.gameDao().selectByCartridgeId(game.cartridgeId))
                    assertTrue(editions.file(game).readBytes().contentEquals(changed))
                    assertTrue(original.readBytes().contentEquals(bytes))
                }
            } finally {
                db.close()
            }
        }

    @Test fun folderCartridgePublishesAndSurvivesSessionClose() =
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val db =
                Room.inMemoryDatabaseBuilder(
                    context,
                    RetrogradeDatabase::class.java,
                ).allowMainThreadQueries().build()
            val session = PatchSession(context)
            val files =
                mapOf(
                    "PSP/GAME/Example/UMD_DATA.BIN" to "ULUS-12345".toByteArray(),
                    "PSP/GAME/Example/PSP_GAME/PARAM.SFO" to PspPackageTest().sfo("DISC_ID" to "ULUS12345"),
                    "PSP/GAME/Example/PSP_GAME/SYSDIR/EBOOT.BIN" to "boot".toByteArray(),
                    "PSP/GAME/Example/PSP_GAME/USRDIR/Content" to "data".toByteArray(),
                    "PSP/TEXTURES/ULUS12345/kit.png" to "art".toByteArray(),
                ).map { (name, data) -> name to Uri.fromFile(temp.newFile().apply { writeBytes(data) }) }
            try {
                val editions = Editions(context, db)
                editions.recover()
                val source = files.first().second
                val (plan, base) =
                    session.stagePsp(source, files.asSequence(), false, folderChoice = {
                        DiscMethod.DIRECTORY
                    }) { _, _ -> }
                val game =
                    editions.publish(
                        source, source, "pspdir", "psp", "Test folder", null, null, session, {},
                        plan.patches.single(), base, plan.copy(completeConfirmed = true),
                    )
                session.close()
                val dir = checkNotNull(com.swordfish.lemuroid.lib.saves.PspEdition.installation(context, game))
                val disc = com.swordfish.lemuroid.lib.saves.PspEdition.discDirectory(dir)
                assertEquals("data", File(disc, "PSP_GAME/USRDIR/Content").readText())
                assertEquals("art", File(dir, "psp-content/PSP/TEXTURES/ULUS12345/kit.png").readText())
                assertTrue(editions.owns(game))
                session.stageBase(Uri.parse(game.fileUri), game.fileName) {}
                editions.removePsp(game)
                assertFalse(dir.exists())
            } finally {
                session.close()
                db.close()
            }
        }

    @Test fun pspTransactionRecoversAndPreservesOriginal() {
        runBlocking {
            val context = RuntimeEnvironment.getApplication()
            val db =
                Room.inMemoryDatabaseBuilder(
                    context,
                    RetrogradeDatabase::class.java,
                ).allowMainThreadQueries().build()
            val fixture = PspPackageTest()
            fixture.temp.create()
            val session = PatchSession(context)
            try {
                val editions = Editions(context, db)
                editions.recover()
                val original = fixture.base()
                val source = Uri.fromFile(original)
                val texture = temp.newFile().apply { writeText("test") }
                val change = Uri.fromFile(texture)
                session.stageBase(source, "fixture.iso") {}
                val (plan, reviewed) =
                    session.stagePsp(
                        change,
                        sequenceOf("PSP/TEXTURES/ULUS12345/kit.png" to change),
                        true,
                    ) { _, _ -> }

                suspend fun publish(
                    old: com.swordfish.lemuroid.lib.library.db.entity.Game? = null,
                    approved: Boolean = false,
                ) = editions.publish(
                    source, change, "iso", "psp", "Test edition", null, old, session, {},
                    plan.patches.single(), reviewed, plan.copy(replaceApproved = approved),
                )
                val game = publish()
                val dir = editions.file(game).parentFile!!
                assertTrue(original.readBytes().contentEquals(editions.file(game).readBytes()))
                assertTrue(runCatching { publish() }.isFailure)
                check(dir.renameTo(File(dir.path + ".removing")))
                editions.recover()
                verifyPsp(dir)
                val refusal = runCatching { publish(game) }.exceptionOrNull()
                assertEquals("Review replacement of existing resources.", refusal?.message)
                verifyPsp(dir)
                assertEquals(game.cartridgeId, publish(game, approved = true).cartridgeId)
                val uri = Uri.parse(game.fileUri)
                val staged = session.stageBase(uri, game.fileName) {}
                val add = session.stagePsp(change, sequenceOf("extra/item.edat" to change), true) { _, _ -> }.first
                val extra = DlcInventory.read(dir).combine(add).toggle("DLC/extra")

                suspend fun edit(
                    plan: PspPlan,
                    delta: Uri,
                ) = editions.publish(
                    uri, delta, "iso", "psp", "Test edition", null, game, session, {},
                    plan.patches.single(), staged, plan.copy(replaceApproved = true),
                )
                assertEquals(game.cartridgeId, edit(extra, change).cartridgeId)
                val item = File(dir, "psp-content/PSP/GAME/ULUS12345/item.edat")
                assertEquals("test", item.readText())
                val remove = session.installedDlc(DlcInventory.read(dir)).toggle("Installed · DLC/extra")
                assertEquals(game.cartridgeId, edit(remove, Uri.EMPTY).cartridgeId)
                assertFalse(item.exists())
                assertEquals("test", File(dir, "psp-content/PSP/TEXTURES/ULUS12345/kit.png").readText())
                verifyPsp(dir)
                editions.removePsp(game)
                editions.recover()
                assertFalse(dir.exists())
                assertTrue(original.isFile && texture.isFile)
                assertTrue(db.gameDao().selectByCartridgeId(game.cartridgeId) == null)
            } finally {
                session.close()
                fixture.temp.delete()
                db.close()
            }
        }
    }
}
