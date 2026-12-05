package com.swordfish.lemuroid.app.shared.filemanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

class InMemoryFileStore : FileStore {
    val locations = mutableMapOf<String, StorageLocation>()
    val files = mutableMapOf<Pair<String, String>, ByteArray>()
    val directories = mutableSetOf<Pair<String, String>>()
    var failRename = false
    var failDeletePaths = emptySet<String>()

    fun addLocation(location: StorageLocation) {
        locations[location.id] = location
        directories += location.id to ""
    }

    fun addFile(
        locationId: String,
        path: String,
        content: ByteArray,
    ): FileNode {
        ensureParents(locationId, path)
        files[locationId to path] = content
        return node(locationId, path, false, content.size.toLong())
    }

    fun addDirectory(
        locationId: String,
        path: String,
    ): FileNode {
        ensureParents(locationId, path)
        directories += locationId to path
        return node(locationId, path, true, 0L)
    }

    fun node(
        locationId: String,
        path: String,
        isDirectory: Boolean,
        size: Long,
    ): FileNode = FileNode(locationId, path, path.substringAfterLast('/'), isDirectory, size, 0L)

    private fun ensureParents(
        locationId: String,
        path: String,
    ) {
        var current = ""
        for (segment in path.split('/').dropLast(1)) {
            current = if (current.isEmpty()) segment else "$current/$segment"
            directories += locationId to current
        }
    }

    override fun location(locationId: String): StorageLocation? = locations[locationId]

    override fun list(
        locationId: String,
        path: String,
    ): List<FileNode>? {
        if ((locationId to path) !in directories) return null
        val prefix = if (path.isEmpty()) "" else "$path/"
        val result = mutableListOf<FileNode>()
        for ((loc, dirPath) in directories) {
            if (loc == locationId &&
                dirPath != path &&
                dirPath.startsWith(prefix) &&
                !dirPath.removePrefix(prefix).contains('/')
            ) {
                result += node(locationId, dirPath, true, 0L)
            }
        }
        for ((key, bytes) in files) {
            if (key.first == locationId &&
                key.second.startsWith(prefix) &&
                !key.second.removePrefix(prefix).contains('/')
            ) {
                result += node(locationId, key.second, false, bytes.size.toLong())
            }
        }
        return result
    }

    override fun stat(
        locationId: String,
        path: String,
    ): FileNode? =
        when {
            (locationId to path) in directories -> node(locationId, path, true, 0L)
            files.containsKey(
                locationId to path,
            ) -> node(locationId, path, false, files.getValue(locationId to path).size.toLong())
            else -> null
        }

    override fun openInput(
        locationId: String,
        path: String,
    ): InputStream? = files[locationId to path]?.let { ByteArrayInputStream(it) }

    override fun openOutput(
        locationId: String,
        path: String,
    ): OutputStream? {
        val parent = path.substringBeforeLast('/', "")
        if ((locationId to parent) !in directories) return null
        return object : ByteArrayOutputStream() {
            override fun close() {
                files[locationId to path] = toByteArray()
                super.close()
            }
        }
    }

    override fun createDirectory(
        locationId: String,
        path: String,
    ): Boolean {
        if ((locationId to path) in directories) return false
        directories += locationId to path
        return true
    }

    override fun delete(
        locationId: String,
        path: String,
    ): Boolean {
        if (path in failDeletePaths) return false
        return when {
            files.remove(locationId to path) != null -> true
            (locationId to path) in directories &&
                list(locationId, path)?.isEmpty() == true -> directories.remove(locationId to path)
            else -> false
        }
    }

    override fun rename(
        locationId: String,
        fromPath: String,
        toPath: String,
    ): Boolean {
        if (failRename) return false
        val bytes = files.remove(locationId to fromPath) ?: return false
        files[locationId to toPath] = bytes
        return true
    }
}

