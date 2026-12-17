package dev.prestwich.cartdeck.windows

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.compose.ui.awt.SwingPanel
import dev.prestwich.cartdeck.core.HostArchitecture
import java.awt.Graphics
import java.awt.KeyboardFocusManager
import java.awt.KeyEventDispatcher
import java.awt.event.KeyEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import java.io.File
import java.io.DataInputStream
import java.nio.file.Files
import java.security.MessageDigest
import javax.swing.JFileChooser
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

private class FramePanel : JPanel() {
    var frame: BufferedImage? = null
    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        val image = frame ?: return
        val scale = minOf(width / 240.0, height / 160.0)
        val w = (240 * scale).toInt()
        val h = (160 * scale).toInt()
        g.drawImage(image, (width-w)/2, (height-h)/2, w, h, null)
    }
}

private class Session(private val panel: FramePanel, private val status: (String)->Unit) {
    @Volatile private var process: Process? = null
    @Volatile private var active = false
    @Volatile private var stopping = false
    @Volatile private var focused = false
    private var keys = 0
    private val sendLock = Any()
    private fun send(p: Process?, command: Int, focus: Boolean, mask: Int) {
        synchronized(sendLock) { runCatching { p?.outputStream?.apply {
            write(byteArrayOf(command.toByte(), if(focus) 1 else 0, mask.toByte(), (mask shr 8).toByte())); flush()
        } } }
    }
    fun focus(value: Boolean) { focused=value; keys=0; send(process,73,value,0) }
    fun key(event: KeyEvent): Boolean {
        if(!focused || !active || stopping) return false
        val id=when(event.keyCode) {
            KeyEvent.VK_Z -> 8; KeyEvent.VK_X -> 0; KeyEvent.VK_ENTER -> 3; KeyEvent.VK_SHIFT -> 2
            KeyEvent.VK_UP -> 4; KeyEvent.VK_DOWN -> 5; KeyEvent.VK_LEFT -> 6; KeyEvent.VK_RIGHT -> 7
            KeyEvent.VK_A -> 10; KeyEvent.VK_S -> 11; else -> return false
        }
        when(event.id) {
            KeyEvent.KEY_PRESSED -> keys=keys or (1 shl id)
            KeyEvent.KEY_RELEASED -> keys=keys and (1 shl id).inv()
            else -> return false
        }
        send(process,73,true,keys);return true
    }
    @Synchronized fun start(rom: File) {
        if (active) return
        active = true
        stopping = false
        thread(isDaemon = true) {
            var dir: File? = null
            try {
                require(rom.length() in 1..(32L*1024*1024)) { "Invalid ROM size" }
                dir = Files.createTempDirectory("cartdeck-gba-").toFile()
                for (name in listOf("cartdeck-gba-host.exe", "mgba_libretro.dll", "GameInputRedist.dll", "GameInputRawInputProxy.exe")) {
                    val stream = javaClass.getResourceAsStream("/native-runtime/$name") ?: error("Native component missing: $name")
                    stream.use { input -> File(dir, name).outputStream().use { input.copyTo(it) } }
                }
                val digest = MessageDigest.getInstance("SHA-256").digest(rom.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }
                val root = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "CARTDECK/WindowsDevelopment/saves").apply { mkdirs() }
                val p = ProcessBuilder(File(dir,"cartdeck-gba-host.exe").absolutePath, File(dir,"mgba_libretro.dll").absolutePath, rom.absolutePath, File(root,"$digest.sav").absolutePath).redirectError(ProcessBuilder.Redirect.INHERIT).start()
                process = p
                if (stopping) send(p,81,false,0) else send(p,73,focused,0)
                status("GBA host started — waiting for frame")
                DataInputStream(p.inputStream.buffered()).use { input ->
                    val pixels = IntArray(240*160)
                    var first = true
                    try {
                        while(true) {
                            for(i in pixels.indices) pixels[i] = Integer.reverseBytes(input.readInt())
                            val image = BufferedImage(240,160,BufferedImage.TYPE_INT_ARGB)
                            image.setRGB(0,0,240,160,pixels,0,240)
                            SwingUtilities.invokeLater { panel.frame=image;panel.repaint() }
                            if(first){status("GBA running — Z/X, arrows, A/S, Enter, Shift");first=false}
                        }
                    } catch (_: java.io.EOFException) {}
                }
                val code=p.waitFor()
                status(if(code==0) "Session closed" else "Native host failed ($code)")
            } catch (e: Exception) { status("Runtime failure: " + (e.message ?: "unknown")) }
            finally { process?.destroy(); process=null; dir?.deleteRecursively(); active=false }
        }
    }
    fun stop() {
        stopping=true
        keys=0; send(process,81,false,0)
    }
}

fun main() = application {
    val arch = when (System.getProperty("os.arch").lowercase()) {
        "aarch64", "arm64" -> HostArchitecture.ARM64
        "amd64", "x86_64" -> HostArchitecture.X64
        else -> error("Unsupported architecture")
    }
    var status by remember { mutableStateOf("Select a locally owned GBA ROM") }
    val panel = remember { FramePanel().apply { background=java.awt.Color.BLACK } }
    val session=remember { Session(panel) { value -> SwingUtilities.invokeLater { status=value } } }
    Window(onCloseRequest = { session.stop(); exitApplication() }, title = "CARTDECK") {
        DisposableEffect(window) {
            val manager=KeyboardFocusManager.getCurrentKeyboardFocusManager()
            val dispatcher=KeyEventDispatcher { session.key(it) }
            val listener=object: WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent) { session.focus(true) }
                override fun windowLostFocus(e: WindowEvent) { session.focus(false) }
            }
            manager.addKeyEventDispatcher(dispatcher); window.addWindowFocusListener(listener)
            session.focus(window.isFocused)
            onDispose { session.focus(false);manager.removeKeyEventDispatcher(dispatcher);window.removeWindowFocusListener(listener) }
        }
        MaterialTheme(colorScheme = darkColorScheme()) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CARTDECK • " + arch.name, style = MaterialTheme.typography.headlineSmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Button(onClick={ val picker=JFileChooser(); if(picker.showOpenDialog(panel)==JFileChooser.APPROVE_OPTION) session.start(picker.selectedFile) }) { Text("Open GBA") }
                        Button(onClick={session.stop()}) { Text("Stop") }
                    }
                    Text(status)
                    SwingPanel(factory={panel}, modifier=Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}
