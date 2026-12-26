package com.swordfish.lemuroid.app.shared.game

import android.app.Application
import com.swordfish.lemuroid.app.shared.game.engine.NativeEngineRegistry
import com.swordfish.lemuroid.lib.library.GameSystem
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.SystemID
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class GraphicsInventoryTest {
    @Test fun auditAllRoutesAndConstrainPresetsToReportedValues() {
        val report = File("build/reports/graphics-final.tsv")
        report.parentFile?.mkdirs()
        report.printWriter().use { out ->
            out.println("Console\tEngine\tHost\tRenderer controls\tEffects\tInitial settings\tReopen\tLimits")
            val systems = (GameSystem.all() + NativeGameSystems.configurations()).distinctBy { it.id }
            for (system in systems.sortedBy { it.id.dbname }) {
                if (system.id == SystemID.PLAYSTATION_3) continue
                for (engine in NativeEngineRegistry.engines(system)) {
                    val config = engine.config
                    val options =
                        config?.let(DisplayEngineOptions::authoritativeOptions).orEmpty().filter {
                            DisplayEngineOptions.graphicsCategory(it.key) != null
                        }
                    for (boost in listOf(true, false)) {
                        val preset = GraphicsQuality.preset(options, boost)
                        for ((key, value) in preset) {
                            val option = options.single { it.key == key }
                            check(value in option.values)
                            check(key !in GraphicsQuality.preset(listOf(option.copy(values = listOf(value))), boost))
                        }
                    }
                    val host = engine.host
                    val libretro = host == NativeEngineRegistry.Host.LIBRETRO
                    val effects = libretro && ShaderChooser.usesLiveShaderUpdates(system.id)
                    val native =
                        when (host) {
                            NativeEngineRegistry.Host.CEMU_VULKAN -> "Internal resolution"
                            NativeEngineRegistry.Host.HAKUX_SDL3 -> "FXAA, SGSR or bilinear"
                            NativeEngineRegistry.Host.XENIA_ANDROID -> "Anisotropy"
                            NativeEngineRegistry.Host.ARMSX2_ANDROID -> "Renderer, resolution, widescreen database"
                            else -> ""
                        }
                    val defaults =
                        options.mapNotNull { option ->
                            config?.defaultSettings?.firstOrNull { it.key == option.key }?.let {
                                "${it.key}=${it.value}"
                            }
                        }
                    val restart =
                        if (libretro) {
                            options.filter { it.restartRequired }.joinToString { it.title }
                        } else if (native.isNotEmpty()) {
                            "All listed controls"
                        } else {
                            ""
                        }
                    val row =
                        listOf(
                            system.id.dbname,
                            engine.id,
                            host.name,
                            native.ifEmpty { options.joinToString { it.title }.ifEmpty { "Core defaults" } },
                            if (effects) "SmartVisual GLES" else "No host effect",
                            defaults.joinToString().ifEmpty { "Engine policy" },
                            restart.ifEmpty { "None listed" },
                            engine.limitations,
                        )
                    out.println(row.joinToString("\t"))
                }
            }
        }
    }
}