class FileManagerTest {
    private val capabilities =
        RecognitionCapabilities(
            gameExtensions = mapOf("iso" to listOf("ps2"), "cue" to listOf("psx"), "gb" to listOf("gb")),
            archiveExtensions = setOf("zip"),
            biosFileNames = setOf("scph1001.bin"),
        )

    private fun recogniser(pcPermitted: Boolean = false) =
        ContentRecogniser(capabilities.copy(pcContentPermitted = pcPermitted))

    private fun fileNode(
        name: String,
        size: Long = 10L,
        locationId: String = "ext",
        path: String = name,
    ): FileNode = FileNode(locationId, path, name, false, size, 0L)

    @Test
    fun gameFileRecognisedFromEngineCapability() {
        val result = recogniser().recognise(RecognitionInput(fileNode("game.iso")))
        assertEquals(ContentKind.GAME_FILE, result.kind)
        assertEquals(RecognitionDisposition.ROUTABLE, result.disposition)
        assertEquals(listOf("ps2"), result.candidateSystemIds)
    }

    @Test
    fun unsupportedTypeIsNeverRoutable() {
        val result = recogniser().recognise(RecognitionInput(fileNode("notes.xyz")))
        assertEquals(RecognitionDisposition.UNSUPPORTED, result.disposition)
        assertNull(result.kind)
    }

    @Test
    fun cartsaveRoutesToSafeSave() {
        val result = recogniser().recognise(RecognitionInput(fileNode("backup.cartsave")))
        assertEquals(ContentKind.CARTSAVE_ARCHIVE, result.kind)
        assertEquals(RecognitionDisposition.ROUTABLE, result.disposition)
    }

    @Test
    fun playStationCardRecognisedBySizeAndMagic() {
        val header = byteArrayOf('M'.code.toByte(), 'C'.code.toByte(), 0, 0)
        val node = fileNode("card.bin", size = RecognitionCapabilities.PSX_CARD_SIZE_BYTES)
        val result = recogniser().recognise(RecognitionInput(node, header = header))
        assertEquals(ContentKind.MEMORY_CARD_IMAGE, result.kind)
    }

    @Test
    fun biosNameAndSaveOriginsRecognised() {
        assertEquals(
            ContentKind.FIRMWARE_BIOS,
            recogniser().recognise(RecognitionInput(fileNode("scph1001.bin"))).kind,
        )
        assertEquals(
            ContentKind.IMPORTED_SAVE,
            recogniser().recognise(RecognitionInput(fileNode("save.srm"))).kind,
        )
        val internal = fileNode("save.srm", locationId = "app")
        assertEquals(
            ContentKind.NATIVE_SAVE,
            recogniser().recognise(RecognitionInput(internal, originKind = StorageKind.APP_PRIVATE)).kind,
        )
    }

    @Test
    fun archiveAndPcContentRespectCapability() {
        assertEquals(
            RecognitionDisposition.ROUTABLE,
            recogniser().recognise(RecognitionInput(fileNode("roms.zip"))).disposition,
        )
        assertEquals(
            RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
            recogniser().recognise(RecognitionInput(fileNode("roms.7z"))).disposition,
        )
        assertEquals(
            RecognitionDisposition.RECOGNISED_NOT_ROUTABLE,
            recogniser().recognise(RecognitionInput(fileNode("game.exe"))).disposition,
        )
        assertEquals(
            RecognitionDisposition.ROUTABLE,
            recogniser(pcPermitted = true).recognise(RecognitionInput(fileNode("game.exe"))).disposition,
        )
    }

    @Test
    fun directoryRecognitionUsesChildren() {
        val dir = FileNode("ext", "Game", "Game", true, 0L, 0L)
        assertEquals(
            ContentKind.GAME_DIRECTORY,
            recogniser().recognise(RecognitionInput(dir, childNames = listOf("game.cue", "game.bin"))).kind,
        )
        assertEquals(
            RecognitionDisposition.UNSUPPORTED,
            recogniser().recognise(RecognitionInput(dir, childNames = listOf("readme.txt"))).disposition,
        )
    }

