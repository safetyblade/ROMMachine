package dev.prestwich.cartdeck.windows

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import dev.prestwich.cartdeck.core.HostArchitecture

fun main() = application {
    val arch = when (System.getProperty("os.arch").lowercase()) {
        "aarch64", "arm64" -> HostArchitecture.ARM64
        "amd64", "x86_64" -> HostArchitecture.X64
        else -> error("Unsupported architecture")
    }
    Window(onCloseRequest = ::exitApplication, title = "CARTDECK") {
        MaterialTheme(colorScheme = darkColorScheme()) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("CARTDECK", style = MaterialTheme.typography.headlineLarge)
                    Text("Windows development foundation • " + arch.name)
                    Text("Gameplay unavailable — native runtime integration pending.")
                }
            }
        }
    }
}
