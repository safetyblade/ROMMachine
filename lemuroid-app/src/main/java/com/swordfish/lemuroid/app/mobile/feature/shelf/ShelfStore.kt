package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Versioned, atomic presentation file; Room, ROMs, URI grants and saves are never written. */
class ShelfStore(private val context: Context) {
    private fun player() =
        com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
            .activeIdentity(context).profileId

    private val file = File(context.filesDir, "cartdeck/shelf-layout-v1.json")
    private val atomic = AtomicFile(file)
    private val decalStore = CartdeckDecalStore(context.applicationContext)
    private val lock = locks.getOrPut(file.absolutePath) { Mutex() }

    companion object {
        private val locks = ConcurrentHashMap<String, Mutex>()

        // One applied palette per process. Atomic publication replaces the inode. Never
        // carry a previous player's design or a draft across an activity boundary.
        private data class Snapshot(val path: String, val player: String, val inode: Long, val style: ShelfAppearance)

        @Volatile private var recent: Snapshot? = null

        internal fun cachedAppearance(context: Context): ShelfAppearance? {
            val entry = recent ?: return null
            val store = ShelfStore(context.applicationContext)
            return entry.style.takeIf {
                entry.path == store.file.path && entry.player == store.player() && entry.inode == store.inode()
            }
        }

        internal fun readSavedAppearance(context: Context): ShelfAppearance =
            runCatching {
                cachedAppearance(context) ?: ShelfStore(context.applicationContext).readLocked().appearance
            }.getOrElse { CartdeckCuratedDesigns.defaultAppearance() }
    }

    suspend fun read(): ShelfLayout = withContext(Dispatchers.IO) { lock.withLock { readLocked() } }

    suspend fun update(transform: (ShelfLayout) -> ShelfLayout): Pair<ShelfLayout, ShelfLayout> =
        withContext(Dispatchers.IO + NonCancellable) {
            lock.withLock {
                val identity = player()
                val source = readSource()
                val before = resolvePlayerShelf(source, identity)
                val changed = transform(before).validate()
                if (changed == before) return@withLock before to before
                val after = changed.copy(revision = before.revision + 1)
                file.parentFile!!.mkdirs()
                val encoded = persistPlayerShelf(source, after, identity)
                val stream = atomic.startWrite()
                try {
                    stream.write(encoded.toByteArray(Charsets.UTF_8))
                    atomic.finishWrite(stream)
                    rememberPublished(identity, after.appearance, inode())
                    runCatching {
                        val players = JSONObject(encoded).getJSONObject("players")
                        val retained = players.keys().asSequence().map { resolvePlayerShelf(encoded, it).appearance }
                        decalStore.pruneUnused(decode(encoded).appearance, retained.toList())
                    }
                } catch (error: Throwable) {
                    atomic.failWrite(stream)
                    throw error
                }
                before to after
            }
        }

    private fun inode() = runCatching { android.system.Os.stat(file.path).st_ino }.getOrNull()

    private fun rememberPublished(
        identity: String,
        style: ShelfAppearance,
        version: Long?,
    ) {
        if (version != null && version > 0L) recent = Snapshot(file.path, identity, version, style)
    }

    private fun readLocked(): ShelfLayout {
        val identity = player()
        val version = inode()
        val layout = resolvePlayerShelf(readSource(), identity)
        if (version == inode()) rememberPublished(identity, layout.appearance, version)
        return layout
    }

    private fun readSource(): String? {
        if (!file.exists() && !File(file.path + ".bak").exists()) return null
        return atomic.openRead().bufferedReader().use { it.readText() }
    }
}

internal fun resolvePlayerShelf(
    source: String?,
    player: String,
): ShelfLayout {
    if (source == null) return ShelfLayout()
    val root = JSONObject(source)
    val appearance = root.optJSONObject("players")?.optJSONObject(player) ?: return decode(source)
    return decode(root.put("appearance", appearance).toString())
}

// Keep one shared cartridge layout. Appearance overrides follow stable player IDs, never names.
internal fun persistPlayerShelf(
    source: String?,
    layout: ShelfLayout,
    player: String,
): String {
    val root = JSONObject(encode(layout))
    val previous = source?.let { JSONObject(it) }
    val players = previous?.optJSONObject("players") ?: JSONObject()
    if (player != com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID) {
        val original =
            previous?.getJSONObject("appearance")
                ?: JSONObject(encode(ShelfLayout())).getJSONObject("appearance")
        players.put(player, root.getJSONObject("appearance"))
        root.put("appearance", original)
    }
    return root.put("players", players).toString()
}

