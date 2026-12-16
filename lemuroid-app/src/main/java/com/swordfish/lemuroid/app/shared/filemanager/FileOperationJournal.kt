package com.swordfish.lemuroid.app.shared.filemanager

import android.util.AtomicFile
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

interface FileOperationJournal {
    fun load(): List<OperationRecord>

    fun save(records: List<OperationRecord>)
}

/** Atomic, bounded private receipts. Invalid journals fail closed instead of losing recovery evidence. */
class AtomicFileOperationJournal(
    file: File,
) : FileOperationJournal {
    private val journal = AtomicFile(file)
    private val codec = Json { ignoreUnknownKeys = false }
    private val serializer = ListSerializer(OperationRecord.serializer())

    override fun load(): List<OperationRecord> {
        val file = journal.baseFile
        if (!file.exists() && !File(file.path + ".bak").exists()) return emptyList()
        return journal.openRead().use { input ->
            val bytes = input.readBytes()
            require(bytes.size <= MAX_BYTES)
            codec.decodeFromString(serializer, bytes.decodeToString())
        }
    }

    override fun save(records: List<OperationRecord>) {
        val bytes = codec.encodeToString(serializer, records).encodeToByteArray()
        require(bytes.size <= MAX_BYTES) { "File Manager history is full; resolve interrupted operations first" }
        val parent = checkNotNull(journal.baseFile.parentFile)
        check(parent.isDirectory || parent.mkdirs())
        val stream = journal.startWrite()
        try {
            stream.write(bytes)
            journal.finishWrite(stream)
        } catch (failure: Throwable) {
            journal.failWrite(stream)
            throw failure
        }
        check(load() == records) { "File Manager journal verification failed" }
    }

    private companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
    }
}