    @Test
    fun updateContentRecognisedByFolderContext() {
        val node = fileNode("patch.iso", path = "updates/patch.iso")
        assertEquals(ContentKind.UPDATE_OR_DLC, recogniser().recognise(RecognitionInput(node)).kind)
    }

    private fun storeWithLocations(): InMemoryFileStore {
        val store = InMemoryFileStore()
        store.addLocation(StorageLocation("ext", "USB", StorageKind.USER_SELECTED, readable = true, writable = true))
        store.addLocation(StorageLocation("app", "Internal", StorageKind.APP_PRIVATE, readable = true, writable = true))
        store.addDirectory("app", "Games")
        return store
    }

    private fun engine(store: InMemoryFileStore): FileOperationEngine {
        var nextId = 0
        return FileOperationEngine(store, recogniser(), clock = { 1_000L }, idGenerator = { "op-${nextId++}" })
    }

    @Test
    fun copyCommitsVerifiedContentAndKeepsSource() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "hello".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val record = engine(store).execute(FileOperationRequest.Copy(listOf(source), destDir))
        assertEquals(OperationOutcome.SUCCEEDED, record.outcome)
        assertEquals("hello", store.files["app" to "Games/game.iso"]?.decodeToString())
        assertNotNull(store.files["ext" to "game.iso"])
        assertTrue(store.files.keys.none { it.second.contains("fm-partial") })
    }

    @Test
    fun copySkipKeepsExistingAndReportsSkip() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "new".toByteArray())
        store.addFile("app", "Games/game.iso", "old".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val record = engine(store).execute(FileOperationRequest.Copy(listOf(source), destDir, ConflictPolicy.SKIP))
        assertEquals(OperationOutcome.SUCCEEDED, record.outcome)
        assertEquals("old", store.files["app" to "Games/game.iso"]?.decodeToString())
    }

    @Test
    fun copyKeepBothRenamesAndReplaceOverwrites() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "new".toByteArray())
        store.addFile("app", "Games/game.iso", "old".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val eng = engine(store)
        eng.execute(FileOperationRequest.Copy(listOf(source), destDir, ConflictPolicy.KEEP_BOTH))
        assertEquals("new", store.files["app" to "Games/game (1).iso"]?.decodeToString())
        eng.execute(FileOperationRequest.Copy(listOf(source), destDir, ConflictPolicy.REPLACE))
        assertEquals("new", store.files["app" to "Games/game.iso"]?.decodeToString())
    }

    @Test
    fun failedCommitPreservesSourceAndRecoversByResume() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "data".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val eng = engine(store)
        store.failRename = true
        val record = eng.execute(FileOperationRequest.Move(listOf(source), destDir))
        assertEquals(OperationOutcome.FAILED, record.outcome)
        val incomplete = record.incomplete
        assertNotNull(incomplete)
        assertEquals(TransferPhase.COMMITTING, incomplete!!.phase)
        assertNotNull(store.files["ext" to "game.iso"])
        assertNull(store.files["app" to "Games/game.iso"])
        store.failRename = false
        val plan = eng.planRecovery(incomplete)
        assertTrue(plan is RecoveryPlan.ResumeCommit)
        assertTrue(eng.executeRecovery(plan))
        assertEquals("data", store.files["app" to "Games/game.iso"]?.decodeToString())
        assertNull(store.files["ext" to "game.iso"])
    }

    @Test
    fun rollbackDiscardsStagingAndKeepsSource() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "data".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val eng = engine(store)
        store.failRename = true
        val record = eng.execute(FileOperationRequest.Copy(listOf(source), destDir))
        val incomplete = record.incomplete!!
        assertTrue(eng.executeRecovery(RecoveryPlan.Rollback(incomplete)))
        assertTrue(store.files.keys.none { it.second.contains("fm-partial") })
        assertNotNull(store.files["ext" to "game.iso"])
        assertNull(store.files["app" to "Games/game.iso"])
    }

    @Test
    fun deleteRequiresMatchingConfirmation() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "data".toByteArray())
        val eng = engine(store)
        val noConfirm = eng.execute(FileOperationRequest.Delete(listOf(source), null))
        assertEquals(FileErrorCode.CONFIRMATION_REQUIRED, noConfirm.error?.code)
        val wrong = DeleteConfirmation("tok", listOf("other.iso"))
        val mismatched = eng.execute(FileOperationRequest.Delete(listOf(source), wrong))
        assertEquals(FileErrorCode.CONFIRMATION_MISMATCH, mismatched.error?.code)
        val confirmation = eng.issueDeleteConfirmation(listOf(source))
        val deleted = eng.execute(FileOperationRequest.Delete(listOf(source), confirmation))
        assertEquals(OperationOutcome.SUCCEEDED, deleted.outcome)
        assertNull(store.files["ext" to "game.iso"])
    }

    @Test
    fun deleteRefusedInProtectedLocation() {
        val store = storeWithLocations()
        store.addLocation(
            StorageLocation("vault", "Engine", StorageKind.ENGINE_VIRTUAL, readable = true, writable = false),
        )
        val node = store.addFile("vault", "game.iso", "data".toByteArray())
        val eng = engine(store)
        val confirmation = eng.issueDeleteConfirmation(listOf(node))
        val record = eng.execute(FileOperationRequest.Delete(listOf(node), confirmation))
        assertEquals(FileErrorCode.DESTINATION_PROTECTED, record.error?.code)
        assertNotNull(store.files["vault" to "game.iso"])
    }

    @Test
    fun insufficientSpaceFailsBeforeStaging() {
        val store = storeWithLocations()
        store.locations["app"] =
            StorageLocation(
                "app",
                "Internal",
                StorageKind.APP_PRIVATE,
                readable = true,
                writable = true,
                availableBytes = 2L,
            )
        val source = store.addFile("ext", "game.iso", "hello".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val record = engine(store).execute(FileOperationRequest.Copy(listOf(source), destDir))
        assertEquals(FileErrorCode.INSUFFICIENT_SPACE, record.error?.code)
        assertTrue(store.files.keys.none { it.first == "app" && it.second.contains("game.iso") })
    }

    @Test
    fun destinationInsideSourceRefused() {
        val store = storeWithLocations()
        val dir = store.addDirectory("ext", "Games")
        store.addFile("ext", "Games/game.iso", "x".toByteArray())
        val inside = store.node("ext", "Games", true, 0L)
        val record = engine(store).execute(FileOperationRequest.Copy(listOf(dir), inside))
        assertEquals(FileErrorCode.DESTINATION_INSIDE_SOURCE, record.error?.code)
    }

    @Test
    fun preCancelledTransferCopiesNothing() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "hello".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val token = CancellationToken()
        token.cancel()
        val record = engine(store).execute(FileOperationRequest.Copy(listOf(source), destDir), token)
        assertEquals(OperationOutcome.CANCELLED, record.outcome)
        assertNull(store.files["app" to "Games/game.iso"])
    }

    @Test
    fun importRefusesUnsupportedAndAcceptsRoutable() {
        val store = storeWithLocations()
        val bad = store.addFile("ext", "notes.xyz", "x".toByteArray())
        val good = store.addFile("ext", "game.iso", "x".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val eng = engine(store)
        val refused = eng.execute(FileOperationRequest.Import(listOf(bad), destDir))
        assertEquals(FileErrorCode.UNSUPPORTED_CONTENT, refused.error?.code)
        assertNull(store.files["app" to "Games/notes.xyz"])
        val accepted = eng.execute(FileOperationRequest.Import(listOf(good), destDir))
        assertEquals(OperationOutcome.SUCCEEDED, accepted.outcome)
        assertNotNull(store.files["app" to "Games/game.iso"])
    }

    @Test
    fun directoryCopyPreservesStructure() {
        val store = storeWithLocations()
        val dir = store.addDirectory("ext", "Game")
        store.addFile("ext", "Game/game.cue", "cue".toByteArray())
        store.addFile("ext", "Game/track.bin", "bin".toByteArray())
        val destDir = store.node("app", "Games", true, 0L)
        val record = engine(store).execute(FileOperationRequest.Copy(listOf(dir), destDir))
        assertEquals(OperationOutcome.SUCCEEDED, record.outcome)
        assertEquals("cue", store.files["app" to "Games/Game/game.cue"]?.decodeToString())
        assertEquals("bin", store.files["app" to "Games/Game/track.bin"]?.decodeToString())
    }

    @Test
    fun renameCollisionAndCreateFolder() {
        val store = storeWithLocations()
        val a = store.addFile("ext", "a.iso", "a".toByteArray())
        store.addFile("ext", "b.iso", "b".toByteArray())
        val eng = engine(store)
        val collision = eng.execute(FileOperationRequest.Rename(a, "b.iso"))
        assertEquals(FileErrorCode.NAME_COLLISION, collision.error?.code)
        val renamed = eng.execute(FileOperationRequest.Rename(a, "c.iso"))
        assertEquals(OperationOutcome.SUCCEEDED, renamed.outcome)
        assertNotNull(store.files["ext" to "c.iso"])
        val root = store.node("ext", "", true, 0L)
        assertEquals(OperationOutcome.SUCCEEDED, eng.execute(FileOperationRequest.CreateFolder(root, "New")).outcome)
        assertEquals(
            FileErrorCode.NAME_COLLISION,
            eng.execute(FileOperationRequest.CreateFolder(root, "New")).error?.code,
        )
    }

    @Test
    fun screenCoreSelectionAndBackBehaviour() {
        val core = FileManagerScreenCore()
        var state = FileManagerScreenState(locations = emptyList())
        state = core.reduce(state, FileManagerIntent.OpenLocation("ext"))
        val dir = FileNode("ext", "Games", "Games", true, 0L, 0L)
        val file = FileNode("ext", "game.iso", "game.iso", false, 5L, 0L)
        state = core.listingLoaded(state, listOf(file, dir))
        assertEquals(
            "Games",
            state.browse!!
                .entries
                .first()
                .name,
        )
        state = core.reduce(state, FileManagerIntent.ToggleSelection("game.iso"))
        assertEquals(setOf("game.iso"), state.browse!!.selection)
        state = core.reduce(state, FileManagerIntent.OpenFolder(dir))
        assertEquals(listOf("", "Games"), state.browse!!.pathStack)
        state = core.reduce(state, FileManagerIntent.Back)
        assertEquals(listOf(""), state.browse!!.pathStack)
        assertTrue(state.browse!!.loading)
        state = core.listingLoaded(state, listOf(file, dir))
        assertFalse(state.browse!!.loading)
    }

    @Test
    fun interruptedMoveSurvivesEngineRecreationAndRejectsCorruptStage() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "data".toByteArray())
        val destination = store.node("app", "Games", true, 0L)
        val journal =
            object : FileOperationJournal {
                var records = emptyList<OperationRecord>()

                override fun load() = records.toList()

                override fun save(records: List<OperationRecord>) {
                    this.records = records.toList()
                }
            }
        store.failRename = true
        val first = FileOperationEngine(store, journal = journal)
        val failure = first.execute(FileOperationRequest.Move(listOf(source), destination))
        val pending = checkNotNull(failure.incomplete)
        val stage = checkNotNull(pending.stagingPath)
        val resumed = FileOperationEngine(store, journal = journal)
        assertEquals(pending, resumed.recentOperations().single().incomplete)
        store.failRename = false
        store.files["app" to stage] = "bad!".toByteArray()
        assertFalse(resumed.executeRecovery(RecoveryPlan.ResumeCommit(pending)))
        assertNotNull(store.files["ext" to "game.iso"])
        assertNull(store.files["app" to "Games/game.iso"])
        store.files["app" to stage] = "data".toByteArray()
        assertTrue(resumed.executeRecovery(resumed.planRecovery(pending)))
        assertNull(store.files["ext" to "game.iso"])
        assertEquals("data", store.files["app" to "Games/game.iso"]?.decodeToString())
        assertNull(FileOperationEngine(store, journal = journal).recentOperations().single().incomplete)
    }

    @Test
    fun replaceFailurePreservesExistingTargetAndSource() {
        val store = storeWithLocations()
        val source = store.addFile("ext", "game.iso", "new".toByteArray())
        store.addFile("app", "Games/game.iso", "old".toByteArray())
        val destination = store.node("app", "Games", true, 0L)
        store.failRename = true
        val record =
            engine(store).execute(FileOperationRequest.Copy(listOf(source), destination, ConflictPolicy.REPLACE))
        assertEquals(OperationOutcome.FAILED, record.outcome)
        assertEquals("old", store.files["app" to "Games/game.iso"]?.decodeToString())
        assertEquals("new", store.files["ext" to "game.iso"]?.decodeToString())
    }

    @Test
    fun recursiveSearchUsesFilterAndReportsCancellation() {
        val store = storeWithLocations()
        store.addFile("ext", "Games/PS1/Final.sav", "x".toByteArray())
        store.addFile("ext", "Games/PS1/Final.iso", "x".toByteArray())
        store.addFile("ext", "Games/PS2/Other.sav", "x".toByteArray())
        val result = RecursiveFileSearch.search(store, "ext", "", "final", FileFilter.SAVE_CANDIDATES)
        assertEquals(listOf("Games/PS1/Final.sav"), result.matches.map { it.path })
        assertFalse(result.incomplete)
        assertTrue(RecursiveFileSearch.search(store, "ext", "", "final", FileFilter.ALL) { true }.incomplete)
    }

    @Test
    fun selectionCannotExpandToHiddenOrChangedItems() {
        val core = FileManagerScreenCore()
        val first = fileNode("first.sav")
        val second = fileNode("second.iso")
        var state = core.reduce(FileManagerScreenState(), FileManagerIntent.OpenLocation("ext"))
        state = core.listingLoaded(state, listOf(first, second))
        state = core.reduce(state, FileManagerIntent.SelectVisible)
        state = core.reduce(state, FileManagerIntent.ChangeFilter(FileFilter.SAVE_CANDIDATES))
        assertEquals(listOf(first), state.browse?.selectedNodes)
        state = core.listingLoaded(state, listOf(first.copy(sizeBytes = 100), second))
        assertTrue(state.browse?.selectedNodes.orEmpty().isEmpty())
    }

    @Test
    fun transferRetainsSelectedSourcesAcrossDestinationNavigation() {
        val core = FileManagerScreenCore()
        val first = fileNode("first.sav")
        var state = core.reduce(FileManagerScreenState(), FileManagerIntent.OpenLocation("ext"))
        state = core.listingLoaded(state, listOf(first))
        state = core.reduce(state, FileManagerIntent.SelectVisible)
        state = core.reduce(state, FileManagerIntent.BeginTransfer(FileOperationKind.COPY))
        state = core.reduce(state, FileManagerIntent.OpenLocation("app"))
        state = core.listingLoaded(state, emptyList())
        assertEquals(listOf(first), state.transferSources)
        state = core.reduce(state, FileManagerIntent.CancelDestinationPicker)
        assertEquals(listOf(first), state.browse?.selectedNodes)
        assertTrue(state.transferSources.isEmpty())
    }
}
