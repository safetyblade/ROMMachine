package dev.prestwich.cartdeck.windows

import androidx.compose.ui.window.WindowPlacement
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ViewportTest {
    @Test fun fitAndIntegerBounds() {
        assertEquals(ViewportBounds(0, 40, 960, 640), viewportBounds(960, 720, ViewportScale.Fit))
        assertEquals(ViewportBounds(0, 16, 1000, 667), viewportBounds(1000, 700, ViewportScale.Fit))
        assertEquals(ViewportBounds(20, 30, 960, 640), viewportBounds(1000, 700, ViewportScale.Integer))
        assertEquals(ViewportBounds(0, 260, 1080, 720), viewportBounds(1080, 1240, ViewportScale.Fit))
        assertEquals(ViewportBounds(0, 0, 120, 80), viewportBounds(120, 80, ViewportScale.Integer))
        assertEquals(ViewportBounds(0, 0, 0, 0), viewportBounds(0, 800, ViewportScale.Fit))
    }

    @Test fun restoresFloatingAndMaximisedPlacement() {
        val placement = FullscreenPlacement()
        repeat(3) {
            assertEquals(WindowPlacement.Fullscreen, placement.toggle(WindowPlacement.Floating))
            assertEquals(WindowPlacement.Floating, placement.toggle(WindowPlacement.Fullscreen))
            assertEquals(WindowPlacement.Fullscreen, placement.toggle(WindowPlacement.Maximized))
            assertEquals(WindowPlacement.Maximized, placement.toggle(WindowPlacement.Fullscreen))
        }
    }

    private fun solid(color: Int) = BufferedImage(GBA_WIDTH, GBA_HEIGHT, BufferedImage.TYPE_INT_ARGB).apply {
        setRGB(0, 0, GBA_WIDTH, GBA_HEIGHT, IntArray(GBA_WIDTH * GBA_HEIGHT) { color }, 0, GBA_WIDTH)
    }

    private fun paint(panel: FramePanel, w: Int, h: Int, dpi: Double = 1.0): BufferedImage {
        val target = BufferedImage((w * dpi).toInt(), (h * dpi).toInt(), BufferedImage.TYPE_INT_ARGB)
        SwingUtilities.invokeAndWait {
            panel.isDoubleBuffered = false
            panel.setSize(w, h)
            val g = target.createGraphics()
            try { g.scale(dpi, dpi); panel.paint(g) } finally { g.dispose() }
        }
        return target
    }

    @Test fun latestFrameAndDpiAwareLetterbox() {
        val panel = FramePanel()
        panel.scaling = ViewportScale.Integer
        panel.present(solid(Color.RED.rgb))
        panel.present(solid(Color.GREEN.rgb))
        val image = paint(panel, 640, 480, 1.25)
        // 800x600 physical pixels; 3x integer frame = 720x480.
        assertEquals(Color.BLACK.rgb, image.getRGB(39, 300))
        assertEquals(Color.GREEN.rgb, image.getRGB(40, 300))
        assertEquals(Color.GREEN.rgb, image.getRGB(759, 300))
        assertEquals(Color.BLACK.rgb, image.getRGB(760, 300))
        assertEquals(Color.BLACK.rgb, image.getRGB(400, 59))
        assertEquals(Color.GREEN.rgb, image.getRGB(400, 60))
        panel.present(null)
        assertEquals(Color.BLACK.rgb, paint(panel, 640, 480).getRGB(320, 240))
    }

    @Test fun realGuestFramesAcrossViewportResizes() {
        val fixture = System.getenv("CARTDECK_VIEWPORT_FIXTURE") ?: return // local unit-only invocation
        val pkg = File("native-package").absoluteFile
        val temp = Files.createTempDirectory("cartdeck-viewport-test").toFile()
        val proc = ProcessBuilder(File(pkg, "cartdeck-gba-host.exe").absolutePath,
            File(pkg, "mgba_libretro.dll").absolutePath, File(fixture).absolutePath,
            File(temp, "fixture.sav").absolutePath).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val executor = Executors.newSingleThreadExecutor()
        val panel = FramePanel()
        val reader = GbaFrameReader(DataInputStream(proc.inputStream.buffered()))
        fun send(command: Int, focus: Boolean, mask: Int) {
            proc.outputStream.write(byteArrayOf(command.toByte(), if (focus) 1 else 0, mask.toByte(), (mask shr 8).toByte()))
            proc.outputStream.flush()
        }
        fun expect(green: Boolean): BufferedImage = executor.submit<BufferedImage> {
            repeat(600) {
                val image = reader.next()
                val c = image.getRGB(120, 80) and 0xffffff
                val matching = if (green) (c and 0xff00) >= 0xf800 && (c and 0xff00ff) == 0
                    else (c and 0xff0000) >= 0xf80000 && (c and 0xffff) == 0
                if (matching) return@submit image
            }
            error("Guest colour did not transition")
        }.get(15, TimeUnit.SECONDS)
        try {
            send(73, true, 0)
            panel.present(expect(false))
            val wide = paint(panel, 1280, 720)
            assertEquals(Color.BLACK.rgb, wide.getRGB(0, 360))
            assertTrue((wide.getRGB(640, 360) and 0xff0000) >= 0xf80000)
            send(73, true, 1 shl 8)
            panel.present(expect(true))
            panel.scaling = ViewportScale.Integer
            val tall = paint(panel, 600, 900)
            assertEquals(Color.BLACK.rgb, tall.getRGB(300, 0))
            assertTrue((tall.getRGB(300, 450) and 0xff00) >= 0xf800)
            // Same process; send focus loss while input is held, then resize again.
            send(73, false, 1 shl 8)
            panel.present(expect(false))
            val small = paint(panel, 120, 80)
            assertTrue((small.getRGB(60, 40) and 0xff0000) >= 0xf80000)
            send(81, false, 0)
            // The host may be blocked writing the next frame; drain until clean exit.
            executor.submit { proc.inputStream.transferTo(java.io.OutputStream.nullOutputStream()) }
            assertTrue(proc.waitFor(15, TimeUnit.SECONDS))
            assertEquals(0, proc.exitValue())
            println("MGBA_VIEWPORT_PASS wide=1 tall=1 small=1 input=1 focus_release=1 clean_exit=1")
        } finally {
            if (proc.isAlive) { proc.destroyForcibly(); proc.waitFor(5, TimeUnit.SECONDS) }
            executor.shutdownNow()
            proc.inputStream.close()
            proc.outputStream.close()
            temp.deleteRecursively()
        }
    }
}
