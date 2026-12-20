package dev.prestwich.cartdeck.windows

import dev.prestwich.cartdeck.core.EngineCapability
import dev.prestwich.cartdeck.core.HostArchitecture
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Properties

internal data class EngineDescriptor(
    val id: String, val system: String, val adapter: String?, val version: String? = null,
    val revision: String? = null
)

// Only adapters implemented and verified on this platform may advertise availability.
// Planned systems are intentionally not executable even if a DLL happens to exist.
internal class WindowsEngineRegistry(private val architecture: HostArchitecture,
    private val resource: (String)->InputStream? = { WindowsEngineRegistry::class.java.getResourceAsStream(it) }) {
    companion object {
        val files = listOf("cartdeck-gba-host.exe","mgba_libretro.dll","GameInputRedist.dll",
            "GameInputRawInputProxy.exe","MGBA-LICENSE","GAMEINPUT-LICENSE","GAMEINPUT-NOTICE")
        private val catalog = listOf(
            EngineDescriptor("mgba","gba","gba-pipe-v1","0.10.5","26b7884bc25a5933960f3cdcd98bac1ae14d42e2"),
            EngineDescriptor("mgba","gb",null),EngineDescriptor("mgba","gbc",null),
            EngineDescriptor("nestopia","nes",null),EngineDescriptor("snes9x","snes",null),
            EngineDescriptor("genesis-plus-gx","megadrive",null),EngineDescriptor("genesis-plus-gx","mastersystem",null),
            EngineDescriptor("genesis-plus-gx","gamegear",null))
    }
    private fun manifest(d: EngineDescriptor): Properties {
        require(d.adapter != null) { "Windows adapter not implemented" }
        val p=Properties()
        (resource("/native-runtime/engine.properties") ?: error("Verified engine bundle not installed")).use { p.load(it) }
        val expected=mapOf("schema" to "1","id" to d.id,"version" to d.version,"revision" to d.revision,
            "architecture" to architecture.name.lowercase(),"protocol" to d.adapter,"systems" to d.system,"channel" to "verified")
        require(expected.all { (k,v)->p.getProperty(k)==v }) { "Engine manifest incompatible with this host" }
        require(p.stringPropertyNames()==expected.keys+files.map{"sha256.$it"}) { "Unexpected engine manifest entries" }
        require(files.all { p.getProperty("sha256.$it","").matches(Regex("[0-9a-f]{64}")) }) { "Invalid engine hashes" }
        return p
    }
    private fun copyChecked(name:String, hash:String, destination:File?) {
        val md=MessageDigest.getInstance("SHA-256")
        val input=resource("/native-runtime/$name") ?: error("Missing engine component: $name")
        input.use { src ->
            val out=destination?.outputStream()
            out.use {
                val buffer=ByteArray(65536)
                var total=0L
                while(true) {
                    val n=src.read(buffer);if(n<0)break
                    md.update(buffer,0,n);out?.write(buffer,0,n);total+=n
                }
                require(total>0) { "Empty engine component: $name" }
            }
        }
        require(md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==hash) { "Engine integrity mismatch: $name" }
    }
    fun capability(system:String): EngineCapability {
        val d=catalog.firstOrNull { it.system==system }
            ?: return EngineCapability(system,architecture,false,"No Windows engine registered")
        if(d.adapter==null) return EngineCapability(system,architecture,false,"Engine adapter not implemented")
        return runCatching {
            val p=manifest(d)
            files.forEach { copyChecked(it,p.getProperty("sha256.$it"),null) }
            EngineCapability(system,architecture,true,"Verified packaged ${d.id} ${d.version}")
        }.getOrElse { EngineCapability(system,architecture,false,it.message ?: "Engine verification failed") }
    }
    fun capabilities(): List<EngineCapability> = catalog.map { capability(it.system) }
    fun stage(system:String,destination:File) {
        val d=catalog.firstOrNull { it.system==system } ?: error("No Windows engine registered")
        val p=manifest(d)
        // Staging is a new private directory; no executable starts until all hashes pass.
        require(destination.isDirectory&&destination.list()?.isEmpty()==true) { "Engine staging directory must be empty" }
        files.forEach { copyChecked(it,p.getProperty("sha256.$it"),File(destination,it)) }
    }
}
