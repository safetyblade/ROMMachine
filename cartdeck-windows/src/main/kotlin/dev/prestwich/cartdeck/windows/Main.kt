package dev.prestwich.cartdeck.windows

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.compose.ui.awt.SwingPanel
import dev.prestwich.cartdeck.core.HostArchitecture
import java.awt.KeyboardFocusManager
import java.awt.KeyEventDispatcher
import java.awt.event.KeyEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import java.io.DataInputStream
import java.nio.file.Files
import java.security.MessageDigest
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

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
        panel.present(null)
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
                    val reader = GbaFrameReader(input)
                    var first = true
                    try {
                        while(true) {
                            panel.present(reader.next())
                            if(first){status("GBA running — Z/X, arrows, A/S, Enter, Shift");first=false}
                        }
                    } catch (_: java.io.EOFException) {}
                }
                val code=p.waitFor()
                status(if(code==0) "Session closed" else "Native host failed ($code)")
            } catch (e: Exception) { status("Runtime failure: " + (e.message ?: "unknown")) }
            finally { process?.destroy(); process=null; dir?.deleteRecursively(); panel.present(null); active=false }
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
    val panel = remember { FramePanel() }
    val session=remember { Session(panel) { value -> SwingUtilities.invokeLater { status=value } } }
    val windowState = rememberWindowState(width = 960.dp, height = 720.dp)
    val placement = remember { FullscreenPlacement() }
    var scale by remember { mutableStateOf(ViewportScale.Fit) }

    Window(onCloseRequest = { session.stop(); exitApplication() }, title = "CARTDECK", state = windowState) {
        val fullscreen = windowState.placement == WindowPlacement.Fullscreen
        fun toggleFullscreen() {
            // Preserve the running host and existing Swing surface. Neutralise
            // inputs while the OS changes window mode, then restore actual focus.
            session.focus(false)
            windowState.placement = placement.toggle(windowState.placement)
            SwingUtilities.invokeLater { session.focus(window.isFocused) }
        }
        DisposableEffect(window) {
            val manager=KeyboardFocusManager.getCurrentKeyboardFocusManager()
            var fullscreenKeyHeld = false
            val dispatcher=KeyEventDispatcher { event ->
                when {
                    event.keyCode == KeyEvent.VK_F11 -> {
                        if (event.id == KeyEvent.KEY_RELEASED) fullscreenKeyHeld = false
                        if (window.isFocused && event.id == KeyEvent.KEY_PRESSED && !fullscreenKeyHeld) {
                            fullscreenKeyHeld = true
                            toggleFullscreen()
                        }
                        window.isFocused || fullscreenKeyHeld
                    }
                    event.keyCode == KeyEvent.VK_ESCAPE &&
                        windowState.placement == WindowPlacement.Fullscreen &&
                        window.isFocused && event.id == KeyEvent.KEY_PRESSED -> {
                        toggleFullscreen(); true
                    }
                    else -> session.key(event)
                }
            }
            val listener=object: WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent) { session.focus(true) }
                override fun windowLostFocus(e: WindowEvent) { session.focus(false) }
            }
            manager.addKeyEventDispatcher(dispatcher); window.addWindowFocusListener(listener)
            session.focus(window.isFocused)
            onDispose { session.focus(false);manager.removeKeyEventDispatcher(dispatcher);window.removeWindowFocusListener(listener) }
        }
        MaterialTheme(colorScheme = darkColorScheme()) {
            Surface(Modifier.fillMaxSize(), color = if (fullscreen) Color.Black else MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxSize().padding(if(fullscreen) 0.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(if(fullscreen) 0.dp else 8.dp)) {
                    if (!fullscreen) {
                        Text("CARTDECK • " + arch.name, style = MaterialTheme.typography.headlineSmall)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(onClick={ val picker=JFileChooser(); if(picker.showOpenDialog(panel)==JFileChooser.APPROVE_OPTION) session.start(picker.selectedFile) }) { Text("Open GBA") }
                            Button(onClick={session.stop()}) { Text("Stop") }
                            OutlinedButton(onClick={toggleFullscreen()}) { Text("Fullscreen (F11)") }
                            OutlinedButton(onClick={
                                scale = if(scale == ViewportScale.Fit) ViewportScale.Integer else ViewportScale.Fit
                                panel.scaling = scale
                            }) { Text(if(scale == ViewportScale.Fit) "Scale: Fit" else "Scale: Integer") }
                        }
                        Text(status)
                        Text("F11: fullscreen/windowed · Esc: leave fullscreen", style=MaterialTheme.typography.bodySmall)
                    }
                    SwingPanel(background=Color.Black, factory={panel}, modifier=Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}
