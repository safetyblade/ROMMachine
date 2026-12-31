package com.swordfish.lemuroid.app.mobile.feature.cartvault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class EditionProgressTest {
    @get:Rule val root = TemporaryFolder()

    @Test fun reviewDoesNotSeedOrReplaceEitherPlayer() {
        val data = root.newFolder("owner")
        val marker = root.newFile("initial-progress")
        val other = root.newFolder("player2").resolve("save").apply { writeText("other player") }

        fun digest(file: java.io.File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
        val unrelated = digest(other)
        assertTrue(editionProgress(data, marker).startsWith("Empty"))
        assertTrue(data.listFiles()!!.isEmpty())
        marker.writeText("verified")
        assertTrue(editionProgress(data, marker).contains("already applied"))
        val save = data.resolve("save").apply { writeText("existing") }
        val before = digest(save)
        assertTrue(editionProgress(data, marker).contains("protected"))
        assertTrue(editionProgress(save, marker).contains("Cannot inspect"))
        assertEquals(before, digest(save))
        assertEquals(unrelated, digest(other))
        assertEquals("verified", marker.readText())
    }
}
