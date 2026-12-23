package com.swordfish.lemuroid.app.shared.input

import android.content.Context
import android.content.SharedPreferences
import android.hardware.input.InputManager
import android.view.InputDevice
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.launch

/**
 * Observes real Android gameplay controllers, excluding basic TV remotes and keyboards.
 * The legacy enabled/disabled preference is honoured; the source decoder remains unchanged.
 * A per-device descriptor, rather than its displayed name, identifies multiple identical pads.
 */
class GameplayControllerPresence(
    context: Context,
    private val maxPorts: Int = 7,
) : InputManager.InputDeviceListener {
    private val manager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    private val preferences = SharedPreferencesHelper.getSharedPreferences(context)
    private var listener: ((List<InputDevice>) -> Unit)? = null
    private val preferenceListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            val enabledPreferenceChanged =
                InputDevice.getDeviceIds().any { id ->
                    val device = InputDevice.getDevice(id)
                    device != null && InputDeviceManager.computeEnabledGamePadPreference(device) == key
                }
            if (enabledPreferenceChanged) notifyCurrent()
        }
    private var registered = false
    private val profileStore = ControllerProfileStore(context)
    private val scope =
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() +
                kotlinx.coroutines.Dispatchers.Main.immediate,
        )
    private var profileJob: kotlinx.coroutines.Job? = null
    private val slots = ControllerPortRegistry(maxPorts.coerceAtLeast(1))
    private var ports = emptyMap<Int, Int>()

    private var owners = emptyMap<Int, Pair<Int, String>>()
    var changedPorts = emptySet<Int>()
        private set
    private var transitions = 0
    private var lastTransition = "none"
    val mask: Int get() = owners.keys.fold(1) { bits, port -> bits or (1 shl port) }

    fun report(
        type: String,
        status: String,
    ): String =
        "controller_limit=$maxPorts type=$type bindings=" +
            owners.entries.joinToString { (port, owner) -> "device#${owner.first}→P${port + 1}/guest[$port]" } +
            " transitions=$transitions last=$lastTransition submission=$status"

    fun port(deviceId: Int): Int? = ports[deviceId]

    fun start(onChanged: (List<InputDevice>) -> Unit) {
        listener = onChanged
        if (!registered) {
            manager.registerInputDeviceListener(this, null)
            preferences.registerOnSharedPreferenceChangeListener(preferenceListener)
            registered = true
        }
        profileJob?.cancel()
        profileJob = scope.launch { profileStore.changes().collect { notifyCurrent() } }
        notifyCurrent()
    }

    fun stop() {
        if (registered) {
            manager.unregisterInputDeviceListener(this)
            preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        }
        registered = false
        profileJob?.cancel()
        profileJob = null
        listener = null
    }

    fun connected(): List<InputDevice> =
        InputDevice.getDeviceIds()
            .map { InputDevice.getDevice(it) }
            .filterNotNull()
            .filter(::isEnabledGamepad)
            .sortedWith(compareBy({ it.controllerNumber }, { it.id }))

    private fun isEnabledGamepad(device: InputDevice): Boolean {
        if (!ControllerHardwareProfile.isGameplayPad(device)) return false
        // New native hosts did not previously consult this legacy enabled preference.
        // Default to enabled for capable hardware but respect an explicit user opt-out.
        return preferences.getBoolean(InputDeviceManager.computeEnabledGamePadPreference(device), true)
    }

    private fun notifyCurrent() {
        val devices = connected()
        ports =
            slots.resolve(
                devices.map { ControllerPortRegistry.Device(it.id, it.descriptor) },
                profileStore.preferredPorts(devices.map { it.descriptor }),
            )
        val next =
            devices.mapNotNull {
                    device ->
                ports[device.id]?.let { it to (device.id to device.descriptor) }
            }.toMap()
        changedPorts = (owners.keys + next.keys).filterTo(mutableSetOf()) { owners[it] != next[it] }
        if (changedPorts.isNotEmpty()) {
            transitions++
            lastTransition =
                changedPorts.joinToString { port ->
                    val action =
                        when {
                            port !in next -> "disconnected"
                            port !in owners -> "connected"
                            else -> "reassigned"
                        }
                    "P${port + 1} $action"
                }
        }
        owners = next
        listener?.invoke(devices)
    }

    override fun onInputDeviceAdded(deviceId: Int) = notifyCurrent()

    override fun onInputDeviceRemoved(deviceId: Int) = notifyCurrent()

    override fun onInputDeviceChanged(deviceId: Int) = notifyCurrent()
}
