package com.swordfish.lemuroid.lib.storage

import java.io.File
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID

/** Local evidence only: fingerprints identify bytes, not authenticity or gameplay compatibility. */
object FirmwareEvidence {
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun packageReceipt(
        pup: File,
        console: String,
        revision: String,
        coreSha: String,
    ): Properties =
        Properties().apply {
            setProperty("schema", "1")
            setProperty("attempt.id", UUID.randomUUID().toString())
            setProperty("console", console)
            setProperty("engine.revision", revision)
            setProperty("engine.sha256", coreSha)
            setProperty("package.name", pup.name)
            setProperty("package.bytes", pup.length().toString())
            setProperty("package.sha256", sha256(pup))
            setProperty("state", "STARTED")
            setProperty("started.epoch.ms", System.currentTimeMillis().toString())
            setProperty("gameplay", "UNVERIFIED")
        }

    /** Same-directory replacement prevents readers observing a half-written receipt. */
    fun write(
        file: File,
        evidence: Properties,
    ) {
        val directory = requireNotNull(file.parentFile)
        check(directory.isDirectory || directory.mkdirs())
        val pending = File.createTempFile("firmware-evidence-", ".tmp", directory)
        try {
            pending.outputStream().use {
                evidence.store(it, "CARTDECK firmware evidence")
                it.fd.sync()
            }
            check(pending.renameTo(file)) { "Could not commit firmware evidence" }
        } finally {
            pending.delete()
        }
    }

    fun read(file: File): Properties? =
        runCatching {
            if (!file.isFile) return null
            Properties().also { evidence -> file.inputStream().use(evidence::load) }
        }.getOrNull()
}
