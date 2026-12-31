package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import android.os.FileObserver
import android.util.AtomicFile
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Additive presentation preferences only. No ROM, SaveBinding, profile or database writes. */
class DisplaySettingsStore(
    private val directory: File,
    private val legacy: () -> Choices = { Choices() },
) {
    enum class Border { OFF, STANDARD, MINIMAL }

    @Serializable
    data class Choices(
        val landscapeBorder: Border? = null,
        val portraitBorder: Border? = null,
        val alignment: String? = null,
        val filter: String? = null,
        val hd: Boolean? = null,
        val quality: Int? = null,
        val engineOptions: Map<String, String> = emptyMap(),
        val imageQuality: ImageQuality? = null,
        val pixelPerfect: Boolean? = null,
        val crtStrength: Int? = null,
        val lcdStrength: Int? = null,
        val displayEffectStrength: Int? = null,
        val screenScale: Int? = null,
        val colourTreatment: String? = null,
        val colourStrength: Int? = null,
        val surroundArt: String? = null,
    ) {
        fun hasLegacyQualityOverride() = filter != null || hd != null || quality != null

        fun over(parent: Choices) =
            Choices(
                landscapeBorder ?: parent.landscapeBorder,
                portraitBorder ?: parent.portraitBorder,
                alignment ?: parent.alignment,
                filter ?: parent.filter,
                hd ?: parent.hd,
                quality ?: parent.quality,
                parent.engineOptions + engineOptions,
                imageQuality ?: parent.imageQuality.takeUnless { hasLegacyQualityOverride() },
                pixelPerfect ?: parent.pixelPerfect,
                crtStrength ?: parent.crtStrength,
                lcdStrength ?: parent.lcdStrength,
                displayEffectStrength ?: parent.displayEffectStrength,
                screenScale ?: parent.screenScale,
                colourTreatment ?: parent.colourTreatment,
                colourStrength ?: parent.colourStrength,
                surroundArt ?: parent.surroundArt,
            )

        fun touchBorder(
            landscape: Boolean,
            touch: Boolean,
        ): Border = if (landscape && touch) landscapeHardware() else border(landscape)

        fun border(landscape: Boolean): Border =
            if (landscape) landscapeHardware() else portraitBorder ?: Border.STANDARD

        private fun landscapeHardware() = landscapeBorder ?: Border.STANDARD
    }

    data class Snapshot(val effective: Choices, val own: Choices, val error: String? = null)

    constructor(context: Context) : this(
        File(context.filesDir, "cartdeck/display-preferences-v1"),
        {
            val prefs = SharedPreferencesHelper.getSharedPreferences(context)

            fun key(id: Int) = context.getString(id)
            Choices(
                alignment = prefs.getString(key(R.string.pref_key_viewport_alignment), "center"),
                filter = prefs.getString(key(R.string.pref_key_shader_filter), null),
                hd = key(R.string.pref_key_hd_mode).takeIf(prefs::contains)?.let { prefs.getBoolean(it, false) },
                quality = key(R.string.pref_key_hd_mode_quality).takeIf(prefs::contains)?.let { prefs.getInt(it, 1) },
            )
        },
    )

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private fun file(cartridge: String?): File {
        require(cartridge == null || cartridge.isNotBlank()) { "A stable cartridge UUID is required" }
        val name =
            cartridge?.let {
                MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) }
            } ?: "global"
        return File(directory, "$name.json")
    }

    // mkdirs can return false when another observer or process creates the directory first.
    private fun ensureDirectory(): Boolean {
        if (!directory.isDirectory) directory.mkdirs()
        return directory.isDirectory
    }

    private fun <T> locked(block: () -> T): T =
        synchronized(processLock) {
            check(ensureDirectory()) { "Display preferences directory is unavailable" }
            RandomAccessFile(File(directory, "preferences.lock"), "rw").channel.use { channel ->
                channel.lock().use { block() }
            }
        }

    private fun document(cartridge: String?): JsonObject {
        val target = file(cartridge)
        if (!target.exists() && !File(target.path + ".bak").exists()) return JsonObject(emptyMap())
        val parsed = AtomicFile(target).openRead().use { json.parseToJsonElement(it.reader().readText()).jsonObject }
        check((parsed["schema"]?.jsonPrimitive?.int ?: 1) == 1) { "Newer display preferences are preserved" }
        return parsed
    }

    private fun decode(document: JsonObject): Choices = json.decodeFromJsonElement(Choices.serializer(), document)

    fun read(cartridge: String?): Snapshot =
        locked {
            val global = decode(document(null)).over(legacy())
            val own = decode(document(cartridge))
            Snapshot(if (cartridge == null) global else own.over(global), own)
        }

    fun readSafely(cartridge: String?): Snapshot =
        try {
            read(cartridge)
        } catch (error: Exception) {
            Snapshot(Choices(), Choices(), "Display preferences could not be read. Existing preferences were retained.")
        }

    fun set(
        cartridge: String?,
        field: String,
        value: String?,
    ) = locked {
        val allowed =
            when (field) {
                "landscapeBorder", "portraitBorder" -> value == null || value in Border.entries.map { it.name }
                "surroundArt" -> value == null || value == "hardware"
                "colourTreatment" -> value == null || ColourTreatment.entries.any { it.name == value }
                "colourStrength" -> value == null || value.toIntOrNull() in 1..3
                "screenScale" -> value == null || value.toIntOrNull() in setOf(75, 90, 100)
                "alignment" -> value == null || value in listOf("top", "center", "bottom")
                "imageQuality" -> value == null || ImageQuality.entries.any { it.name == value }
                "hd", "pixelPerfect" -> value == null || value in listOf("true", "false")
                "quality" -> value == null || value.toIntOrNull()?.let { it in 0..2 } == true
                "crtStrength", "lcdStrength", "displayEffectStrength" ->
                    value == null || value.toIntOrNull()?.let { it in 1..3 } == true
                "filter" -> value == null || value.matches(Regex("[a-zA-Z0-9_-]{1,80}"))
                else -> false
            }
        require(allowed) { "Unsupported display preference" }
        val next = document(cartridge).toMutableMap()
        next["schema"] = JsonPrimitive(1)
        next[field] =
            when {
                value == null -> JsonNull
                field in setOf("hd", "pixelPerfect") -> JsonPrimitive(value.toBooleanStrict())
                field in setOf("quality", "crtStrength", "lcdStrength", "displayEffectStrength") ||
                    field in setOf("screenScale", "colourStrength") ->
                    JsonPrimitive(value.toInt())
                else -> JsonPrimitive(value)
            }
        val target = AtomicFile(file(cartridge))
        val output = target.startWrite()
        try {
            output.write(json.encodeToString(JsonObject(next)).toByteArray())
            target.finishWrite(output)
            rendererWrites.value++
        } catch (error: Throwable) {
            target.failWrite(output)
            throw error
        }
    }

    fun setEngineOption(
        cartridge: String?,
        namespace: String,
        key: String,
        value: String,
        allowed: Set<String>,
    ) {
        require(value in allowed)
        updateEngineOptions(cartridge, namespace, mapOf(key to value))
    }

    internal fun updateEngineOptions(
        cartridge: String?,
        namespace: String,
        changes: Map<String, String?>,
    ) = locked {
        require(namespace.isNotBlank() && namespace.length <= 160)
        require(changes.all { (key, value) -> key.isNotBlank() && key.length <= 160 && (value?.length ?: 0) <= 256 })
        val document = document(cartridge).toMutableMap()
        val options = document["engineOptions"]?.jsonObject?.toMutableMap() ?: mutableMapOf()
        for ((key, value) in changes) {
            if (value == null) options.remove("$namespace:$key") else options["$namespace:$key"] = JsonPrimitive(value)
        }
        document["engineOptions"] = JsonObject(options)
        document["schema"] = JsonPrimitive(1)
        val atomic = AtomicFile(file(cartridge))
        val output = atomic.startWrite()
        try {
            output.write(json.encodeToString(JsonObject(document)).toByteArray())
            atomic.finishWrite(output)
            // Notify the active menus even on filesystems that omit a rename notification.
            rendererWrites.value++
        } catch (
            error: Throwable,
        ) {
            atomic.failWrite(output)
            throw error
        }
    }

    fun useGlobal(cartridge: String) =
        locked {
            document(cartridge) // Never erase an unreadable or newer preference document.
            AtomicFile(file(cartridge)).delete()
            rendererWrites.value++
        }

    @Suppress("DEPRECATION")
    fun observe(cartridge: String?): Flow<Snapshot> =
        callbackFlow {
            if (!ensureDirectory()) {
                // Expose readSafely's error snapshot instead of crashing the collecting UI.
                trySend(Unit)
                close()
                return@callbackFlow
            }
            val observer =
                object : FileObserver(directory.path, CLOSE_WRITE or MOVED_TO or DELETE) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        if (path?.contains(".json") == true) trySend(Unit)
                    }
                }
            observer.startWatching()
            val writes = launch { rendererWrites.collect { trySend(Unit) } }
            awaitClose {
                writes.cancel()
                observer.stopWatching()
            }
        }.conflate().map { readSafely(cartridge) }.distinctUntilChanged().flowOn(Dispatchers.IO)

    companion object {
        private val processLock = Any()
        private val rendererWrites = kotlinx.coroutines.flow.MutableStateFlow(0L)
    }
}
