package com.swordfish.lemuroid.app.shared.cartvault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class ScreenshotLibraryTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun sameMillisecondPicturesAreDistinctAndProfilesStaySeparate() {
        val owner = ScreenshotLibrary(directory.root, "owner")
        val other = ScreenshotLibrary(directory.root, "../owner")
        val first =
            owner.save("VitaSnake_GOTY", 10) {
                it.write(1)
                true
            }
        val second =
            owner.save("VitaSnake_GOTY", 10) {
                it.write(2)
                true
            }
        val latest =
            owner.save("../../VitaSnake", 20) {
                it.write(3)
                true
            }
        assertNotEquals(first.file, second.file)
        assertEquals(3, owner.shots().size)
        assertEquals(latest, owner.shots().first())
        assertEquals("VitaSnake_GOTY", first.title)
        assertEquals(directory.root, latest.file.parentFile?.parentFile)
        assertTrue(other.shots().isEmpty())
        assertFalse(other.delete(first))
        assertTrue(owner.delete(first))
        assertEquals(listOf(latest, second), ScreenshotLibrary(directory.root, "owner").shots())
    }

    @Test
    fun partialOrFailedWritesNeverAppearInTheGallery() {
        val library = ScreenshotLibrary(directory.root, "junior")
        assertThrows(IllegalStateException::class.java) {
            library.save("VitaSnake", 1) {
                it.write(1)
                assertTrue(library.shots().isEmpty())
                false
            }
        }
        assertThrows(IOException::class.java) {
            library.save("VitaSnake", 2) { throw IOException("storage full") }
        }
        assertThrows(IllegalStateException::class.java) {
            library.save("VitaSnake", 3) { true }
        }
        assertTrue(library.shots().isEmpty())
        assertFalse(directory.root.walk().any { it.isFile })
    }
}
