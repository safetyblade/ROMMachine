package com.swordfish.lemuroid.app.shared.game

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Properties
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GameSessionPendingTest {
    @Test
    fun recoveringOneSessionDoesNotConsumeAnother() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val current = UUID.randomUUID().toString()
        val previous = UUID.randomUUID().toString()
        val root = context.noBackupFilesDir
        val pending = File(root, "game-session-pending").apply { mkdirs() }
        write(File(root, "game-session.properties"), current)
        write(File(pending, "$current.properties"), current)
        write(File(pending, "$previous.properties"), previous)
        write(File(pending, "unverified.properties"), UUID.randomUUID().toString())

        val checkpoint = GameSessionCheckpoint(context)
        assertEquals(setOf(current, previous), checkpoint.pending().map { it.getProperty("session") }.toSet())
        checkpoint.clear(previous)
        assertEquals(current, checkpoint.read()?.getProperty("session"))
        assertEquals(listOf(current), checkpoint.pending().map { it.getProperty("session") })
        checkpoint.clear(current)
        assertEquals(emptyList<Properties>(), checkpoint.pending())
    }

    private fun write(
        file: File,
        session: String,
    ) {
        val record = Properties().apply { setProperty("session", session) }
        file.outputStream().use { record.store(it, null) }
    }
}
