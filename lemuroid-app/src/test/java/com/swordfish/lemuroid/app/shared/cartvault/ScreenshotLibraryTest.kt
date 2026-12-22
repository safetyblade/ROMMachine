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
    @Test fun captureTracksViewportAndKeepsTheBrandCentreClear() {
        assertEquals(312 to 520, captureSeat(360, 800, 100, 520, 360, 48))
        assertEquals(632 to 12, captureSeat(800, 360, 60, 350, 680, 48))
        assertEquals(352 to 742, captureSeat(400, 820, 0, 742, 400, 48))
        assertEquals(null, captureSeat(800, 360, 0, 360, 800, 48))
        assertEquals(752 to 0, captureSeat(800, 360, 48, 360, 800, 48))
        assertEquals(720 to 288, captureSeat(800, 360, 48, 288, 800, 48, right = 32, bottom = 24))
    }

    @Test fun captureAvoidsShouldersWithoutResizingTheDeck() {
        assertEquals(312 to 32, captureSeat(360, 780, 64, 460, 344, 32) { _, y -> y >= 460 })
        assertEquals(548 to 16, captureSeat(780, 360, 48, 344, 580, 32))
        assertEquals(null, captureSeat(780, 360, 0, 360, 780, 32))
        val source = java.io.File("src/main/java/com/swordfish/lemuroid/app/shared/cartvault/GameplayCapture.kt")
        val code = (if (source.exists()) source else java.io.File("lemuroid-app", source.path)).readText()
        assertFalse(code.contains("topMargin"))
        assertTrue(code.contains("frame?.video"))
    }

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
