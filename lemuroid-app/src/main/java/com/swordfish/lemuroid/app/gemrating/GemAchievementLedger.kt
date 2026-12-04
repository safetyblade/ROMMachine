package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.util.Properties
import java.util.UUID

/** One front-end process writes achievement state; gameplay processes write only session receipts. */
internal class GemAchievementLedger(context: Context, private val player: String) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "gem-achievements-v1/$player.properties"))

    init {
        require(UUID.fromString(player).toString() == player)
    }

    data class Snapshot(
        val earned: Map<String, Long> = emptyMap(),
        val notified: Set<String> = emptySet(),
        val completed: Set<String> = emptySet(),
        val notifications: Boolean = true,
        val reducedMotion: Boolean = false,
    )

    fun snapshot(): Snapshot = synchronized(lock) { read() }

    fun reconcile(progress: List<GemMilestones.Progress>): Snapshot =
        synchronized(lock) {
        val before = read()
        val earned = before.earned.toMutableMap()
        progress.filter { it.unlocked }.forEach { earned.putIfAbsent(it.id, System.currentTimeMillis()) }
        val next = before.copy(
            earned = earned,
            notified = if (before.notifications) before.notified else earned.keys.toSet(),
        )
        if (next != before) write(next)
        next
    }

    fun markNotified(ids: Set<String>) =
        synchronized(lock) {
        val before = read()
        val next = before.copy(notified = before.notified + ids.intersect(before.earned.keys))
        if (next != before) write(next)
    }

    fun setCompleted(
        cartridge: String,
        completed: Boolean,
    ) = synchronized(lock) {
        require(UUID.fromString(cartridge).toString() == cartridge)
        val before = read()
        val next = before.copy(completed = if (completed) before.completed + cartridge else before.completed - cartridge)
        if (next != before) {
            write(next)
            GemShelfPresentation.changed()
        }
    }

    fun preferences(
        notifications: Boolean,
        reducedMotion: Boolean,
    ) = synchronized(lock) {
        val before = read()
        val next = before.copy(
            notifications = notifications,
            reducedMotion = reducedMotion,
            notified = if (notifications) before.notified else before.earned.keys,
        )
        if (next != before) write(next)
        GemShelfPresentation.changed()
    }

    private fun read(): Snapshot {
        val props = Properties()
        try {
            file.openRead().use { props.load(it) }
        } catch (missing: FileNotFoundException) {
            if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) throw missing
            return Snapshot()
        }
        val earned = props.stringPropertyNames().filter { it.startsWith("earned.") }.associate {
            it.removePrefix("earned.") to props.getProperty(it).toLong()
        }
        val notified = props.stringPropertyNames().filter { it.startsWith("seen.") }.map { it.removePrefix("seen.") }.toSet()
        val completed = props.stringPropertyNames().filter { it.startsWith("complete.") }.map { it.removePrefix("complete.") }.toSet()
        return Snapshot(
            earned,
            notified.intersect(earned.keys),
            completed,
            props.getProperty("notifications", "true") == "true",
            props.getProperty("reducedMotion", "false") == "true",
        )
    }

    private fun write(snapshot: Snapshot) {
        val parent = requireNotNull(file.baseFile.parentFile)
        check(parent.isDirectory || parent.mkdirs())
        val props = Properties().apply {
            snapshot.earned.forEach { (id, at) -> setProperty("earned.$id", at.toString()) }
            snapshot.notified.forEach { setProperty("seen.$it", "1") }
            snapshot.completed.forEach { setProperty("complete.$it", "1") }
            setProperty("notifications", snapshot.notifications.toString())
            setProperty("reducedMotion", snapshot.reducedMotion.toString())
        }
        val stream = file.startWrite()
        try {
            props.store(stream, "CARTDECK local achievement ledger")
            file.finishWrite(stream)
        } catch (failure: Throwable) {
            file.failWrite(stream)
            throw failure
        }
    }

    companion object {
        private val lock = Any()
    }
}
