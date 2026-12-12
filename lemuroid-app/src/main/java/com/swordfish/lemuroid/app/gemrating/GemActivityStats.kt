package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.swordfish.lemuroid.BuildConfig
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.io.File
import java.security.MessageDigest
import java.util.Properties
import java.util.UUID

/** Private per-session receipts. Only the bound gameplay process writes; GEM reads committed receipts. */
internal class GemActivityStats(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val root = File(context.noBackupFilesDir, "gem-activity-v1")

    @Serializable
    data class Receipt(
        val session: String,
        val cartridge: String,
        val system: String,
        val millis: Long,
        val end: Long,
        val lastPlayed: Long,
        val recommendation: String? = null,
        @Transient val localEngine: String? = null,
        @Transient val localVersion: String? = null,
        @Transient val localBuild: String? = null,
    )

    fun record(
        player: String,
        cartridge: String,
        system: String,
        session: String,
        interval: GemPlayInterval.Interval,
        recommendation: String? = null,
    ) = synchronized(lock) {
        require(uuid(player) && uuid(cartridge) && uuid(session))
        require(recommendation == null || recommendation in setOf("pick", "wildcard"))
        require(interval.end - interval.start in 1..15_000L)
        require(system.matches(Regex("[a-zA-Z0-9_-]{1,32}")))
        val file = receiptFile(player, session)
        val prior = read(file)
        if (prior != null) {
            require(prior.session == session && prior.cartridge == cartridge && prior.system == system)
            if (interval.start < prior.end) return@synchronized
        }
        val total = (prior?.millis ?: 0L) + interval.end - interval.start
        val journal = runCatching { GameSessionCheckpoint(appContext).current() }.getOrNull()
        val engine = journal?.getProperty("actualEngine")?.takeIf(::validLocalEvidence)
        val version = journal?.getProperty("selectedEngineVersion")?.takeIf(::validLocalEvidence)
        val attributed =
            journal != null &&
                journal.getProperty("session") == session &&
                journal.getProperty("statsPlayer") == player &&
                journal.getProperty("cartridgeId") == cartridge &&
                journal.getProperty("system") == system &&
                engine != null
        write(
            file,
            Receipt(
                session,
                cartridge,
                system,
                total,
                interval.end,
                System.currentTimeMillis(),
                prior?.recommendation ?: recommendation,
                if (attributed) engine else prior?.localEngine,
                if (attributed) version else prior?.localVersion,
                if (attributed) currentLocalBuild() else prior?.localBuild,
            ),
        )
    }

    fun restoreMissing(
        player: String,
        records: List<Receipt>,
    ): Int =
        synchronized(lock) {
            require(uuid(player) && records.all(::isValid))
            records.count { receipt ->
                val file = receiptFile(player, receipt.session)
                if (read(file) != null) return@count false
                write(file, receipt.copy(localEngine = null, localVersion = null, localBuild = null))
                true
            }
        }

    private fun receiptFile(
        player: String,
        session: String,
    ): AtomicFile {
        val directory = File(root, player)
        check(directory.isDirectory || directory.mkdirs())
        return AtomicFile(File(directory, "$session.properties"))
    }

    private fun write(
        file: AtomicFile,
        receipt: Receipt,
    ) {
        val record =
            Properties().apply {
                setProperty("session", receipt.session)
                setProperty("cartridge", receipt.cartridge)
                setProperty("system", receipt.system)
                setProperty("millis", receipt.millis.toString())
                setProperty("end", receipt.end.toString())
                setProperty("lastPlayed", receipt.lastPlayed.toString())
                receipt.recommendation?.let { setProperty("gemOrigin", it) }
                receipt.localEngine?.let { setProperty("localEngine", it) }
                receipt.localVersion?.let { setProperty("localVersion", it) }
                receipt.localBuild?.let { setProperty("localBuild", it) }
            }
        val stream = file.startWrite()
        try {
            record.store(stream, "CARTDECK measured gameplay")
            file.finishWrite(stream)
        } catch (failure: Throwable) {
            file.failWrite(stream)
            throw failure
        }
    }

    /**
     * Permanent-delete support: removes every session receipt recorded for a
     * cartridge, across all players. Receipts are the only per-cartridge
     * records here; returns how many receipt files were removed.
     */
    fun removeCartridge(cartridge: String): Int =
        synchronized(lock) {
            require(uuid(cartridge))
            var removed = 0
            root.listFiles().orEmpty().filter { it.isDirectory }.forEach { playerDirectory ->
                playerDirectory
                    .listFiles()
                    .orEmpty()
                    .filter { it.isFile && it.name.endsWith(".properties") }
                    .forEach { file ->
                        val receipt = runCatching { read(AtomicFile(file)) }.getOrNull()
                        if (receipt?.cartridge == cartridge) {
                            if (file.delete()) removed++
                            File(file.path + ".bak").delete()
                            File(file.path + ".new").delete()
                        }
                    }
            }
            removed
        }

    fun receipts(player: String): List<Receipt> {
        require(uuid(player))
        return File(root, player)
            .listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".properties") }
            .mapNotNull { file ->
                runCatching { read(AtomicFile(file)) }.getOrNull()?.takeIf {
                    file.name == "${it.session}.properties"
                }
            }
    }

    private fun read(file: AtomicFile): Receipt? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val record = Properties().apply { file.openRead().use { load(it) } }
        return Receipt(
            record.getProperty("session"),
            record.getProperty("cartridge"),
            record.getProperty("system"),
            record.getProperty("millis").toLong(),
            record.getProperty("end").toLong(),
            record.getProperty("lastPlayed").toLong(),
            record.getProperty("gemOrigin")?.takeIf { it in setOf("pick", "wildcard") },
            record.getProperty("localEngine")?.takeIf(::validLocalEvidence),
            record.getProperty("localVersion")?.takeIf(::validLocalEvidence),
            record.getProperty("localBuild")?.takeIf { it.matches(Regex("[0-9a-f]{64}")) },
        ).also {
            require(uuid(it.session) && uuid(it.cartridge) && it.millis > 0 && it.end >= 0 && it.lastPlayed > 0)
        }
    }

    companion object {
        private val lock = Any()

        private fun validLocalEvidence(value: String): Boolean =
            value.isNotBlank() && value.length <= 512 && value !in setOf("NOT_CAPTURED", "UNKNOWN", "unavailable")

        // Local software context only. Never exported, never a device identifier.
        internal fun currentLocalBuild(): String =
            MessageDigest.getInstance("SHA-256")
                .digest("${Build.FINGERPRINT}:${BuildConfig.VERSION_CODE}".toByteArray())
                .joinToString("") { "%02x".format(it) }

        internal fun uuid(value: String): Boolean =
            runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

        internal fun isValid(receipt: Receipt): Boolean =
            uuid(receipt.session) &&
                uuid(receipt.cartridge) &&
                receipt.system.matches(Regex("[a-zA-Z0-9_-]{1,32}")) &&
                receipt.millis in 1..receipt.end &&
                receipt.lastPlayed > 0 &&
                (receipt.recommendation == null || receipt.recommendation in setOf("pick", "wildcard"))
    }
}
