package com.swordfish.lemuroid.app.shared.input

/** Session-owned slots; Android IDs route events, descriptors retain reconnect identity. */
class ControllerPortRegistry(private val capacity: Int) {
    data class Device(val id: Int, val descriptor: String)

    private data class Slot(val descriptor: String, var deviceId: Int?)

    private val slots = mutableMapOf<Int, Slot>()
    private val ambiguous = mutableSetOf<String>()

    @Synchronized
    fun update(devices: List<Device>): Map<Int, Int> {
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
                    // Fill a vacant seat before opening another port. Live owners never move.
                    ?: (0 until capacity).firstOrNull { slots[it]?.deviceId == null }
                    ?: return@forEach
            slots[port] = Slot(device.descriptor, device.id)
        }
        return slots.mapNotNull { (port, slot) -> slot.deviceId?.let { it to port } }.toMap()
    }

    /** Apply only unique, routable preferences in the same transaction as discovery. */
    @Synchronized
    fun resolve(
        devices: List<Device>,
        preferred: Map<String, Int>,
    ): Map<Int, Int> {
        update(devices)
        // A duplicate descriptor does not become a safe persisted identity when
        // one of the twins leaves. Keep the surviving player in their seat.
        ambiguous += devices.groupingBy { it.descriptor }.eachCount().filterValues { it > 1 }.keys
        val requests =
            devices.filter { device ->
                device.descriptor !in ambiguous
            }.mapNotNull { device ->
                preferred[device.descriptor]?.takeIf { it in 0 until capacity }?.let { device.id to it }
            }
        requests.filter { request -> requests.count { it.second == request.second } == 1 }
            .forEach { (device, port) -> assign(device, port) }
        return update(devices)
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
    fun clear() {
        slots.clear()
        ambiguous.clear()
    }
}