internal fun encode(layout: ShelfLayout): String =
    JSONObject().apply {
        put("version", layout.version)
        put("revision", layout.revision)
        put(
            "appearance",
            JSONObject().apply {
                put("edition", layout.appearance.edition)
                put("highContrast", layout.appearance.highContrast)
                put("reducedMotion", layout.appearance.reducedMotion)
                put("clipPanelMode", layout.appearance.clipPanel.mode.name)
                put("clipPanelColour", layout.appearance.clipPanel.colour)
                if (layout.appearance.clipPanel.colours.isNotEmpty()) {
                    put(
                        "clipColours",
                        JSONObject(layout.appearance.clipPanel.colours),
                    )
                }
                put("custom", JSONObject(layout.appearance.custom))
                put("appearanceVersion", 2)
                if (layout.appearance.sectionLooks.isNotEmpty()) {
                    val looks = JSONObject()
                    layout.appearance.sectionLooks.forEach { (id, look) ->
                        require(look.sectionLooks.isEmpty() && look.profiles.isEmpty())
                        looks.put(
                            id,
                            JSONObject(encode(ShelfLayout(appearance = look))).getJSONObject("appearance"),
                        )
                    }
                    put("sectionLooks", looks)
                }
                put("activeProfileId", layout.appearance.activeProfileId ?: JSONObject.NULL)
                put("curatedDesignId", layout.appearance.curatedDesignId ?: JSONObject.NULL)
                put("patternId", layout.appearance.patternId)
                put("stampId", layout.appearance.stampId)
                put("finishId", layout.appearance.finishId)
                layout.appearance.handheldStyle?.let { put("handheldStyle", it) }
                layout.appearance.cartridgeStyle?.let { put("cartridgeStyle", it) }
                put("bannerId", layout.appearance.bannerId)
                put("decal", layout.appearance.decal?.let(::decalToJson) ?: JSONObject.NULL)
                put("typography", layout.appearance.lettering.json())
                put("lighting", lightingToJson(layout.appearance.lighting))
                put(
                    "profiles",
                    JSONArray().apply {
                        layout.appearance.profiles.forEach { profile ->
                            put(
                                JSONObject().apply {
                                    put("id", profile.id)
                                    put("name", profile.name)
                                    profile.playerBanner?.let { put("playerBanner", it) }
                                    profile.carty?.let { put("carty", it) }
                                    profile.sectionStyle?.let { put("sectionStyle", styleJson(it)) }
                                    put("baseEdition", profile.baseEdition)
                                    put("custom", JSONObject(profile.custom))
                                    put("patternId", profile.patternId)
                                    put("stampId", profile.stampId)
                                    put("finishId", profile.finishId)
                                    profile.handheldStyle?.let { put("handheldStyle", it) }
                                    profile.cartridgeStyle?.let { put("cartridgeStyle", it) }
                                    put("decal", profile.decal?.let(::decalToJson) ?: JSONObject.NULL)
                                    put("typography", profile.lettering.json())
                                    put("lighting", lightingToJson(profile.lighting))
                                    put("createdAt", profile.createdAt)
                                    put("updatedAt", profile.updatedAt)
                                },
                            )
                        }
                    },
                )
            },
        )
        put(
            "sections",
            JSONArray().apply {
                layout.sections.forEach { section ->
                    put(
                        JSONObject().apply {
                            put("id", section.id)
                            put("title", section.title)
                            section.presentation?.let { put("presentation", it.name) }
                            section.banner?.let { banner ->
                                put(
                                    "banner",
                                    JSONObject().apply {
                                        put("enabled", banner.enabled)
                                        put("accent", banner.accent)
                                        put("icon", banner.icon)
                                        put("compact", banner.compact)
                                        put("pattern", banner.pattern)
                                        if (banner.effect != 0)put("effect", banner.effect)
                                        banner.artId?.let { put("art", it) }
                                        banner.image?.let { put("image", it) }
                                    },
                                )
                            }
                            put(
                                "cells",
                                JSONArray().apply {
                                    section.cells.forEach { cell ->
                                        put(
                                            JSONObject().apply {
                                                put("id", cell.id)
                                                put("gameKey", cell.gameKey ?: JSONObject.NULL)
                                                put("titleHint", cell.titleHint)
                                                put("emptyRow", cell.emptyRow)
                                                put("facing", cell.facing.name)
                                            },
                                        )
                                    }
                                },
                            )
                        },
                    )
                }
            },
        )
    }.toString()

