package com.swordfish.lemuroid.app.shared.input

/** Session-owned slots; Android IDs route events, descriptors retain reconnect identity. */
class ControllerPortRegistry(private val capacity: Int) {
    data class Device(val id: Int, val descriptor: String)

    private data class Slot(val descriptor: String, var deviceId: Int?)

    private val slots = mutableMapOf<Int, Slot>()

    @Synchronized
    fun update(devices: List<Device>): Map<Int, Int> {
        val ids = devices.map { it.id }.toSet()
        slots.values.filter { it.deviceId !in ids }.forEach { it.deviceId = null }
        // Retain only an exact identity match, even when Android reuses an ID.
        slots.values.forEach { slot ->
            if (devices.none { it.id == slot.deviceId && it.descriptor == slot.descriptor }) slot.deviceId = null
        }
        // A newly attached pad must not take a returning player's only slot when
        // Android reports both in one enumeration at capacity.
        val returning = slots.values.filter { it.deviceId == null }.map { it.descriptor }.toSet()
        devices.sortedByDescending { it.descriptor in returning }.forEach { device ->
            if (slots.values.any { it.deviceId == device.id }) return@forEach
            val port =
                slots.entries.firstOrNull { it.value.deviceId == null && it.value.descriptor == device.descriptor }?.key
                    // With no remaining player, a replacement pad must be able to
                    // operate P1. Keep returning and multiplayer assignments first.
                    ?: 0.takeIf { capacity > 0 && devices.size == 1 && slots[0]?.deviceId == null }
                    ?: (0 until capacity).firstOrNull { it !in slots }
                    ?: slots.entries.firstOrNull { it.value.deviceId == null }?.key
                    ?: return@forEach
            slots[port] = Slot(device.descriptor, device.id)
        }
        return slots.mapNotNull { (port, slot) -> slot.deviceId?.let { it to port } }.toMap()
    }

    @Synchronized
    fun assign(
        deviceId: Int,
        port: Int,
    ): Boolean {
        if (port !in 0 until capacity) return false
        val current = slots.entries.firstOrNull { it.value.deviceId == deviceId }?.key ?: return false
        if (current == port) return true
        val owner = slots.remove(current) ?: return false
        val displaced = slots.remove(port)
        slots[port] = owner
        if (displaced != null) slots[current] = displaced
        return true
    }

    @Synchronized
    fun clear() = slots.clear()
}
