package com.swordfish.lemuroid.app.shared.game.vita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VitaGameDataTest {
    @get:Rule
    val temp = TemporaryFolder()
    private val id = "DDIV00001"
    private val root get() = temp.root.canonicalFile
    private val app get() = File(root, "cartdeck/vita-owner/vita/ux0/app/$id")
    private val media get() = File(app, "Media")

    @Test fun saveRemovalIsOptInScopedAndReversibleUntilCommit() =
        kotlinx.coroutines.runBlocking {
            prepare()

            fun slot(user: String) =
                app.parentFile!!.parentFile!!.resolve("user/$user/savedata/$id/slot").apply {
                    parentFile!!.mkdirs()
                    writeText(user)
                }
            val first = slot("00")
            val second = slot("01")
            assertEquals(listOf("00", "01"), VitaTitleFiles.saveUsers(root, id))
            assertTrue(runCatching { VitaTitleFiles.remove(root, id, "00") { error("busy") } }.isFailure)
            assertEquals("00", first.readText())
            assertTrue(app.exists())
            VitaTitleFiles.remove(root, id, "00") {}
            assertFalse(first.exists())
            assertEquals("01", second.readText())
            assertFalse(app.exists())
        }

    @Test
    fun managedMediaReplacementRespectsOwnerEditsAndUpdatedInventory() {
        prepare()
        install(zip("Media/level"))

        fun update(value: String) {
            val source = temp.newFile()
            ZipOutputStream(source.outputStream()).use {
                it.putNextEntry(ZipEntry("Media/level"))
                it.write(value.toByteArray())
            }
            VitaGameData.install(root, id, source, "Media.zip", "Media", replaceMedia = true) { _, _ -> }
        }
        update("revision")
        val file = media.resolve("level")
        assertEquals("revision", file.readText())
        file.writeText("owner")
        assertThrows(IllegalArgumentException::class.java) { update("revision two") }
        assertEquals("owner", file.readText())
        file.writeText("revision")
        update("revision three")
        assertEquals("revision three", file.readText())
    }

    @Test
    fun nativeArchiveChecksDifferentiateGameDataDumpTypeAndMissingExecutable() {
        fun issue(vararg entries: String) = VitaTitleFiles.archiveIssue(zip(*entries))
        assertTrue("Vitamin" in requireNotNull(issue("sce_module/steroid.suprx")))
        assertTrue("param.sfo" in requireNotNull(issue("Media/level")))
        assertTrue("eboot.bin" in requireNotNull(issue("sce_sys/param.sfo")))
        assertEquals(null, issue("sce_sys/param.sfo", "eboot.bin"))
    }

    @Test
    fun uninstallStagesTitleUpdatesAndAddonsWithApplication() =
        kotlinx.coroutines.runBlocking {
            prepare()
            val ux = app.parentFile!!.parentFile!!
            val extra = listOf("patch", "appmeta", "addcont").map { ux.resolve("$it/$id").apply { mkdirs() } }
            val unrelated = ux.resolve("patch/OTHER0001").apply { mkdirs() }
            assertTrue(
                runCatching { VitaTitleFiles.remove(root, id, removeExtras = true) { error("rollback") } }.isFailure,
            )
            assertTrue(extra.all { it.isDirectory })
            VitaTitleFiles.remove(root, id, removeExtras = true) {}
            assertFalse(extra.any { it.exists() })
            assertTrue(unrelated.isDirectory)
        }

    @Test
    fun onlyReleaseModulesAreAcceptedAndShaderReplacementMustBeExplicit() {
        val deps = VitaDependencies
        val header = ByteArray(52)
        byteArrayOf(83, 67, 69, 0).copyInto(header)
        deps.change(root, deps.shader, header.inputStream(), false)
        val changed = header + byteArrayOf(4)
        assertThrows(
            IllegalArgumentException::class.java,
        ) { deps.change(root, deps.shader, changed.inputStream(), false) }
        deps.change(root, deps.shader, changed.inputStream(), true)
        assertTrue(root.resolve(deps.shader.path).readBytes().contentEquals(changed))
        assertThrows(
            IllegalArgumentException::class.java,
        ) { deps.change(root, deps.shader, ByteArray(52).inputStream(), true) }
        assertTrue(deps.valid(root, deps.shader))
        for (plugin in listOf(deps.bridge, deps.fix)) {
            assertThrows(
                IllegalArgumentException::class.java,
            ) { deps.change(root, plugin, header.inputStream(), false) }
            assertFalse(root.resolve(plugin.path).exists())
        }
        deps.change(root, deps.shader, null, true)
        assertFalse(root.resolve(deps.shader.path).exists())
    }

    @Test
    fun protectExternalConfigurationAndRejectConflictingFilePlugins() {
        val tai = root.resolve("ux0/tai").apply { mkdirs() }
        val config = tai.resolve("config.txt")
        val content = "*KERNEL\nux0:tai/fd_fix.skprx\nux0:tai/rePatch.skprx\n"
        config.writeText(content)
        tai.resolve("fd_fix.skprx").writeText("external")
        tai.resolve("rePatch.skprx").writeText("external")
        val list = VitaGameData.requirements(root, VitaGameData.GTA)
        assertFalse(list.single { it.name.startsWith("fd_fix") }.available)
        VitaDependencies.prepare(root, id)
        assertEquals(content, config.readText())
    }

    private fun prepare() {
        app.mkdirs()
        File(app, "eboot.bin").writeText("vpk")
    }

    private fun zip(vararg paths: String): File {
        val result = temp.newFile()
        ZipOutputStream(result.outputStream()).use { out ->
            paths.forEach { path ->
                out.putNextEntry(ZipEntry(path))
                out.write("data".toByteArray())
                out.closeEntry()
            }
        }
        return result
    }

    private fun install(source: File) = VitaGameData.install(root, id, source, "Media.zip", "Media") { _, _ -> }

    @Test
    fun installedVpkAcceptsWrappedFlatAndTitlePrefixedMediaWithoutNesting() {
        prepare()
        val save = File(app.parentFile!!.parentFile, "user/00/savedata/$id/progress")
        save.parentFile!!.mkdirs()
        save.writeText("keep")
        for (prefix in listOf("Media/", "", "$id/Media/", "Media/Media/")) {
            val plan = install(zip("${prefix}images/background.png", "${prefix}music/intro.ogg"))
            assertEquals(2, plan.count)
            assertEquals("data", File(media, "music/intro.ogg").readText())
            assertFalse(File(media, "Media").exists())
        }
        assertEquals("vpk", File(app, "eboot.bin").readText())
        assertEquals("keep", save.readText())
    }

    @Test fun mediaArchiveWithVitaRootUsesOnlyTheSelectedTitle() {
        prepare()
        val plan = install(zip("ux0/app/$id/Media/Audio/test.ogg"))
        assertEquals("Media", plan.folder)
        assertEquals("data", media.resolve("Audio/test.ogg").readText())
        assertTrue(VitaGameData.verify(root.resolve("cartdeck/vita-owner/vita"), id).contains("readable"))
        assertThrows(IllegalArgumentException::class.java) { install(zip("ux0/app/ABCD12345/Media/x")) }
        assertThrows(IllegalArgumentException::class.java) { install(zip("Media/kubridge.skprx")) }
    }

    @Test fun gtasaRestrictsTheLibraryToItsOwnDataFolderAndChecksDependenciesSeparately() {
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val gta = VitaGameData.GTA
        vita.resolve("ux0/app/$gta").mkdirs()
        vita.resolve("ux0/app/$gta/eboot.bin").writeText("vpk")
        val archive = temp.newFile()
        val header = ByteArray(52)
        byteArrayOf(127, 69, 76, 70, 1, 1, 1).copyInto(header)
        header[16] = 3
        header[18] = 40
        ZipOutputStream(archive.outputStream()).use {
            it.putNextEntry(ZipEntry("gtasa/libGTASA.so"))
            it.write(header)
            it.closeEntry()
        }
        assertThrows(IllegalArgumentException::class.java) { VitaGameData.inspect(archive, "data.zip", id) }
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.install(root, gta, archive, "data.zip", "Media") { _, _ -> }
        }
        VitaGameData.install(root, gta, archive, "data.zip", "gtasa", true) { _, _ -> }
        assertTrue(vita.resolve("ux0/data/gtasa/libGTASA.so").isFile)
        val issue = requireNotNull(VitaGameData.launchIssue(vita, gta))
        assertTrue("kubridge.skprx" in issue)
        assertFalse("libGTASA.so" in issue)
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.inspect(zip("gtasa/libGTASA.so"), "data.zip", gta)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.inspect(zip("gtasa/kubridge.skprx"), "data.zip", gta)
        }
    }

    @Test
    fun gtaImportSelectsOnlyArmv7AndAssetsFromAndroidPackage() {
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val gta = VitaGameData.GTA
        vita.resolve("ux0/app/$gta").mkdirs()
        vita.resolve("ux0/app/$gta/eboot.bin").writeText("vpk")
        val apk = temp.newFile()
        val header = ByteArray(52)
        byteArrayOf(127, 69, 76, 70, 1, 1, 1).copyInto(header)
        header[16] = 3
        header[18] = 40
        ZipOutputStream(apk.outputStream()).use { out ->
            for (name in listOf(
                "lib/armeabi-v7a/libGTASA.so",
                "lib/arm64-v8a/libGTASA.so",
                "classes.dex",
                "assets/data/map",
            )) {
                out.putNextEntry(ZipEntry(name))
                out.write(header)
                out.closeEntry()
            }
        }
        assertThrows(IllegalArgumentException::class.java) { VitaGameData.inspect(apk, "game.apk", id) }
        val plan = VitaGameData.install(root, gta, apk, "game.apk", "gtasa", true) { _, _ -> }
        assertEquals(2, plan.count)
        val data = vita.resolve("ux0/data/gtasa")
        assertTrue(data.resolve("libGTASA.so").isFile)
        assertTrue(data.resolve("data/map").isFile)
        assertFalse(data.resolve("classes.dex").exists())
        assertFalse(data.resolve("lib").exists())
        val obb = zip("audio/clip")
        assertThrows(IllegalArgumentException::class.java) { VitaGameData.inspect(obb, "unrelated.obb", gta) }
        val name = "main.8.com.rockstargames.gtasa.obb"
        VitaGameData.install(root, gta, obb, name, "gtasa", true) { _, _ -> }
        assertTrue(data.resolve("audio/clip").isFile)
    }

    @Test
    fun dependencyManagerSeparatesFileReadinessFromKernelConfiguration() {
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val tai = vita.resolve("ux0/tai").apply { mkdirs() }
        tai.resolve("config.txt").writeText("*KERNEL\nux0:tai/rePatch.skprx\n")
        val missing = VitaGameData.requirements(vita, VitaGameData.GTA)
        assertFalse(missing.single { it.name.startsWith("fd_fix") }.available)
        tai.resolve("rePatch.skprx").writeText("fixture")
        val present = VitaGameData.requirements(vita, VitaGameData.GTA)
        assertTrue(present.single { it.name.startsWith("fd_fix") }.available)
        assertFalse(present.single { it.name == "kubridge.skprx" }.canImport)
        assertTrue(present.single { it.name == "libshacccg.suprx" }.canImport)
    }

    @Test
    fun shaderImportIsScopedIdempotentAndDoesNotReplaceExistingFiles() {
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val header = ByteArray(52)
        byteArrayOf(83, 67, 69, 0).copyInto(header)
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.importShader(vita, "kubridge.skprx", header.inputStream())
        }
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.importShader(vita, "libshacccg.suprx", ByteArray(52).inputStream())
        }
        repeat(2) { VitaGameData.importShader(vita, "libshacccg.suprx", header.inputStream()) }
        val shader = vita.resolve("ux0/data/libshacccg.suprx")
        assertTrue(shader.readBytes().contentEquals(header))
        val different = header.copyOf().also { it[51] = 1 }
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.importShader(vita, "libshacccg.suprx", different.inputStream())
        }
        assertTrue(shader.readBytes().contentEquals(header))
        assertTrue(VitaGameData.requirements(vita, VitaGameData.GTA).single { it.canImport }.available)
        assertFalse(vita.resolve("ux0/tai").exists())
    }

    @Test
    fun guidedUninstallRemovesOnlyUnchangedExclusiveSharedImports() {
        prepare()
        VitaGameData.install(root, id, zip("$id/asset.bin", "$id/user.cfg"), "data.zip", id, true) { _, _ -> }
        val data = root.resolve("cartdeck/vita-owner/vita/ux0/data/$id")
        data.resolve("user.cfg").writeText("changed")
        data.resolve("custom.bin").writeText("untracked")
        val other = root.resolve("cartdeck/vita-assets/ABCD12345/data/$id")
        other.parentFile!!.mkdirs()
        other.writeText("another title claims this folder")
        assertEquals(0, VitaGameData.removeSharedImports(root, id, ""))
        assertTrue(data.resolve("asset.bin").isFile)
        other.delete()
        assertEquals(1, VitaGameData.removeSharedImports(root, id, ""))
        assertFalse(data.resolve("asset.bin").exists())
        assertEquals("changed", data.resolve("user.cfg").readText())
        assertEquals("untracked", data.resolve("custom.bin").readText())
        assertTrue(app.isDirectory)
    }

    @Test
    fun repairAddsOnlyMissingFilesAndRefusesConflictingData() {
        prepare()
        install(zip("a"))
        File(media, "custom").writeText("owner")
        install(zip("a", "b"))
        assertEquals("data", File(media, "b").readText())
        assertThrows(IllegalArgumentException::class.java) { install(zip("new", "custom")) }
        assertFalse(File(media, "new").exists())
        assertEquals("owner", File(media, "custom").readText())
    }

    @Test
    fun invalidOrWrongTitleAndArchivePathsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { install(zip("a")) }
        prepare()
        for (name in listOf(
            "../a", "/a", "A/../../b", "a\\b", "ux0:app/file", "sce_sys/icon.png",
            "OTHER0001/eboot.bin", "ABCD00002/Media/x", "a.suprx",
        )) {
            assertThrows(IllegalArgumentException::class.java) { install(zip(name)) }
        }
        assertThrows(IllegalArgumentException::class.java) { install(zip("a", "A")) }
        for (path in listOf("..", "Media/Media", "sce_sys", "eboot.bin", "/absolute")) {
            assertThrows(IllegalArgumentException::class.java) { VitaGameData.folder(path) }
        }
        assertFalse(media.exists())
    }

    @Test
    fun damagedCrcCannotPublishAnOtherwiseReadableArchive() {
        prepare()
        val source = zip("asset.png")
        val bytes = source.readBytes()
        val start =
            (0..bytes.size - 4).first { offset ->
                bytes.copyOfRange(offset, offset + 4).contentEquals(byteArrayOf(0x50, 0x4b, 1, 2))
            }
        bytes[start + 16] = (bytes[start + 16].toInt() xor 1).toByte()
        source.writeBytes(bytes)
        assertThrows(Exception::class.java) { install(source) }
        assertFalse(media.exists())
    }

    @Test
    fun cancellationLeavesExistingDataAndNoPartialFiles() {
        prepare()
        install(zip("a"))
        assertThrows(IllegalStateException::class.java) {
            VitaGameData.install(root, id, zip("b", "c"), "Media.zip", "Media") { _, _ -> error("interrupted") }
        }
        assertEquals(listOf("a"), media.list()!!.toList())
        install(zip("a", "b"))
        assertTrue(File(media, "b").isFile)
    }

    @Test
    fun processDeathBetweenRenamesRollsBackBeforeLaunch() {
        prepare()
        install(zip("a"))
        val dir = File(root, "cartdeck/vita-data-install/$id")
        dir.mkdirs()
        File(dir, "destination").writeText("Media")
        assertTrue(media.renameTo(File(dir, "previous")))
        File(dir, "incoming").mkdir()
        VitaGameData.recover(root, id)
        assertEquals("data", File(media, "a").readText())
        assertFalse(dir.exists())
    }

    @Test
    fun symlinksCannotRedirectAnInstall() {
        prepare()
        val other = temp.newFolder()
        Files.createSymbolicLink(media.toPath(), other.toPath())
        assertThrows(IllegalArgumentException::class.java) { install(zip("x")) }
        assertFalse(File(other, "x").exists())
    }

    @Test
    fun independentHomebrewFolderAndManualDestinationAreRespected() {
        prepare()
        var total = 0L
        VitaGameData.install(root, id, zip("game/data/sound.ogg"), "download.zip", "game") { done, _ ->
            total = done
        }
        assertEquals(4L, total)
        assertEquals("data", File(app, "game/data/sound.ogg").readText())
    }

    @Test
    fun potatoomDataRetainsDemoAndConfigurationInRegisteredDirectory() {
        prepare()
        val archive = zip("dhewm3/demo/demo00.pk4", "dhewm3/base/DoomConfig.cfg")
        val data = app.parentFile!!.parentFile!!.resolve("data")
        val folder = data.resolve("dhewm3")
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.install(root, id, archive, "dhewm3.zip", "dhewm3", true, "Another port") { _, _ -> }
        }
        assertThrows(IllegalArgumentException::class.java) {
            VitaGameData.install(root, id, archive, "dhewm3.zip", "system", true, "Potatoom") { _, _ -> }
        }
        repeat(2) {
            VitaGameData.install(root, id, archive, "dhewm3.zip", "dhewm3", true, "Potatoom") { _, _ -> }
        }
        assertEquals("data", folder.resolve("demo/demo00.pk4").readText())
        assertEquals("data", folder.resolve("base/DoomConfig.cfg").readText())
        assertFalse(folder.resolve("dhewm3").exists())
        assertTrue("Missing" in VitaGameData.dependency(root))
        data.resolve("libshacccg.suprx").writeText("fixture")
        assertTrue("found" in VitaGameData.dependency(root))
    }

    @Test
    fun repairUninstallAndReinstallKeepSavedataAndUnrelatedGames() =
        kotlinx.coroutines.runBlocking {
            prepare()
            install(zip("Media/music.ogg"))
            val save = app.parentFile!!.parentFile!!.resolve("user/00/savedata/$id/slot")
            save.parentFile!!.mkdirs()
            save.writeText("progress")
            val other = app.parentFile!!.resolve("SNAKE0001/eboot.bin")
            other.parentFile!!.mkdirs()
            other.writeText("untouched")
            assertFalse(
                VitaTitleFiles.replace(root, id) {
                    app.mkdirs()
                    app.resolve("partial").writeText("failed")
                    false
                },
            )
            assertEquals("vpk", app.resolve("eboot.bin").readText())
            assertFalse(app.resolve("partial").exists())
            assertTrue(
                VitaTitleFiles.replace(root, id) {
                    prepare()
                    true
                },
            )
            assertEquals("data", media.resolve("music.ogg").readText())
            assertTrue(runCatching { VitaTitleFiles.remove(root, id) { error("catalogue busy") } }.isFailure)
            assertEquals("data", media.resolve("music.ogg").readText())
            VitaTitleFiles.remove(root, id) {}
            assertFalse(app.exists())
            prepare()
            install(zip("Media/Media/music.ogg"))
            assertEquals("data", media.resolve("music.ogg").readText())
            assertEquals("progress", save.readText())
            assertEquals("untouched", other.readText())
        }

    @Test
    fun replacementBoundToSfoAndInterruptedPublishRevertsToOldTitle() {
        prepare()
        val data = java.nio.ByteBuffer.allocate(72).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.putInt(0x46535000).putInt(0x101).putInt(36).putInt(48).putInt(1)
        data.putShort(0).putShort(0x204).putInt(10).putInt(12).putInt(0)
        data.put("TITLE_ID".toByteArray())
        data.position(48)
        data.put(id.toByteArray())
        val archive = temp.newFile()
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("sce_sys/param.sfo"))
            zip.write(data.array())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("eboot.bin"))
            zip.write(1)
            zip.closeEntry()
        }
        assertEquals(id, VitaTitleFiles.packageId(archive, false))
        assertEquals(null, VitaTitleFiles.packageId(zip("../other", "eboot.bin"), false))
        val stage = File(root, "cartdeck/vita-title-maintenance").apply { mkdirs() }
        stage.resolve("title").writeText(id)
        check(app.renameTo(stage.resolve("previous")))
        app.mkdir()
        app.resolve("partial").writeText("incomplete")
        VitaTitleFiles.recover(root)
        assertEquals("vpk", app.resolve("eboot.bin").readText())
        assertFalse(app.resolve("partial").exists())
    }

    @Test
    fun removingMediaPreservesExistingChangedAndUserFiles() {
        prepare()
        media.mkdir()
        media.resolve("old.png").writeText("data")
        install(zip("Media/old.png", "Media/music.ogg", "Media/menu.png", "Media/user.cfg"))
        media.resolve("menu.png").writeText("user version")
        assertEquals(1, VitaGameData.removeAssets(root, id, "Media", false, "Double Dragon IV"))
        assertFalse(media.resolve("music.ogg").exists())
        assertEquals("user version", media.resolve("menu.png").readText())
        assertEquals("data", media.resolve("old.png").readText())
        assertEquals("data", media.resolve("user.cfg").readText())
    }

    @Test fun sonicProfileUsesSharedDataAndRejectsMissingOrUnrelatedAssets() {
        prepare()
        val sonic = "Sonic Mania"
        val archive = zip("SonicMania/Data.rsdk")
        val plan = VitaGameData.inspect(archive, "data.zip", id, sonic)
        assertEquals("SonicMania", plan.folder)
        assertTrue(runCatching { VitaGameData.inspect(zip("Mania/Settings.ini"), "data.zip", id, sonic) }.isFailure)
        VitaGameData.install(root, id, archive, "data.zip", plan.folder, true, sonic) { _, _ -> }
        val vita = root.resolve("cartdeck/vita-owner/vita")
        assertTrue(VitaGameData.setupStatus(vita, id, sonic).dataReadable)
        assertTrue(vita.resolve("ux0/data/SonicMania/Data.rsdk").delete())
        assertFalse(VitaGameData.setupStatus(vita, id, sonic).dataReadable)
    }

    @Test fun oneSurvivingFileDoesNotProveCompleteMedia() {
        prepare()
        install(zip("Media/a", "Media/b"))
        assertTrue(media.resolve("b").delete())
        assertTrue(VitaGameData.setupStatus(root.resolve("cartdeck/vita-owner/vita"), id).needsData)
    }

    private fun bundle(vararg files: Pair<String, ByteArray>): File =
        temp.newFile().also { file ->
            ZipOutputStream(file.outputStream()).use { out ->
                for ((name, bytes) in files) {
                    out.putNextEntry(ZipEntry(name))
                    out.write(bytes)
                    out.closeEntry()
                }
            }
        }

    @Test fun portRecipePreservesNestedArchiveAndUserDirectory() {
        val title = "STUX00001"
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val application = vita.resolve("ux0/app/$title")
        application.mkdirs()
        application.resolve("eboot.bin").writeText("application")
        val data = vita.resolve("ux0/data/supertux2")
        data.resolve("user").mkdirs()
        val progress = data.resolve("user/profile")
        progress.writeText("progress")
        assertTrue(VitaGameData.setupStatus(vita, title).needsData)
        assertTrue(runCatching { VitaDependencies.prepare(vita, title) }.isFailure)
        val inner = zip("levels/main", "images/character").readBytes()
        val outer = bundle("release/supertux2/data.zip" to inner)
        val plan = VitaGameData.inspect(outer, "release.zip", title)
        assertEquals("supertux2", plan.folder)
        assertTrue(plan.shared)

        fun installSet(source: File) =
            VitaGameData.install(
                root,
                title,
                source,
                "release.zip",
                plan.folder,
                true,
                replaceMedia = true,
            ) { _, _ -> }
        assertTrue(runCatching { installSet(zip("data.zip")) }.isFailure)
        assertTrue(runCatching { installSet(bundle("data.zip" to zip("other").readBytes())) }.isFailure)
        repeat(2) {
            installSet(outer)
            VitaGameData.recover(root, title)
            assertTrue(data.resolve("data.zip").readBytes().contentEquals(inner))
            assertTrue(VitaGameData.setupStatus(vita, title).dataReadable)
            VitaDependencies.prepare(vita, title)
        }
        assertTrue(runCatching { installSet(bundle("data.zip" to inner, "user/profile" to inner)) }.isFailure)
        assertEquals(1, VitaGameData.removeSharedImports(root, title, ""))
        assertTrue(VitaGameData.setupStatus(vita, title).needsData)
        assertEquals("progress", progress.readText())
    }

    @Test fun arbitraryGuestRootsAreExclusiveAndRecoverable() {
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val first = "TEST00001"
        val second = "TEST00002"
        for (title in listOf(first, second)) {
            val application = vita.resolve("ux0/app/$title")
            application.mkdirs()
            application.resolve("eboot.bin").writeText("app")
        }
        val source = zip("bundle/ux0/data/MixedCase/files/level")
        val plan = VitaGameData.inspect(source, "x.zip", first)
        assertTrue(plan.shared)
        assertEquals("MixedCase", plan.folder)

        fun publish(title: String) = VitaGameData.install(root, title, source, "x.zip", plan.folder, true) { _, _ -> }
        publish(first)
        val dir = vita.resolve("ux0/data/MixedCase")
        val file = dir.resolve("files/level")
        assertEquals("data", file.readText())
        assertTrue(runCatching { publish(second) }.isFailure)
        assertTrue(runCatching { VitaGameData.removeAssets(root, second, plan.folder, true, "") }.isFailure)
        val pending = root.resolve("cartdeck/vita-data-install/$first")
        pending.mkdirs()
        pending.resolve("destination").writeText(plan.folder)
        pending.resolve("shared").createNewFile()
        pending.resolve("publish").createNewFile()
        val index = root.resolve("cartdeck/vita-assets/$first/data/MixedCase")
        assertTrue(index.renameTo(pending.resolve("assets")))
        VitaGameData.recover(root, first)
        assertTrue(index.isFile)
        file.writeText("personal")
        assertEquals(0, VitaGameData.removeSharedImports(root, first, ""))
        assertEquals("personal", file.readText())
        val appData = zip("release/ux0/app/$first/Textures/pack/a.png")
        val mapped = VitaGameData.inspect(appData, "a.zip", first)
        assertFalse(mapped.shared)
        VitaGameData.install(root, first, appData, "a.zip", mapped.folder) { _, _ -> }
        assertTrue(vita.resolve("ux0/app/$first/Textures/pack/a.png").isFile)
        for (path in listOf(
            "ux0/user/00/save",
            "ux0/app/$second/textures/img",
            "ux0/data/../app/x",
            "ux0/data/tai/a",
            "ux0/data/ok/a.self",
        )) {
            assertTrue(runCatching { VitaGameData.inspect(zip(path), "a.zip", first) }.isFailure)
        }
    }

    @Test fun bundleRefusesAmbiguousApplicationsAndDoesNotExpandData() {
        val bytes = java.nio.ByteBuffer.allocate(80).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bytes.putInt(0, 0x46535000)
        bytes.putInt(8, 36)
        bytes.putInt(12, 52)
        bytes.putInt(16, 1)
        bytes.putInt(24, 10)
        bytes.position(36)
        bytes.put("TITLE_ID".toByteArray())
        bytes.position(52)
        bytes.put("STUX00001".toByteArray())
        val vpk = bundle("sce_sys/param.sfo" to bytes.array(), "eboot.bin" to byteArrayOf(1))
        assertEquals(null, VitaPortBundle.split(vpk, temp.newFolder()) {})
        val inner = zip("levels/test", "images/test")
        val combined = bundle("set/test.vpk" to vpk.readBytes(), "set/supertux2/data.zip" to inner.readBytes())
        val pair = requireNotNull(VitaPortBundle.split(combined, temp.newFolder()) {})
        assertEquals("STUX00001", VitaTitleFiles.packageId(pair.first, false))
        assertTrue(VitaGameData.inspect(pair.second.single(), "bundle.zip", "STUX00001").shared)
        for (bad in listOf(zip("one.vpk", "two.vpk"), zip("broken.vpk"), zip("../one.vpk"), zip("one.zip"))) {
            assertTrue(runCatching { VitaPortBundle.split(bad, temp.newFolder()) {} }.isFailure)
        }
    }

    @Test fun privateProgressBesideImportedMediaSurvivesRemoval() =
        kotlinx.coroutines.runBlocking {
            prepare()
            install(zip("Media/assets", "Media/options.ini"))
            media.resolve("unusual").writeText("my save")
            VitaTitleFiles.remove(root, id) {}
            prepare()
            assertEquals(0, VitaGameData.restoreLocal(root, id))
            assertFalse(media.resolve("assets").exists())
            assertEquals("my save", media.resolve("unusual").readText())
            assertTrue(media.resolve("options.ini").isFile)
            assertEquals(0, VitaGameData.restoreLocal(root, id))
        }

    @Test fun generalPortsRespectCaseAndNestedModFolders() {
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val title = "PORT00005"
        val game = vita.resolve("ux0/app/$title")
        game.mkdirs()
        game.resolve("eboot.bin").writeText("application")
        for ((entry, folder) in listOf(
            "openttd/baseset/base.grf" to "openttd",
            "OtherPort/data/textures/tile.png" to "OtherPort",
            "release/data/chocolate/iwads/game.wad" to "chocolate",
            "EDuke32/DUKE3D.GRP" to "EDuke32",
        )) {
            val archive = zip(entry)
            val plan = VitaGameData.inspect(archive, "download.zip", title)
            assertEquals(folder, plan.folder)
            assertTrue(plan.shared)
            VitaGameData.install(root, title, archive, "download.zip", plan.folder, true) { _, _ -> }
            assertTrue(vita.resolve("ux0/data/" + entry.removePrefix("release/data/")).isFile)
        }
        val route = VitaPortMapping(title, true, "chocolate", "pwads/doom")
        val extra = zip("addon.wad")
        VitaGameData.install(root, title, extra, "Resources.zip", "chocolate", true, mapping = route) { _, _ -> }
        val dir = vita.resolve("ux0/data/chocolate")
        assertTrue(dir.resolve("iwads/game.wad").isFile)
        val mod = dir.resolve("pwads/doom/addon.wad")
        mod.writeText("user modification")
        val update = zip("addon.wad", "second.wad")
        val result =
            VitaGameData.install(
                root,
                title,
                update,
                "Resources.zip",
                "chocolate",
                true,
                mapping = route,
                keepExisting = true,
            ) { _, _ -> }
        assertEquals(1, result.kept)
        assertEquals("user modification", mod.readText())
        assertTrue(dir.resolve("pwads/doom/second.wad").isFile)
        assertEquals(2, VitaGameData.removeAssets(root, title, "chocolate", true, ""))
        assertTrue(mod.isFile)
    }

    @Test fun reviewedRecipesValidateBeforePublication() {
        val title = "PORT00004"
        val vita = root.resolve("cartdeck/vita-owner/vita")
        val game = vita.resolve("ux0/app/$title")
        game.mkdirs()
        game.resolve("eboot.bin").writeText("app")
        val text =
            "VITA-DATA-1\ntitle=$title\ntarget=ux0:/data/QuietForest/levels\n" +
                "strip=release/assets\nrequire=base.dat"

        fun read(value: String) = VitaPortMapping.read(value.byteInputStream(), title)
        val route = read(text)

        fun add(source: File) =
            VitaGameData.install(
                root,
                title,
                source,
                "download.zip",
                "QuietForest",
                true,
                mapping = route,
            ) { _, _ -> }
        assertTrue(runCatching { add(zip("release/assets/other.dat")) }.isFailure)
        assertFalse(vita.resolve("ux0/data/QuietForest").exists())
        add(zip("release/assets/base.dat"))
        val base = vita.resolve("ux0/data/QuietForest/levels/base.dat")
        assertEquals("data", base.readText())
        assertTrue(runCatching { add(zip("wrong/base.dat")) }.isFailure)
        assertEquals("data", base.readText())
        for (invalid in listOf(
            text.replace("DATA-1", "DATA-2"), text.replace(title, "OTHR00004"),
            text.replace("QuietForest", "../user"), text.replace("levels", "screenshots"),
            text.replace("data/", "app/OTHR00004/"), text.replace("data/", "license/"),
            text + "\nexec=install.sh", text + "\nstrip=other", text.replace("base.dat", "../foo"),
            text + "x".repeat(16400),
        )) {
            assertTrue(runCatching { read(invalid) }.isFailure)
        }
    }

    @Test fun reserveIsEnforcedBeforePublishingData() {
        val size = 50L shl 20
        VitaGameData.requireSpace(size + VitaGameData.RESERVE, size)
        assertTrue(runCatching { VitaGameData.requireSpace(size + VitaGameData.RESERVE - 1, size) }.isFailure)
        assertTrue(runCatching { VitaGameData.requireSpace(Long.MAX_VALUE, Long.MAX_VALUE) }.isFailure)
    }
}