internal fun decode(json: String): ShelfLayout {
    val root = JSONObject(json)
    require(root.getInt("version") == 1) { "Unsupported shelf format" }
    val appearance = root.getJSONObject("appearance")
    val custom = appearance.optJSONObject("custom") ?: JSONObject()
    val profiles = appearance.optJSONArray("profiles") ?: JSONArray()
    require(appearance.optInt("appearanceVersion", 1) in 1..2) { "Unknown appearance schema; retaining stored file" }
    val sections = root.getJSONArray("sections")
    return ShelfLayout(
        version = root.getInt("version"),
        revision = root.getLong("revision"),
        appearance =
            ShelfAppearance(
                edition = appearance.getString("edition"),
                sectionLooks =
                    appearance.optJSONObject("sectionLooks")?.let { looks ->
                        looks.keys().asSequence().associateWith { id ->
                            val record = looks.getJSONObject(id)
                            require(!record.has("sectionLooks"))
                            decode(JSONObject(encode(ShelfLayout())).put("appearance", record).toString()).appearance
                        }
                    }.orEmpty(),
                highContrast = appearance.optBoolean("highContrast"),
                reducedMotion = appearance.optBoolean("reducedMotion"),
                clipPanel =
                    ClipPanel(
                        ClipPanelMode.entries.firstOrNull { it.name == appearance.optString("clipPanelMode") }
                            ?: ClipPanelMode.NATIVE,
                        appearance.optLong("clipPanelColour", ClipPanel().colour),
                        buildMap {
                            val colours = appearance.optJSONObject("clipColours") ?: return@buildMap
                            for (mode in ClipPanelMode.entries.filter { it.animated }) for (role in listOf(
                                "Primary",
                                "Highlight",
                                "Background",
                            )) {
                                val key = "${mode.name}.$role"
                                val colour = colours.optLong(key, -1L)
                                if (colour in 0..0xFFFFFFFFL) put(key, colour)
                            }
                        },
                    ),
                custom = custom.keys().asSequence().associateWith { custom.getLong(it) },
                profiles =
                    (0 until profiles.length()).map { index ->
                        val record = profiles.getJSONObject(index)
                        val overrides = record.optJSONObject("custom") ?: JSONObject()
                        NamedAppearance(
                            id = record.getString("id"),
                            name = record.getString("name"),
                            playerBanner = record.optString("playerBanner").ifBlank { null },
                            carty = record.optString("carty").ifBlank { null },
                            sectionStyle = record.optJSONObject("sectionStyle")?.let(::readStyle),
                            baseEdition = record.getString("baseEdition"),
                            custom = overrides.keys().asSequence().associateWith { overrides.getLong(it) },
                            patternId = record.optString("patternId", CartdeckSurfaceDesign.PATTERN_NONE),
                            stampId = record.optString("stampId", CartdeckSurfaceDesign.STAMP_NONE),
                            handheldStyle =
                                record.optString("handheldStyle").takeIf {
                                        id ->
                                    Studio06.hardware.any { it.first == id }
                                },
                            cartridgeStyle =
                                record.optString("cartridgeStyle").takeIf {
                                        id ->
                                    Studio06.cartridges.any { it.first == id }
                                },
                            finishId = record.optString("finishId", CartdeckSurfaceDesign.FINISH_NONE),
                            decal = record.optJSONObject("decal")?.let(::decalFromJson),
                            lettering = WorkshopType.read(record),
                            lighting = record.optJSONObject("lighting")?.let(::lightingFromJson) ?: CartdeckLighting(),
                            createdAt = record.optLong("createdAt"),
                            updatedAt = record.optLong("updatedAt"),
                        )
                    },
                activeProfileId =
                    if (appearance.isNull(
                            "activeProfileId",
                        )
                    ) {
                        null
                    } else {
                        appearance.getString("activeProfileId")
                    },
                curatedDesignId =
                    if (appearance.isNull("curatedDesignId")) {
                        null
                    } else {
                        appearance.getString("curatedDesignId")
                    },
                patternId = appearance.optString("patternId", CartdeckSurfaceDesign.PATTERN_NONE),
                stampId = appearance.optString("stampId", CartdeckSurfaceDesign.STAMP_NONE),
                handheldStyle =
                    appearance.optString("handheldStyle").takeIf {
                            id ->
                        Studio06.hardware.any { it.first == id }
                    },
                cartridgeStyle =
                    appearance.optString("cartridgeStyle").takeIf {
                            id ->
                        Studio06.cartridges.any { it.first == id }
                    },
                finishId = appearance.optString("finishId", CartdeckSurfaceDesign.FINISH_NONE),
                bannerId = appearance.optString("bannerId", "signature").ifBlank { "signature" },
                decal = appearance.optJSONObject("decal")?.let(::decalFromJson),
                lettering = WorkshopType.read(appearance),
                lighting = appearance.optJSONObject("lighting")?.let(::lightingFromJson) ?: CartdeckLighting(),
            ),
        sections =
            (0 until sections.length()).map { index ->
                val section = sections.getJSONObject(index)
                val cells = section.getJSONArray("cells")
                ShelfSection(
                    section.getString("id"),
                    section.getString("title"),
                    (0 until cells.length()).map { cellIndex ->
                        val cell = cells.getJSONObject(cellIndex)
                        ShelfCell(
                            cell.getString("id"),
                            if (cell.isNull("gameKey")) null else cell.getString("gameKey"),
                            cell.optString("titleHint"),
                            cell.optBoolean("emptyRow"),
                            CartridgeFacing.entries.firstOrNull { it.name == cell.optString("facing") }
                                ?: CartridgeFacing.SPINE,
                        )
                    },
                    banner =
                        section.optJSONObject("banner")?.let {
                            ShelfBanner(
                                it.optBoolean("enabled", true),
                                it.optString("icon", "★").take(4),
                                it.optString("accent", "Theme"),
                                it.optString("image").takeIf {
                                        uri ->
                                    uri.startsWith("content://")
                                },
                                it.optBoolean("compact", true),
                                it.optString("pattern").takeIf(CartdeckSurfaceDesign::validPattern) ?: "none",
                                it.optString("art").takeIf {
                                        id ->
                                    id in Studio06.shelfArt
                                },
                                it.optInt("effect").takeIf { n -> n in Adjustment.Atmosphere.bounds } ?: 0,
                            )
                        },
                    presentation = CartridgeFacing.entries.firstOrNull { it.name == section.optString("presentation") },
                )
            },
    ).validate()
}

