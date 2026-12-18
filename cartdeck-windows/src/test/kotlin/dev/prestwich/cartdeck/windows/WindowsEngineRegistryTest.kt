package dev.prestwich.cartdeck.windows

import dev.prestwich.cartdeck.core.HostArchitecture
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertFails
import kotlin.test.assertEquals

class WindowsEngineRegistryTest {
    private val blob=byteArrayOf(1,2,3)
    private val hash=MessageDigest.getInstance("SHA-256").digest(blob).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun registry(arch:HostArchitecture, manifestArch:String="x64", corrupt:Boolean=false, absent:Boolean=false):WindowsEngineRegistry {
        val manifest="""schema=1
id=mgba
version=0.10.5
revision=26b7884bc25a5933960f3cdcd98bac1ae14d42e2
architecture=$manifestArch
protocol=gba-pipe-v1
systems=gba
channel=verified
"""+WindowsEngineRegistry.files.joinToString("\n"){"sha256.$it=$hash"}
        return WindowsEngineRegistry(arch) { path ->
            when {
                absent -> null
                path.endsWith("engine.properties") -> ByteArrayInputStream(manifest.toByteArray())
                corrupt && path.endsWith("mgba_libretro.dll") -> ByteArrayInputStream(byteArrayOf(9))
                else -> ByteArrayInputStream(blob)
            }
        }
    }
    @Test fun unavailableCandidatesDoNotPreventStableEngine() {
        val r=registry(HostArchitecture.X64)
        assertTrue(r.capability("gba").available)
        assertFalse(r.capability("gb").available)
        assertFalse(r.capability("nes").available)
        assertFalse(r.capability("unknown").available)
        assertFalse(registry(HostArchitecture.ARM64).capability("gba").available)
        assertFalse(registry(HostArchitecture.X64,corrupt=true).capability("gba").available)
        assertFalse(registry(HostArchitecture.X64,absent=true).capability("gba").available)
        val temp=Files.createTempDirectory("registry-test").toFile()
        try {
            r.stage("gba",temp)
            assertEquals(WindowsEngineRegistry.files.toSet(),temp.list()!!.toSet())
            assertFails { r.stage("nes",temp) }
        } finally {temp.deleteRecursively()}
        println("ENGINE_REGISTRY_PASS optional=1 wrong_arch_rejected=1 corrupt_rejected=1 missing_rejected=1")
    }
    @Test fun packagedBundleIsAvailableOnNativeRunner() {
        if(System.getenv("CARTDECK_VIEWPORT_FIXTURE")==null)return
        val arch=when(System.getProperty("os.arch").lowercase()) {
            "aarch64","arm64" -> HostArchitecture.ARM64
            "amd64","x86_64" -> HostArchitecture.X64
            else -> error("Unsupported runner")
        }
        val registry=WindowsEngineRegistry(arch)
        assertTrue(registry.capability("gba").available,registry.capability("gba").reason)
        val dir=Files.createTempDirectory("verified-engine").toFile()
        try { registry.stage("gba",dir);assertEquals(WindowsEngineRegistry.files.toSet(),dir.list()!!.toSet()) }
        finally {dir.deleteRecursively()}
        println("ENGINE_PACKAGED_PASS architecture=${arch.name}")
    }
}
