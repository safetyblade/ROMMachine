package dev.prestwich.cartdeck.core

enum class HostArchitecture { X64, ARM64 }
data class EngineCapability(val systemId: String, val architecture: HostArchitecture, val available: Boolean, val reason: String)
interface RuntimeContract {
    fun capabilities(): List<EngineCapability>
    fun stop()
}