/** Optional V2 field: old appearance records still load without a decal. */
internal fun decalToJson(decal: CartdeckPersonalDecal): JSONObject =
    JSONObject().apply {
        put("assetId", decal.assetId)
        put("anchor", decal.anchor)
        put("scale", decal.scale.toDouble())
        put("rotation", decal.rotation.toDouble())
        put("opacity", decal.opacity.toDouble())
    }

internal fun decalFromJson(json: JSONObject): CartdeckPersonalDecal =
    CartdeckPersonalDecal(
        assetId = json.getString("assetId"),
        anchor = json.optString("anchor", CartdeckPersonalDecal.ANCHOR_LOWER_RIGHT),
        scale = json.optDouble("scale", 0.65).toFloat(),
        rotation = json.optDouble("rotation", 0.0).toFloat(),
        opacity = json.optDouble("opacity", 0.85).toFloat(),
    ).validate()

/** Optional Phase 3A V2 field, independent of ROM identity or save data. */
internal fun lightingToJson(lighting: CartdeckLighting): JSONObject =
    JSONObject().apply {
        put("mode", lighting.mode)
        put("finish", lighting.finish)
        put("intensity", lighting.intensity)
        put("colour", lighting.colour ?: JSONObject.NULL)
        put("zones", JSONArray(lighting.zones.sorted()))
        if (lighting.zoneOverrides.isNotEmpty() || lighting.baseline != 100) {
            put("baseline", lighting.baseline)
            put(
                "zoneOverrides",
                JSONObject().apply {
                    lighting.zoneOverrides.forEach { (key, z) -> put(key, z.json()) }
                },
            )
        }
    }

internal fun lightingFromJson(json: JSONObject): CartdeckLighting {
    val defaults = CartdeckLighting()
    val chosen = json.optJSONArray("zones")
    val zones =
        if (chosen == null) {
            defaults.zones
        } else {
            (0 until chosen.length()).map { chosen.getString(it) }.toSet()
        }
    return CartdeckLighting(
        mode = json.optString("mode", CartdeckLighting.MODE_OFF),
        finish = json.optString("finish", defaults.finish),
        intensity = json.optInt("intensity", defaults.intensity),
        colour = if (json.isNull("colour")) null else json.getLong("colour"),
        zones = zones,
        zoneOverrides = readZones(json),
        baseline = if (json.has("baseline")) (json.get("baseline") as Int) else 100,
    ).validate()
}
