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
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import java.util.concurrent.TimeUnit

private enum class Phase { Idle, Starting, Running, Paused, Stopping }
private class Session(private val panel: FramePanel, private val store: GameStore,
    private val status: (String)->Unit, private val phaseChanged: (Phase)->Unit,
    private val onRecent: (GameSelection)->Unit) {
    @Volatile private var process: Process? = null
    @Volatile private var phase = Phase.Idle
    @Volatile private var focused = false
    private var keys = 0
    private var closeAfter: (() -> Unit)? = null
    private val sendLock = Any()
    private fun update(value: Phase) { phase=value; SwingUtilities.invokeLater { phaseChanged(value) } }
    private fun send(command: Int, focus: Boolean=false, mask: Int=0) {
        synchronized(sendLock) {
            try { process?.outputStream?.apply {
                write(byteArrayOf(command.toByte(), if(focus) 1 else 0, mask.toByte(), (mask shr 8).toByte()));flush()
            } } catch(e: Exception) { status("Host command failed: ${e.message}") }
        }
    }
    fun focus(value: Boolean) { focused=value; keys=0; send(73,value,0) }
    fun key(event: KeyEvent): Boolean {
        if(!focused || phase!=Phase.Running) return false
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
        send(73,true,keys);return true
    }
    fun pauseResume() {
        keys=0
        when(phase) {
            Phase.Running -> { send(73,false,0);send(80) }
            Phase.Paused -> { send(82);send(73,focused,0) }
            else -> Unit
        }
    }
    fun checkpoint() { if(phase==Phase.Running||phase==Phase.Paused)send(83) }
    fun restart() { if(phase==Phase.Running||phase==Phase.Paused){keys=0;send(73,false,0);send(84);send(73,focused,0)} }
    @Synchronized fun start(game: GameSelection, resume: Boolean) {
        if (phase!=Phase.Idle) return
        update(Phase.Starting);panel.present(null)
        thread(isDaemon = true) {
            var dir: File? = null
            var success=false
            try {
                store.locked(game) {
                    require(store.identify(game.rom).digest==game.digest) { "ROM changed since selection" }
                    if(resume) require(store.state(game).isFile) { "No committed resume checkpoint" }
                    val runtime=Files.createTempDirectory("cartdeck-gba-").toFile();dir=runtime
                    for (name in listOf("cartdeck-gba-host.exe", "mgba_libretro.dll", "GameInputRedist.dll", "GameInputRawInputProxy.exe")) {
                        val stream = javaClass.getResourceAsStream("/native-runtime/$name") ?: error("Native component missing: $name")
                        stream.use { input -> File(runtime, name).outputStream().use { input.copyTo(it) } }
                    }
                    val args=mutableListOf(File(runtime,"cartdeck-gba-host.exe").absolutePath,File(runtime,"mgba_libretro.dll").absolutePath,game.rom.absolutePath,store.save(game).absolutePath)
                    if(resume)args.add("--resume")
                    val p=ProcessBuilder(args).start()
                    synchronized(sendLock) {
                        process=p
                        if(phase==Phase.Stopping)send(81) else send(73,focused,0)
                    }
                    val errors=thread(isDaemon=true) {
                        p.errorStream.bufferedReader().useLines { lines -> lines.forEach { line ->
                            when {
                                line.startsWith("SESSION_PAUSED") -> { if(phase!=Phase.Stopping)update(Phase.Paused);status("Paused") }
                                line.startsWith("SESSION_RESUMED") -> { if(phase!=Phase.Stopping)update(Phase.Running);status("Playing") }
                                line.startsWith("SESSION_RESTARTED") -> status("Game restarted")
                                line.startsWith("CHECKPOINT_COMMITTED") -> status("Resume checkpoint committed")
                                line.startsWith("CHECKPOINT_RESTORED") -> status("Resume checkpoint restored")
                                line.startsWith("MGBA_HOST_ERROR") -> status(line)
                                line.startsWith("AUDIO_UNAVAILABLE") -> status("Audio output unavailable on this device")
                                line.startsWith("SESSION_METRICS") -> status(line)
                            }
                        } }
                    }
                    DataInputStream(p.inputStream.buffered()).use { input ->
                        val reader=GbaFrameReader(input);var first=true
                        try {
                            while(true) {
                                panel.present(reader.next())
                                if(first) {
                                    if(phase!=Phase.Stopping)update(Phase.Running)
                                    store.remember(game);SwingUtilities.invokeLater { onRecent(game) }
                                    first=false
                                }
                            }
                        } catch(_:java.io.EOFException) {}
                    }
                    val code=p.waitFor();errors.join(3000)
                    success=code==0
                    status(if(success) "Session closed; checkpoint committed" else "Native host failed ($code). Last committed save retained where possible.")
                }
            } catch(e:Exception) { status("Runtime failure: ${e.message ?: "unknown"}") }
            finally {
                process?.destroy();process=null;dir?.deleteRecursively();panel.present(null)
                SwingUtilities.invokeLater {
                    update(Phase.Idle)
                    val callback=closeAfter;closeAfter=null
                    if(success)callback?.invoke()
                }
            }
        }
    }
    fun stop(after: (() -> Unit)?=null) {
        if(phase==Phase.Idle){after?.invoke();return}
        if(after!=null)closeAfter=after
        if(phase==Phase.Stopping)return
        update(Phase.Stopping);keys=0;send(81);status("Saving and closing gameplay…")
        thread(isDaemon=true) {
            val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(20)
            while(phase==Phase.Stopping && System.nanoTime()<deadline)Thread.sleep(100)
            if(phase==Phase.Stopping) {
                process?.destroyForcibly()
                status("Host did not close safely; last committed save may be older")
            }
        }
    }
}

