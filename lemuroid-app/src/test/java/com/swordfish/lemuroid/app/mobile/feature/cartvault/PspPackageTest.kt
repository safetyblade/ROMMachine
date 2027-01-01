package com.swordfish.lemuroid.app.mobile.feature.cartvault

import com.swordfish.lemuroid.lib.saves.PspEdition
import com.swordfish.lemuroid.lib.saves.PspTexturePacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PspPackageTest {
    @get:Rule val temp = TemporaryFolder()

    // Match Editions and PspEdition. Android may alias the process cache through /data/data.
    private fun folder() = temp.newFolder().canonicalFile

    internal fun sfo(vararg values: Pair<String, String>): ByteArray {
        val keys = 20 + values.size * 16
        val data = keys + values.sumOf { it.first.length + 1 }
        val b = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0x46535000).putInt(0x101).putInt(keys).putInt(data).putInt(values.size)
        var k = 0
        var v = 0
        for ((key, value)in values) {
            val n = value.length + 1
            b.putShort(k.toShort()).putShort(0x204).putInt(n).putInt(n).putInt(v)
            key.toByteArray().copyInto(b.array(), keys + k)
            value.toByteArray().copyInto(b.array(), data + v)
            k += key.length + 1
            v += n
        }
        return b.array()
    }

    private fun archive(block: ZipOutputStream.() -> Unit): ByteArray {
        val stream = ByteArrayOutputStream()
        ZipOutputStream(stream).use(block)
        return stream.toByteArray()
    }

    private fun ZipOutputStream.item(
        name: String,
        bytes: ByteArray = byteArrayOf(1),
    ) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    internal fun base(id: String = "ULUS12345"): File {
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to id, "DISC_VERSION" to "1.02").inputStream())
        pack.add("PSP_GAME/SYSDIR/EBOOT.BIN", byteArrayOf(1, 2, 3).inputStream())
        return pack.finish(null).image!!.file
    }

    @Test fun unrelatedSaveAndTextureNamesSurviveDetectionAndActivation() {
        val mod =
            archive {
                item("V3/PSP/GAME/", byteArrayOf())
                item(
                    "V3/PSP/SAVEDATA/KOMOFREE00001000/PARAM.SFO",
                    sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to "KOMOFREE00001000"),
                )
                item("V3/PSP/SAVEDATA/KOMOFREE00001000/DATA.BIN")
                item("V3/PSP/SAVEDATA/KOMOFREE00001000/ICON0.PNG")
                item("V3/PSP/TEXTURES/KOMO VALERI V7/Kit 1/é.png")
                item("V3/creator", byteArrayOf())
            }
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("pack.zip", mod.inputStream())
        val plan = pack.finish(base("KOMO VALERI V7")).copy(includeSave = true)
        assertEquals(4, plan.resources.size)
        assertEquals(2, plan.groups.size)
        assertTrue(plan.mismatch.isEmpty())
        val dir = folder()
        plan.deploy(dir, plan.disc) { _, _ -> }
        val seed = File(dir, "psp-content")
        val live = folder()
        File(live, "PSP").mkdir()
        val names = listOf("KOMOFREE00001000")
        PspEdition.seedProgress(seed, live, names)
        val save = File(live, "PSP/SAVEDATA/KOMOFREE00001000/DATA.BIN")
        assertEquals(1, save.length().toInt())
        save.writeText("player progress")
        PspEdition.seedProgress(seed, live, names)
        assertEquals("player progress", save.readText())
        assertTrue(dir.deleteRecursively())
        assertEquals("player progress", save.readText())
    }

    @Test fun largePackWithAdditionalDlcAndImage() {
        val pack = PspPackage(folder()) { _, _ -> }
        val zip =
            archive {
                repeat(1050) { item("PSP/TEXTURES/ULUS12345/kit/$it.png") }
                item("PSP/GAME/ULUS12345/content.edat")
            }
        pack.add("pack.zip", zip.inputStream())
        base().inputStream().use { pack.add("user.iso", it) }
        val plan = pack.finish(null)
        assertEquals("1.02", plan.disc.version)
        assertEquals(1051, plan.resources.size)
        assertEquals(2, plan.groups.size)
    }

    @Test fun unsafeMalformedAndIncompatibleContentBlocked() {
        listOf("../PSP/GAME/x/data", "PSP/GAME/../boot", "C:/PSP/SAVEDATA/name/file").forEach { path ->
            assertThrows(IllegalArgumentException::class.java) {
                PspPackage(folder()) { _, _ -> }.add(path, byteArrayOf(1).inputStream())
            }
        }
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("PSP/TEXTURES/ULES54321/asset.png", byteArrayOf(1).inputStream())
        assertThrows(IllegalArgumentException::class.java) {
            pack.add("psp/textures/ules54321/ASSET.png", byteArrayOf(1).inputStream())
        }
        val plan = pack.finish(base())
        assertEquals(1, plan.mismatch.size)
        assertThrows(IllegalArgumentException::class.java) { plan.deploy(folder(), plan.disc) { _, _ -> } }
        val invalid = PspPackage(folder()) { _, _ -> }
        invalid.add("PSP/SAVEDATA/ABC/PARAM.SFO", byteArrayOf(1).inputStream())
        assertThrows(IllegalArgumentException::class.java) { invalid.finish(base()) }
    }

    @Test fun ordinaryAndEditionMemorySticksSurviveReopenWithoutSharingProgress() {
        val ordinary = folder()
        val edition = folder()
        for ((root, progress) in listOf(ordinary to "original", edition to "modified")) {
            assertTrue(PspEdition.checkMemoryStick(root).contains("hostWrite=verified"))
            val save = File(root, "PSP/SAVEDATA/ULUS12345PROFILE/DATA.BIN")
            assertTrue(save.parentFile!!.mkdir())
            save.writeText(progress)
            File(save.parentFile, "PARAM.SFO").writeText("private")
            val summary = PspEdition.saveSummary(root)
            assertTrue(summary.contains("groups=1 metadata=1 blocked=0"))
            assertTrue(!summary.contains("ULUS") && !summary.contains("private"))
        }
        for ((root, progress) in listOf(ordinary to "original", edition to "modified")) {
            PspEdition.checkMemoryStick(root)
            val data = File(root, "PSP/SAVEDATA")
            assertEquals("ULUS12345PROFILE", data.list()!!.single())
            assertEquals(progress, File(data, "ULUS12345PROFILE/DATA.BIN").readText())
        }
        val blocked = folder()
        File(blocked, "PSP").writeText("protected")
        assertTrue(runCatching { PspEdition.checkMemoryStick(blocked) }.isFailure)
        assertEquals("protected", File(blocked, "PSP").readText())
    }

    @Test fun independentSticksOffloadAndRepair() {
        kotlinx.coroutines.runBlocking {
            val source = base()
            val pack = PspPackage(folder()) { _, _ -> }
            pack.add("PSP/TEXTURES/ULUS12345/a.png", byteArrayOf(42).inputStream())
            val plan = pack.finish(source)
            val dir = folder()
            plan.deploy(dir, plan.disc) { _, _ -> }
            verifyPsp(dir)
            val stick = folder()
            val other = folder()
            assertTrue(PspEdition.prepare(stick, other, dir))
            assertTrue(PspEdition.prepare(other, stick, dir))
            File(stick, "PSP/SAVEDATA/LOCAL").mkdir()
            assertTrue(!File(other, "PSP/SAVEDATA/LOCAL").exists())
            File(dir, "psp-disabled").createNewFile()
            assertTrue(!PspEdition.prepare(stick, other, dir))
            assertTrue(!File(stick, "PSP/TEXTURES").exists())
            val image = source.copyTo(File(dir, "test.iso"))
            val hash = source.inputStream().use { it.digestTo(null) {} }
            File(dir, "receipt").writeText("psp\nsource\ndelta\n$hash")
            assertTrue(runCatching { transferPspImage(image, false, { byteArrayOf(0).inputStream() }) {} }.isFailure)
            assertTrue(image.isFile)
            transferPspImage(image, false, source::inputStream) {}
            assertTrue(!image.exists())
            transferPspImage(image, true, source::inputStream) {}
            assertTrue(image.readBytes().contentEquals(source.readBytes()))
            File(dir, "psp-content/PSP/TEXTURES/ULUS12345/a.png").writeText("changed")
            assertTrue(runCatching { verifyPsp(dir) }.isFailure)
        }
    }

    @Test fun rawCsoAndBinaryPatch() {
        val original = base().readBytes()
        val count = original.size / 2048
        val start = 24 + 4 * (count + 1)
        val bytes = ByteBuffer.allocate(start + original.size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.putInt(0x4f534943).putInt(24).putLong(original.size.toLong()).putInt(2048).putInt(1)
        for (i in 0..count)bytes.putInt((start + 2048 * i) or Int.MIN_VALUE)
        val disc = temp.newFile().apply { writeBytes(bytes.put(original).array()) }
        assertEquals("ULUS12345", PspDisc.read(disc).id)
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add(
            "test.ips",
            ("PATCH".toByteArray() + byteArrayOf(0, 0, 1, 0, 1, 1) + "EOF".toByteArray()).inputStream(),
        )
        assertEquals("IPS", pack.finish(base()).patches.single().format)
    }

    @Test fun saveOnlyAndCancelledDeployment() {
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add(
            "SAVEDATA/ULUS12345AA/PARAM.SFO",
            sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to "ULUS12345AA").inputStream(),
        )
        pack.add("SAVEDATA/ULUS12345AA/DATA.BIN", byteArrayOf(1).inputStream())
        val plan = pack.finish(base()).copy(includeSave = true)
        val dir = folder()
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            plan.deploy(dir, plan.disc) { _, _ -> throw java.util.concurrent.CancellationException() }
        }
        assertTrue(!File(dir, "psp-receipt").exists())
        plan.deploy(folder(), plan.disc) { _, _ -> }
    }

    @Test fun assemblyAndEmbeddedOverlayHaveDifferentReceipts() {
        val disc = PspPackage(folder()) { _, _ -> }
        disc.add("wrap/UMD_DATA.BIN", "ULUS-12345".byteInputStream())
        disc.add("wrap/PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345", "DISC_VERSION" to "1.02").inputStream())
        disc.add("wrap/PSP_GAME/SYSDIR/EBOOT.BIN", "fixture".byteInputStream())
        disc.add("wrap/PSP_GAME/USRDIR/UMD_DATA.BIN", "nested".byteInputStream())
        disc.add("wrap/PSP_GAME/USRDIR/a.zip", "before".byteInputStream())
        disc.add("files.zip", archive { item("wrap/PSP_GAME/USRDIR/empty", byteArrayOf()) }.inputStream())
        val assembled = disc.finish(null)
        val work = folder()
        assertTrue(!assembled.ready)
        assertThrows(IllegalArgumentException::class.java) { assembled.deploy(work, assembled.disc) { _, _ -> } }
        assembled.copy(completeConfirmed = true).deploy(work, assembled.disc) { _, _ -> }
        assertTrue(File(work, "psp-disc").readText().contains("mode=assembled replacements=0 verifiedFiles=6"))
        val pack = PspPackage(folder()) { _, _ -> }
        val bytes = archive { item("level.bin") }
        assembled.image!!.file.inputStream().use { pack.add("wrap/game.iso", it) }
        pack.add("wrapper/USRDIR/a.zip", bytes.inputStream())
        val changed = pack.finish(null)
        val next = folder()
        changed.deploy(next, changed.disc) { _, _ -> }
        assertTrue(File(next, "psp-disc").readText().contains("mode=overlay replacements=1 verifiedFiles=1"))
        val data = changed.image!!.file.readBytes().toString(Charsets.ISO_8859_1)
        assertTrue("ULUS-12345" in data && "nested" in data && "level.bin" in data)
    }

    @Test fun mismatchedRevisionInterruptedAndCorruptAssemblyNeverPublish() {
        val source = base()
        val before = source.readBytes()
        val wrong = PspPackage(folder()) { _, _ -> }
        wrong.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345", "DISC_VERSION" to "1.01").inputStream())
        assertThrows(IllegalArgumentException::class.java) { wrong.finish(source) }
        val cancelled = PspPackage(folder()) { step, _ -> if (step == "Applying disc replacements")error("cancelled") }
        cancelled.add("SYSDIR/EBOOT.BIN", "new".byteInputStream())
        assertThrows(IllegalStateException::class.java) { cancelled.finish(source) }
        assertTrue(source.readBytes().contentEquals(before))
        val entry = File(folder(), "changed").apply { writeText("different") }
        val fake = PspPart("DISC/root/PSP_GAME/SYSDIR/EBOOT.BIN", entry, "invalid", 3)
        val meta = fake.copy(path = "DISC/root/PSP_GAME/PARAM.SFO")
        assertThrows(IllegalArgumentException::class.java) {
            PspOverlay.verifyExtracted(source, listOf(fake, meta)) { _, _ -> }
        }
        assertThrows(IllegalArgumentException::class.java) {
            buildPspImage(folder(), listOf(fake.copy(bytes = Long.MAX_VALUE), meta)) { _, _ -> }
        }
    }

    @Test fun mixedCaseOverlayAddsPathsAndKeepsUnchangedSectorsAcrossUpdates() {
        val disc = PspPackage(folder()) { _, _ -> }
        disc.add("UMD_DATA.BIN", "ULUS-12345".byteInputStream())
        disc.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345", "DISC_VERSION" to "1.01").inputStream())
        disc.add("PSP_GAME/SYSDIR/EBOOT.BIN", "executable".byteInputStream())
        disc.add("PSP_GAME/ICON0.PNG", "before".byteInputStream())
        disc.add("PSP_GAME/PIC1.PNG", "before".byteInputStream())
        disc.add("PSP_GAME/USRDIR/MAPS/level.dat", "level".byteInputStream())
        val source = disc.finish(null).image!!.file
        val before = source.readBytes().toString(Charsets.ISO_8859_1)
        val data =
            archive {
                item("Update/PSP_GAME/ICON0.png", "new-art".toByteArray())
                item("Update/PSP_GAME/PIC1.png", "pic".toByteArray())
                item("Update/PSP_GAME/xICON0.png", "extra-art".toByteArray())
                item("Update/PSP_GAME/xPIC1.PNG", "extra-pic".toByteArray())
                item("Update/PSP_GAME/USRDIR/maps/level.dat", ByteArray(5000) { 1 })
                item("Update/PSP_GAME/USRDIR/maps/new/map.dat", "added".toByteArray())
            }
        val patch = PspPackage(folder()) { _, _ -> }
        patch.add("package.zip", data.inputStream())
        val plan = patch.finish(source)
        val out = plan.image!!.file
        val contents = out.readBytes().toString(Charsets.ISO_8859_1)
        assertEquals(before, source.readBytes().toString(Charsets.ISO_8859_1))
        for (text in listOf("ULUS-12345", "executable")) {
            assertTrue(before.indexOf(text) > 0)
            assertEquals(before.indexOf(text), contents.indexOf(text))
        }
        val live = folder()
        plan.deploy(live, plan.disc) { _, _ -> }
        assertTrue(File(live, "psp-disc").readText().contains("replacements=3 verifiedFiles=6 added=3"))
        val more = PspPackage(folder()) { _, _ -> }
        more.add("PSP_GAME/USRDIR/MAPS/new/map.dat", "update".byteInputStream())
        val last = more.finish(out).image!!.file.readBytes().toString(Charsets.ISO_8859_1)
        assertTrue("update" in last && "extra-art" in last)
    }

    @Test fun incompleteDiscAndLowSpaceStopBeforePublication() {
        val incomplete = PspPackage(folder()) { _, _ -> }
        incomplete.add("PSP_GAME/USRDIR/only.bin", "data".byteInputStream())
        assertThrows(IllegalArgumentException::class.java) { incomplete.finish(null) }
        val files = folder()
        val empty =
            object : File(files.path) {
                override fun getUsableSpace() = 0L
            }
        val original = base()
        val before = original.readBytes()
        val data = temp.newFile().apply { writeText("mod") }
        val part = PspPart("DISC/root/PSP_GAME/SYSDIR/EBOOT.BIN", data, "unused", data.length())
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                PspOverlay.apply(empty, original, listOf(part)) { _, _ -> }
            }
        assertTrue(error.message.orEmpty().contains("Free space"))
        assertTrue(before.contentEquals(original.readBytes()))
        assertTrue(!File(files, "psp-receipt").exists())
    }

    @Test fun overlayRetainsRootAndOriginal() {
        val disc = PspPackage(folder()) { _, _ -> }
        disc.add("UMD_DATA.BIN", "ULUS-12345".byteInputStream())
        disc.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345", "DISC_VERSION" to "1.02").inputStream())
        disc.add("PSP_GAME/SYSDIR/EBOOT.BIN", "synthetic".byteInputStream())
        disc.add("PSP_GAME/USRDIR/level.bin", "untouched".byteInputStream())
        val image = disc.finish(null).image!!.file
        val before = image.readBytes()
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("wrap/PSP_GAME/USRDIR/level.bin", "replacement".repeat(480).byteInputStream())
        val plan = pack.finish(image)
        assertTrue(plan.image!!.file.length() > image.length())
        val result = plan.image.file.readBytes().toString(Charsets.ISO_8859_1)
        assertTrue(result.contains("replacement") && result.contains("ULUS-12345") && result.contains("synthetic"))
        assertEquals(1, plan.overlayCount)
        assertTrue(before.contentEquals(image.readBytes()))
        val foreign = PspPackage(folder()) { _, _ -> }
        foreign.add("UMD_DATA.BIN", "ULES-12345".byteInputStream())
        assertThrows(IllegalArgumentException::class.java) { foreign.finish(image) }
        val absent = PspPackage(folder()) { _, _ -> }
        absent.add("PSP_GAME/USRDIR/absent.bin", "abc".byteInputStream())
        assertThrows(IllegalArgumentException::class.java) { absent.finish(image) }
        val wrong = PspPackage(folder()) { _, _ -> }
        wrong.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULES12345").inputStream())
        assertThrows(IllegalArgumentException::class.java) { wrong.finish(image) }
    }

    @Test fun bareGroupSeedsEmptyStickOnceEvenWithOldMarker() {
        val group = "ULUS12345PES"
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add(
            "roster.zip",
            archive {
                item("wrapper/$group/PARAM.SFO", sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to group))
                item("wrapper/$group/DATA.BIN", "roster".toByteArray())
                item("wrapper/$group/ICON0.PNG")
            }.inputStream(),
        )
        val plan = pack.finish(base())
        assertTrue(plan.includeSave)
        assertEquals(1, plan.groups.size)
        val dir = folder()
        plan.deploy(dir, plan.disc) { _, _ -> }
        val stick = folder()
        File(stick, "initial-progress").createNewFile()
        File(stick, "PSP/SAVEDATA").mkdirs()
        PspEdition.prepare(stick, folder(), dir)
        val save = File(stick, "PSP/SAVEDATA/$group/DATA.BIN")
        assertEquals("roster", save.readText())
        save.writeText("progress")
        PspEdition.prepare(stick, folder(), dir)
        assertEquals("progress", save.readText())
    }

    @Test fun regionalResourcesAreFilteredBeforePublication() {
        val pack = PspPackage(folder()) { _, _ -> }
        for (code in listOf("ULUS10654", "ULES00001", "ULES00002", "ULJM00003", "ULUS00004")) {
            val name = code + "EDIT"
            pack.add(
                "PSP/SAVEDATA/$name/PARAM.SFO",
                sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to name).inputStream(),
            )
            pack.add("PSP/SAVEDATA/$name/DATA.BIN", code.byteInputStream())
        }
        val plan = pack.finish(base("ULUS10654"))
        assertTrue(plan.ready && plan.includeSave)
        assertEquals(4, plan.excluded.size)
        assertEquals(setOf("SAVEDATA/ULUS10654EDIT"), plan.enabled)
        val dir = folder()
        plan.deploy(dir, plan.disc) { _, _ -> }
        assertEquals("ULUS10654EDIT", File(dir, "psp-content/PSP/SAVEDATA").list()!!.single())
        assertTrue(runCatching { plan.toggle(plan.excluded.first()) }.isFailure)
    }

    @Test fun overlappingLooseDlcRequiresOneVersionAndPreservesExactBytes() {
        val pack = PspPackage(folder()) { _, _ -> }
        val zip =
            archive {
                for (version in listOf("nail_bat_version", "umbrella_version")) {
                    repeat(7) { item("$version/Item$it.EDAT", version.toByteArray()) }
                    item("$version/readme.txt", "Choose one".toByteArray())
                }
            }
        pack.add("dlc.zip", zip.inputStream())
        val plan = pack.finish(base())
        assertTrue(!plan.ready)
        assertEquals(2, plan.instructions.size)
        val picked = plan.toggle("DLC/nail_bat_version").toggle("DLC/umbrella_version")
        assertTrue(picked.ready)
        assertEquals(7, picked.resources.size)
        val dir = folder()
        picked.deploy(dir, picked.disc) { _, _ -> }
        assertEquals("umbrella_version", File(dir, "psp-content/PSP/GAME/ULUS12345/Item0.EDAT").readText())
        assertTrue(runCatching { plan.copy(enabled = plan.groups.keys).validate(plan.disc) }.isFailure)
    }

    @Test fun looseDlcWithDifferentEmbeddedContentIdIsUnavailable() {
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("Item.EDAT", ("\u0000PSPEDAT" + "UP0001-ULUS99999_00-".padEnd(96, '0')).byteInputStream())
        val plan = pack.finish(base())
        assertEquals(plan.groups.keys, plan.excluded)
        assertTrue(runCatching { plan.toggle(plan.groups.keys.single()) }.isFailure)
    }

    @Test fun componentUpdatePreservesOtherDlcAndRejectsStaleInventory() {
        val image = base()
        val old = PspPackage(folder()) { _, _ -> }
        old.add("first/kit.edat", "one".byteInputStream())
        old.add("second/hat.edat", "hat".byteInputStream())
        old.add("PSP/TEXTURES/ULUS12345/cover.png", "png".byteInputStream())
        val initial = old.finish(image).toggle("DLC/first").toggle("DLC/second")
        val live = folder()
        initial.deploy(live, initial.disc) { _, _ -> }
        File(live, "receipt").writeText("image")
        val incoming = PspPackage(folder()) { _, _ -> }
        incoming.add("upgrade/KIT.edat", "two".byteInputStream())
        val inventory = DlcInventory.read(live)
        inventory.checkCurrent(live, "image")
        val next = inventory.combine(incoming.finish(image)).toggle("DLC/upgrade")
        assertEquals(listOf("Installed · DLC/first"), next.removed)
        val out = folder()
        next.deploy(out, next.disc) { _, _ -> }
        assertEquals("two", File(out, "psp-content/PSP/GAME/ULUS12345/KIT.edat").readText())
        assertEquals("hat", File(out, "psp-content/PSP/GAME/ULUS12345/hat.edat").readText())
        assertEquals("png", File(out, "psp-content/PSP/TEXTURES/ULUS12345/cover.png").readText())
        assertEquals("one", File(live, "psp-content/PSP/GAME/ULUS12345/kit.edat").readText())
        File(live, "psp-content/PSP/unknown").writeText("personal")
        assertTrue(runCatching { inventory.checkCurrent(live, "image") }.isFailure)
        File(live, "psp-receipt").appendText("changed")
        assertTrue(runCatching { inventory.checkCurrent(live, "image") }.isFailure)
    }

    @Test fun sameContentSlotAcrossVariantsRequiresSelectionEvenWithDifferentFilenames() {
        val pack = PspPackage(folder()) { _, _ -> }
        val body = ("\u0000PSPEDAT" + "UP0001-ULUS12345_00-1234567890123456").padEnd(96, ' ')
        pack.add("alpha/one.edat", body.byteInputStream())
        pack.add("beta/two.edat", body.byteInputStream())
        val plan = pack.finish(base())
        val next = plan.toggle("DLC/alpha").toggle("DLC/beta")
        assertEquals(setOf("DLC/beta"), next.enabled)
        assertTrue(!plan.copy(enabled=plan.groups.keys).ready)
    }

    @Test fun largeFolder() = runLarge(false)

    @Test fun largeZip() = runLarge(true)

    @Test fun directoryLaunchRejectsIncompleteAndExternalHandlerLists() {
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("PSP_GAME/USRDIR/test", "payload".byteInputStream())
        assertTrue(!pack.canLaunchDirectory())
        assertThrows(IllegalArgumentException::class.java) { pack.finish(null, DiscMethod.DIRECTORY) }
        assertThrows(IllegalArgumentException::class.java) {
            pack.add("wrapped/.ppsspp-index.lst", "custom index".byteInputStream())
        }
    }

    @Test fun directFolderRetainsLargeFiles() = runLarge(false, true)

    @Test fun directZipRetainsLargeFiles() = runLarge(true, true)

    private fun runLarge(
        zip: Boolean,
        direct: Boolean = false,
    ) {
        val dir = folder()
        val volume = (System.getProperty("cartdeck.psp.fixtureMiB") ?: "4").toLong().coerceIn(1L, 3584L)
        val pack = PspPackage(dir) { _, _ -> }
        val paths =
            linkedMapOf(
                "mod/UMD_DATA.BIN" to "ULUS-12345".toByteArray(),
                "mod/PSP_GAME/PARAM.SFO" to sfo("DISC_ID" to "ULUS12345", "DISC_VERSION" to "1.02"),
                "mod/PSP_GAME/SYSDIR/EBOOT.BIN" to "synthetic".toByteArray(),
                "mod/PSP_GAME/SYSDIR/BOOT.BIN" to "fixture".toByteArray(),
                "mod/PSP_GAME/SYSDIR/.0/hidden.dat" to byteArrayOf(1),
                "mod/PSP_GAME/SYSDIR/menuPSP.bin" to byteArrayOf(2),
            )
        val last = "mod/PSP_GAME/USRDIR/End.dat"
        val payload = "mod/PSP_GAME/USRDIR/Data.bin"
        var left = volume * 1048576 - paths.values.sumOf { it.size } - 3
        val zeros =
            object : java.io.InputStream() {
                override fun read(): Int = if (left-- > 0)0 else -1

                override fun read(
                    b: ByteArray,
                    off: Int,
                    len: Int,
                ): Int {
                    if (left <= 0)return -1
                    val n = minOf(left, len.toLong()).toInt()
                    b.fill(0, off, off + n)
                    left -= n
                    return n
                }
            }
        if (zip) {
            val file = File(dir, "source.zip")
            ZipOutputStream(file.outputStream().buffered()).use { z ->
                z.setLevel(1)
                paths.forEach { (k, v) -> z.item(k, v) }
                z.putNextEntry(ZipEntry(payload))
                zeros.copyTo(z, 131072)
                z.closeEntry()
                z.item(last, byteArrayOf(7, 8, 9))
            }
            file.inputStream().use { pack.add("large.zip", it) }
        } else {
            paths.forEach { (k, v) -> pack.add(k, v.inputStream()) }
            pack.add(payload, zeros)
            pack.add(last, byteArrayOf(7, 8, 9).inputStream())
        }
        if (direct) {
            assertTrue(pack.canLaunchDirectory())
            val plan = pack.finish(null, DiscMethod.DIRECTORY)
            assertEquals(DiscMethod.DIRECTORY, plan.inspection.method)
            val marker = plan.image!!.file
            val disc = PspEdition.discDirectory(dir)
            assertEquals("ULUS12345", PspDisc.read(marker).id)
            assertEquals(volume * MB, disc.walk().filter { it.isFile }.sumOf { it.length() })
            assertTrue(dir.listFiles()!!.none { it.extension == "iso" || it.name.startsWith("part-") })
            val installed = File(folder(), "edition.pspdir")
            marker.copyTo(installed)
            PspDirectory.verify(marker, installed) { _, _ -> }
            val live = PspEdition.discDirectory(installed.parentFile!!)
            assertEquals("fixture", File(live, "PSP_GAME/SYSDIR/BOOT.BIN").readText())
            assertTrue(File(live, "PSP_GAME/SYSDIR/.0/hidden.dat").isFile)
            File(live, ".ppsspp-index.lst").writeText("invalid")
            assertThrows(IllegalStateException::class.java) { PspEdition.discDirectory(installed.parentFile!!) }
            return
        }
        val selected = if (zip)null else base()
        val plan = pack.finish(selected)
        assertEquals(DiscMethod.ASSEMBLE, plan.inspection.method)
        assertEquals(volume * MB, plan.inspection.staged)
        assertEquals(0, plan.overlayCount)
        val image = plan.image!!
        val reviewed = image.file.inputStream().use { PatchInputs.base(image.path, it) { } }
        assertEquals(image.hash, reviewed.sha256)
        assertEquals(image.bytes, reviewed.size)
        assertTrue(dir.listFiles()!!.none { it.name.startsWith("part-") })
        assertEquals(8, plan.assembledCount)
        assertTrue(image.bytes > volume * 1048576)
        assertEquals("ULUS12345", PspDisc.read(image.file).id)
    }

    @Test fun wrappedPartialFolderAndZipAcceptVerifiedEmptyAssetsAlongsideArtwork() {
        val tree = PspPackage(folder()) { _, _ -> }
        tree.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345", "DISC_VERSION" to "1.01").inputStream())
        tree.add("PSP_GAME/SYSDIR/EBOOT.BIN", "boot".byteInputStream())
        tree.add("PSP_GAME/USRDIR/old.bin", "original".byteInputStream())
        tree.add("PSP_GAME/ICON0.PNG", "old".byteInputStream())
        tree.add("UMD_DATA.BIN", "ULUS-12345".byteInputStream())
        val source = tree.finish(null).image!!.file
        val before = source.readBytes()
        val files =
            mapOf(
                "update/PSP_GAME/USRDIR/old.bin" to byteArrayOf(),
                "update/PSP_GAME/USRDIR/empty.bin" to byteArrayOf(),
                "update/PSP_GAME/ICON0.png" to "updated".toByteArray(),
                "update/PSP_GAME/xICON0.png" to "extra".toByteArray(),
            )
        for (zip in listOf(false, true)) {
            val patch = PspPackage(folder()) { _, _ -> }
            if (zip) {
                patch.add("update.zip", archive { files.forEach { (k, v) -> item(k, v) } }.inputStream())
            } else {
                files.forEach { (k, v) -> patch.add(k, v.inputStream(), v.size.toLong()) }
            }
            val plan = patch.finish(source)
            assertEquals(DiscMethod.OVERLAY, plan.inspection.method)
            assertEquals(2, plan.inspection.empty)
            assertEquals(2, plan.additions)
            assertEquals(4, plan.overlayCount)
            assertEquals(PspDisc.read(source), PspDisc.read(plan.image!!.file))
            assertTrue(source.readBytes().contentEquals(before))
        }
    }

    @Test fun overlayEmptyTransitionsAndFullManifest() {
        val tree = PspPackage(folder()) { _, _ -> }
        tree.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345").inputStream())
        tree.add("PSP_GAME/SYSDIR/EBOOT.BIN", "boot".byteInputStream())
        tree.add("PSP_GAME/USRDIR/file.bin", "original".byteInputStream())
        tree.add("PSP_GAME/USRDIR/keep.bin", "keep".byteInputStream())
        val source = tree.finish(null).image!!.file
        val before = source.readBytes()

        fun update(
            image: File,
            add: Boolean,
            value: String,
        ): PspPlan {
            val patch = PspPackage(folder()) { _, _ -> }
            val zip =
                archive {
                    item("wrapper/PSP_GAME/USRDIR/file.bin", value.toByteArray())
                    if (add)item("wrapper/PSP_GAME/USRDIR/new.bin", byteArrayOf())
                    item("PSP/TEXTURES/ULUS12345/skin.png")
                }
            patch.add("mod.zip", zip.inputStream())
            return patch.finish(image)
        }
        val empty = update(source, false, "")
        assertEquals(DiscMethod.OVERLAY, empty.inspection.method)
        assertEquals(1, empty.inspection.empty)
        val grown = update(empty.image!!.file, false, "payload")
        assertTrue(grown.image!!.bytes > empty.image.bytes)
        val combined = update(grown.image.file, true, "")
        assertEquals(1, combined.additions)
        assertEquals(2, combined.inspection.empty)
        val work = folder()
        combined.deploy(work, combined.disc) { _, _ -> }
        val output = combined.image!!
        combined.writeVerification(work, combined.disc, output.file, output.hash, 120, 110)
        val report = File(work, "psp-install-v2").readText()
        assertTrue(report.contains("replaced=1 added=1 empty=2 retained=3"))
        assertTrue(report.contains("manifestFiles=5"))
        assertTrue(report.contains("TEXTURES=1"))
        assertTrue(report.contains(output.hash))
        assertTrue(source.readBytes().contentEquals(before))
    }

    @Test fun mandatoryEmptyAndTruncatedInputsCannotBePublished() {
        for (name in listOf("PSP_GAME/SYSDIR/EBOOT.BIN", "PSP_GAME/PARAM.SFO", "UMD_DATA.BIN")) {
            val p = PspPackage(folder()) { _, _ -> }
            p.add(name, byteArrayOf().inputStream(), 0L)
            assertThrows(IllegalArgumentException::class.java) { p.finish(base()) }
        }
        val p = PspPackage(folder()) { _, _ -> }
        assertThrows(IllegalArgumentException::class.java) {
            p.add("PSP_GAME/SYSDIR/optional", "short".byteInputStream(), 100L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            p.add("PSP_GAME/SYSDIR/unknown", byteArrayOf().inputStream())
        }
    }

    @Test fun bootPairWithBaseNeedsExplicitDecisionWithoutDiscEvidence() {
        val p = PspPackage(folder()) { _, _ -> }
        val original = base()
        p.add("PSP_GAME/SYSDIR/EBOOT.BIN", "boot".byteInputStream())
        p.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345", "DISC_VERSION" to "1.02").inputStream())
        assertTrue(p.needsChoice(original))
        assertThrows(IllegalArgumentException::class.java) { p.finish(original) }
        assertEquals(2, p.finish(original, DiscMethod.OVERLAY).overlayCount)
    }

    @Test fun editedDiscFieldsFollowPspStringBounds() {
        val raw = sfo("DISC_ID" to "ULUS12345", "TITLE" to "Test")
        val table = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        table.putInt(4, 0x100)
        table.putInt(24, 9)
        table.putInt(44, 128)
        val end = table.getInt(12) + 15
        val packed = raw.copyOf(end)
        val result = PspDisc.fromSfo(packed)
        assertEquals("ULUS12345", result.id)
        assertEquals("Test", result.title)
        assertThrows(IllegalArgumentException::class.java) { PspDisc.fromSfo(packed.copyOf(end - 2)) }
        table.putInt(32, -1)
        assertThrows(IllegalArgumentException::class.java) { PspDisc.fromSfo(raw) }
        assertThrows(IllegalArgumentException::class.java) { PspDisc.fromSfo(sfo("DISC_ID" to "A", "DISC_ID" to "B")) }
    }

    @Test fun unsignedExtentAndCapacityBoundary() {
        assertEquals(Int.MIN_VALUE, pspWord(2147483648L))
        assertEquals(-1, pspWord(4294967295L))
        assertThrows(IllegalArgumentException::class.java) { pspWord(PSP_IMAGE_LIMIT) }
        assertThrows(IllegalArgumentException::class.java) { requirePspSpace(folder(), PSP_IMAGE_LIMIT + 2048) }
    }

    @Test fun emptyDirectoriesAndConfirmedEmptyFiles() {
        val pack = PspPackage(folder()) { _, _ -> }
        pack.directory("outer/PSP_GAME/SYSDIR/.0/")
        pack.add("outer/PSP_GAME/SYSDIR/BOOT.BIN", byteArrayOf().inputStream()) { true }
        pack.add("outer/PSP_GAME/SYSDIR/EBOOT.BIN", byteArrayOf(1).inputStream())
        pack.add("outer/PSP_GAME/param.sfo", sfo("DISC_ID" to "ULUS12345").inputStream())
        val image = pack.finish(null).image!!.file
        assertTrue(String(image.readBytes(), Charsets.ISO_8859_1).contains(".0"))
        assertThrows(IllegalArgumentException::class.java) { pack.directory("other/PSP_GAME/") }
    }

    @Test fun nestedDlcNamesStayInsideGameWhenThereIsNoMatchingDiscRoot() {
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("PSP/GAME/ULUS12345/TEXTURES/art.png", byteArrayOf(1).inputStream())
        pack.add("PSP/GAME/ULUS12345/SAVEDATA/item.bin", byteArrayOf(2).inputStream())
        val plan = pack.finish(base())
        assertEquals(setOf("GAME/ULUS12345"), plan.groups.keys)
        assertEquals(2, plan.resources.size)
        assertTrue(plan.availableSaves.isEmpty())
    }

    @Test fun customSaveRequiresApprovalAndNeverOverwritesLiveProgress() {
        val pack = PspPackage(folder()) { _, _ -> }
        val path = "SAVEDATA/MOD_NEW0000"
        val metadata = sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to "MOD_OLD0000")
        pack.add("$path/PARAM.SFO", metadata.inputStream())
        pack.add("$path/SECURE.BIN", "roster".byteInputStream())
        val pending = pack.finish(base("CUSTOM V2")).useBundledSaves()
        assertEquals(mapOf(path to "MOD_OLD0000"), pending.selectedAliases)
        assertTrue(!pending.ready)
        assertThrows(IllegalArgumentException::class.java) { pending.validate(pending.disc) }
        val plan = pending.copy(namesApproved = true)
        assertTrue(plan.ready)
        assertTrue(!plan.toggle(path).toggle(path).ready)
        val work = folder()
        plan.deploy(work, plan.disc) { _, _ -> }
        val stick = folder()
        File(stick, "initial-progress").createNewFile()
        PspEdition.prepare(stick, folder(), work)
        val dest = File(stick, "PSP/$path")
        assertTrue(metadata.contentEquals(File(dest, "PARAM.SFO").readBytes()))
        assertEquals("roster", File(dest, "SECURE.BIN").readText())
        assertTrue(!File(stick, "PSP/SAVEDATA/MOD_OLD0000").exists())
        val used = folder()
        File(used, "PSP/$path").mkdirs()
        val live = File(used, "PSP/$path/SECURE.BIN")
        live.writeText("player")
        PspEdition.prepare(used, folder(), work)
        assertEquals("player", live.readText())
        File(work, "psp-content/PSP/$path/PARAM.SFO").appendBytes(byteArrayOf(0))
        assertThrows(IllegalArgumentException::class.java) { PspEdition.prepare(folder(), folder(), work) }
    }

    @Test fun customNamesCannotBypassRegionalOrPathChecks() {
        for (other in listOf("ULES12345DATA", "../bad", "")) {
            val pack = PspPackage(folder()) { _, _ -> }
            val metadata = sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to other)
            pack.add("SAVEDATA/NEW/PARAM.SFO", metadata.inputStream())
            pack.add("SAVEDATA/NEW/DATA.BIN", "data".byteInputStream())
            assertThrows(IllegalArgumentException::class.java) { pack.finish(base("CUSTOM V2")) }
        }
    }

    @Test fun wrappedGameFolderSeparatesDiscAndAllSiblingResources() {
        val id = "TEST 1234 V2"
        val saves = listOf("TEST_26__V20000", "TEST26_SHW10000", "TEST26_SHW20000")
        val cfg = "_S $id\n_C0 Example\n_L 0x00000000 0x00000000"
        val entries =
            linkedMapOf(
                "Cheats/$id.ini" to cfg.toByteArray(),
                "TEXTURES/$id/Art/.0/kit.png" to byteArrayOf(1),
            )
        for (name in saves) {
            val dir = "SAVEDATA/$name"
            entries["$dir/PARAM.SFO"] = sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to name)
            entries["$dir/ICON0.PNG"] = byteArrayOf(1)
            entries["$dir/SECURE.BIN"] = name.toByteArray()
        }
        entries["PSP_GAME/PARAM.SFO"] = sfo("DISC_ID" to id)
        entries["PSP_GAME/SYSDIR/EBOOT.BIN"] = byteArrayOf(1)
        entries["PSP_GAME/USRDIR/data.bin"] = byteArrayOf(1)
        entries["UMD_DATA.BIN"] = "ULUS-12345".toByteArray()
        for (root in listOf("", "GAME/My game/", "Outer/GAME/My game/")) {
            val pack = PspPackage(folder()) { _, _ -> }
            if (root.startsWith("Outer")) {
                pack.add(
                    "mod.zip",
                    archive {
                        for ((path, bytes) in entries) item(root + path, bytes)
                    }.inputStream(),
                )
            } else {
                for ((path, bytes) in entries) pack.add(root + path, bytes.inputStream())
            }
            val fresh = pack.finish(null, DiscMethod.DIRECTORY).copy(completeConfirmed = true)
            assertEquals(3, fresh.availableSaves.size)
            assertEquals(11, fresh.newCartridge().resources.size)
            assertEquals(2, fresh.resources.size)
            val single = fresh.toggle("SAVEDATA/${saves.first()}")
            assertEquals(5, single.resources.size)
            assertEquals(2, single.toggle("SAVEDATA/${saves.first()}").resources.size)
            val plan = fresh.useBundledSaves()
            assertEquals(11, plan.resources.size)
            val work = folder()
            plan.deploy(work, plan.disc) { _, _ -> }
            val stick = folder()
            assertTrue(PspEdition.prepare(stick, folder(), work))
            assertEquals(cfg, File(stick, "PSP/Cheats/$id.ini").readText())
            assertTrue(File(stick, "PSP/TEXTURES/$id/Art/.0/kit.png").isFile)
            for (name in saves) assertEquals(name, File(stick, "PSP/SAVEDATA/$name/SECURE.BIN").readText())
        }
    }

    @Test fun verifyInstalledTextureReferencesWithoutChangingThePack() {
        val pack = PspPackage(folder()) { _, _ -> }
        val prefix = "TEXTURES/ULUS12345/"
        val index =
            """
            [options]
            hash = quick
            [hashes]
            000000000000000000000001 = Cards/old.png
            000000000000000000000001 = Cards/one.png
            000000000000000000000002 = cards/two.PNG
            000000000000000000000003 = Cards/missing.png
            000000000000000000000004 =
            000000000000000000000006 = Cards/.assets/one.png
            """.trimIndent()
        pack.add(prefix + "textures.ini", index.byteInputStream())
        pack.add(prefix + "Cards/.assets/one.png", "pixel".byteInputStream())
        pack.add(prefix + "Cards/.assets/.private.png", "hidden".byteInputStream())
        pack.add(prefix + "Cards/.assets/trick.png", byteArrayOf(0x7f, 69, 76, 70).inputStream())
        for (name in listOf("Cards/one.png", "Cards/two.png", "000000000000000000000005.png")) {
            pack.add(prefix + name, "image".byteInputStream())
        }
        val plan = pack.finish(base())
        val work = folder()
        plan.deploy(work, plan.disc) { _, _ -> }
        val result = kotlinx.coroutines.runBlocking { verifyPsp(work) }
        assertTrue(result.contains("root · 1"))
        assertTrue(result.contains("2 exact · 1 case differences · 1 missing"))
        assertEquals(2, plan.ignored)
        val nested = File(work, "psp-content/PSP/${prefix}Cards/.assets")
        assertEquals(listOf("one.png"), nested.list()!!.toList())
        assertEquals(index, File(work, "psp-content/PSP/${prefix}textures.ini").readText())
    }

    @Test fun repairCanChooseFolderBeforeAssemblyWithoutReplacingIso() {
        val previous = "edition-old.iso"
        val method =
            kotlinx.coroutines.runBlocking {
                assertEquals(DiscMethod.ASSEMBLE, choosePspLaunch(previous) { DiscMethod.ASSEMBLE })
                assertEquals(DiscMethod.DIRECTORY, choosePspLaunch("original.pspdir") { error("already a folder") })
                choosePspLaunch(previous) { DiscMethod.DIRECTORY }
            }
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("PSP_GAME/PARAM.SFO", sfo("DISC_ID" to "ULUS12345", "TITLE" to "New edition").inputStream())
        pack.add("PSP_GAME/SYSDIR/EBOOT.BIN", "boot".byteInputStream())
        pack.add("PSP_GAME/USRDIR/data.bin", "content".byteInputStream())
        pack.add("UMD_DATA.BIN", "ULUS-12345".byteInputStream())
        pack.add("TEXTURES/ULUS12345/kit.png", "texture".byteInputStream())
        pack.add("TEXTURES/ULUS12345/private.bin", "data".byteInputStream())
        pack.add("TEXTURES/ULUS12345/.hidden.png", "abc".byteInputStream())
        pack.add("TEXTURES/ULUS12345/private.secret", "x".byteInputStream())
        pack.add("private.ini", "x".byteInputStream())
        assertTrue(pack.canLaunchDirectory())
        val plan = pack.finish(null, method)
        assertTrue(plan.needsSeparateFolder(previous))
        assertTrue(!plan.needsSeparateFolder(null))
        assertTrue(!plan.needsSeparateFolder("current.pspdir"))
        assertEquals("New edition · New progress", plan.separateTitle())
        assertEquals(4, plan.assembledCount)
        assertEquals(4, plan.ignored)
        assertEquals(9L, plan.inspection.skippedBytes)
        assertEquals(4, plan.inspection.skipped.values.sum())
        assertEquals(1, plan.inspection.skipped["texture-bin"])
        val work = folder()
        val marker = plan.image!!
        plan.writeVerification(work, plan.disc, marker.file, marker.hash, 0, 0)
        val report = File(work, "psp-install-v2").readText()
        assertTrue(report.contains("media=folder"))
        assertTrue(report.contains("ignored=4 skippedBytes=9"))
        assertTrue(report.contains("texture-other=1"))
        assertTrue(!report.contains("private") && !report.contains("secret"))
    }

    @Test fun customDiscIdUsesReservedFieldAndPreservesSpacesForResources() {
        val id = "TEST 1234 V2"
        val raw = sfo("DISC_VERSION" to "    ", "DISC_ID" to id)
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(40, 10)
        b.putInt(44, 16)
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("PSP_GAME/PARAM.SFO", raw.inputStream())
        pack.add("PSP_GAME/SYSDIR/EBOOT.BIN", "boot".byteInputStream())
        pack.add("PSP_GAME/USRDIR/data.bin", "data".byteInputStream())
        pack.add("UMD_DATA.BIN", "ULUS-12345".byteInputStream())
        pack.add("PSP/TEXTURES/$id/kit.png", "art".byteInputStream())
        val cfg = "_S $id\n_C0 Example\n_L 0x00000000 0x00000000"
        pack.add("CHEATS/$id.ini", cfg.byteInputStream())
        val plan = pack.finish(null, DiscMethod.DIRECTORY).copy(completeConfirmed = true)
        assertEquals(id, plan.disc.id)
        assertEquals(null, plan.disc.version)
        val work = folder()
        plan.deploy(work, plan.disc) { _, _ -> }
        val stick = folder()
        assertTrue(PspEdition.prepare(stick, folder(), work))
        assertEquals(cfg, File(stick, "PSP/Cheats/$id.ini").readText())
        assertEquals("art", File(stick, "PSP/TEXTURES/$id/kit.png").readText())
        b.putInt(44, 11)
        assertThrows(IllegalArgumentException::class.java) { PspDisc.fromSfo(raw) }
    }

    @Test fun configBoundToDiscEditionAndPlayer() {
        val data = "_S ULUS-12345\n_C0 Synthetic\n_L 0x00000000 0x00000000"
        val pack = PspPackage(folder()) { _, _ -> }
        pack.add("PSP/CHEATS/ULUS12345.ini", data.byteInputStream())
        val plan = pack.finish(base())
        val dir = folder()
        plan.deploy(dir, plan.disc) { _, _ -> }
        val one = folder()
        val two = folder()
        PspEdition.prepare(one, two, dir)
        PspEdition.prepare(two, one, dir)
        val path = "PSP/Cheats/ULUS12345.ini"
        val first = File(one, path)
        assertEquals(data, first.readText())
        first.writeText("player edit")
        assertEquals(data, File(two, path).readText())
        assertEquals(data, File(dir, "psp-content/$path").readText())
        File(dir, "psp-disabled").createNewFile()
        PspEdition.prepare(one, two, dir)
        assertTrue(!first.exists())
        File(dir, "psp-disabled").delete()
        PspEdition.prepare(one, two, dir)
        assertEquals("player edit", first.readText())
        assertThrows(IllegalArgumentException::class.java) { pack.add("ULES12345.ini", data.byteInputStream()) }
    }

    @Test fun newRosterSelectionAndSameSlotVariants() {
        val slot = "ULUS12345ROSTER"

        fun pack(vararg variants: String): PspPlan {
            val pkg = PspPackage(folder()) { _, _ -> }
            for (v in variants) {
                pkg.add(
                    "$v/SAVEDATA/$slot/PARAM.SFO",
                    sfo("CATEGORY" to "MS", "SAVEDATA_DIRECTORY" to slot).inputStream(),
                )
                pkg.add("$v/SAVEDATA/$slot/DATA.BIN", v.byteInputStream())
            }
            pkg.add("TEXTURES/ULUS12345/kit.png", "texture".byteInputStream())
            return pkg.finish(base()).newCartridge()
        }
        val one = pack("Roster")
        assertTrue(one.includeSave && one.ready)
        assertEquals(1, one.copy(includeSave = false).resources.size)
        val several = pack("A", "B")
        assertTrue(several.needsSaveChoice && !several.ready)
        assertTrue(several.copy(includeSave = false).ready)
        val chosen = several.toggle(several.availableSaves.first()).toggle(several.availableSaves.last())
        assertTrue(chosen.ready)
        val target = folder()
        chosen.deploy(target, chosen.disc) { _, _ -> }
        assertEquals("B", File(target, "psp-content/PSP/SAVEDATA/$slot/DATA.BIN").readText())
    }

    @Test fun hashedTeamOverlayProjectsOnlyAfterConfirmationAndRestores() {
        val disc = "ULUS12345"
        val leaf = "0123456789abcdef00000000.png"
        val pkg = PspPackage(folder()) { _, _ -> }
        pkg.add("TEXTURES/$disc/$leaf", "base".byteInputStream())
        pkg.add("TEXTURES/$disc/untouched.png", "keep".byteInputStream())
        val plan = pkg.finish(base())
        val dir = folder()
        plan.deploy(dir, plan.disc) { _, _ -> }
        val stick = folder()
        val owner = folder()
        val live = File(stick, "PSP/SAVEDATA/franchise/progress")
        live.parentFile!!.mkdirs()
        live.writeText("season")
        val view = File(stick, "PSP/TEXTURES/$disc/$leaf")
        val original = File(dir, "psp-content/PSP/TEXTURES/$disc/$leaf")
        val packs = PspTexturePacks(stick, dir)
        val importer = PspPackage(folder()) { _, _ -> }
        importer.textureImport(disc)
        val png = byteArrayOf(-119, 80, 78, 71)
        importer.add(
            "Alternates.zip",
            archive {
                item("2026/Team A/$leaf", png + 1)
                item("2026/Team B/$leaf", png + 2)
            }.inputStream(),
        )
        val teams = importer.textureGroups().map { (name, files) -> packs.install(name, files) }
        assertEquals(2, teams.size)
        for ((n, id) in teams.withIndex()) {
            val warning = checkNotNull(packs.setEnabled(id, true))
            assertEquals(1, warning.count)
            assertTrue(!packs.list().single { it.id==id }.active)
            packs.setEnabled(id, true, warning.token)
            PspEdition.prepare(stick, owner, dir)
            assertEquals(n + 1, view.readBytes().last().toInt())
            assertEquals("base", original.readText())
            assertEquals("keep", File(view.parentFile, "untouched.png").readText())
        }
        val other = folder()
        PspEdition.prepare(other, owner, dir)
        assertEquals("base", File(other, "PSP/TEXTURES/$disc/$leaf").readText())
        packs.remove(teams.last())
        PspEdition.prepare(stick, owner, dir)
        assertEquals(1, view.readBytes().last().toInt())
        packs.setEnabled(teams.first(), false)
        PspEdition.prepare(stick, owner, dir)
        assertEquals("base", view.readText())
        assertEquals("season", live.readText())
    }
}