fun main() = application {
    val arch = when (System.getProperty("os.arch").lowercase()) {
        "aarch64", "arm64" -> HostArchitecture.ARM64
        "amd64", "x86_64" -> HostArchitecture.X64
        else -> error("Unsupported architecture")
    }
    val store=remember { GameStore() }
    var selected by remember { mutableStateOf(store.recent()) }
    var phase by remember { mutableStateOf(Phase.Idle) }
    var cartlink by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Select a locally owned GBA ROM") }
    val panel = remember { FramePanel() }
    val session=remember { Session(panel,store,{ value -> SwingUtilities.invokeLater { status=value } },{phase=it},{selected=it}) }
    fun pick(save:Boolean=false): File? {
        val chooser=JFileChooser()
        val result=if(save)chooser.showSaveDialog(panel) else chooser.showOpenDialog(panel)
        return if(result==JFileChooser.APPROVE_OPTION)chooser.selectedFile else null
    }
    fun action(block:()->Unit) { runCatching(block).onFailure { status=it.message ?: "Operation failed" } }
    fun openGame(resume:Boolean) { selected?.let { session.start(it,resume) } }
    val windowState = rememberWindowState(width = 960.dp, height = 720.dp)
    val placement = remember { FullscreenPlacement() }
    var scale by remember { mutableStateOf(ViewportScale.Fit) }

    Window(onCloseRequest = { session.stop { exitApplication() } }, title = "CARTDECK", state = windowState) {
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
            var pauseKeyHeld = false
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
                    event.keyCode == KeyEvent.VK_F10 -> {
                        if(event.id==KeyEvent.KEY_RELEASED)pauseKeyHeld=false
                        if(window.isFocused&&event.id==KeyEvent.KEY_PRESSED&&!pauseKeyHeld){pauseKeyHeld=true;session.pauseResume()}
                        window.isFocused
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
                            Button(enabled=phase==Phase.Idle,onClick={ pick()?.let { file -> action { selected=store.identify(file);cartlink=false;status="Selected: ${selected?.title}" } } }) { Text("Select GBA") }
                            Button(enabled=phase==Phase.Idle&&selected!=null,onClick={openGame(false)}) { Text("Play") }
                            Button(enabled=phase==Phase.Idle&&selected?.let{store.state(it).isFile}==true,onClick={openGame(true)}) { Text("Resume") }
                            Button(enabled=phase==Phase.Running||phase==Phase.Paused,onClick={session.pauseResume()}) { Text(if(phase==Phase.Paused)"Continue" else "Pause") }
                            Button(enabled=phase!=Phase.Idle&&phase!=Phase.Stopping,onClick={session.stop()}) { Text("Exit game") }
                            OutlinedButton(onClick={toggleFullscreen()}) { Text("Fullscreen (F11)") }
                            OutlinedButton(onClick={
                                scale = if(scale == ViewportScale.Fit) ViewportScale.Integer else ViewportScale.Fit
                                panel.scaling = scale
                            }) { Text(if(scale == ViewportScale.Fit) "Scale: Fit" else "Scale: Integer") }
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(enabled=phase==Phase.Running||phase==Phase.Paused,onClick={session.checkpoint()}) { Text("Checkpoint") }
                            OutlinedButton(enabled=phase==Phase.Running||phase==Phase.Paused,onClick={session.restart()}) { Text("Restart") }
                            OutlinedButton(enabled=phase==Phase.Idle&&selected!=null,onClick={selected?.let { g -> pick(true)?.let { file -> action { store.export(g,file);status="SafeSave backup exported" } } }}) { Text("SafeSave export") }
                            OutlinedButton(enabled=phase==Phase.Idle&&selected!=null,onClick={selected?.let { g -> pick()?.let { file -> action { store.restore(g,file);status="SafeSave restored; old checkpoint archived" } } }}) { Text("SafeSave import") }
                            OutlinedButton(enabled=selected!=null,onClick={cartlink=!cartlink;if(cartlink){if(phase==Phase.Running)session.pauseResume();selected?.let{notes=store.loadNotes(it)}}}) { Text("CARTLINK") }
                        }
                        Text(selected?.title ?: "Select a GBA cartridge")
                        Text(status)
                        Text("F10: pause/continue · F11: fullscreen · Esc: leave fullscreen", style=MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        SwingPanel(background=Color.Black, factory={panel}, modifier=Modifier.weight(1f).fillMaxHeight())
                        if(cartlink&&!fullscreen) {
                            // First provider: local contextual companion; no live memory or web provider claims.
                            Column(Modifier.width(260.dp).fillMaxHeight().padding(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Text("CARTLINK",style=MaterialTheme.typography.titleLarge)
                                Text(selected?.title ?: "No cartridge")
                                Text("GBA · ${phase.name}")
                                OutlinedTextField(enabled=phase!=Phase.Running,value=notes,onValueChange={notes=it.take(16384)},label={Text("Game notes")},modifier=Modifier.fillMaxWidth().weight(1f))
                                Button(onClick={selected?.let{g->action{store.saveNotes(g,notes);status="CARTLINK notes saved"}}}) { Text("Save notes") }
                            }
                        }
                    }
                }
            }
        }
    }
}
