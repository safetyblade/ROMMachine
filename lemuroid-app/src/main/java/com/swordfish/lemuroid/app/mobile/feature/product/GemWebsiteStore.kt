package com.swordfish.lemuroid.app.mobile.feature.product

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Keep the historic key for the owner. Secondary players use their immutable profile identity. */
internal class GemWebsiteStore(context: Context) {
    internal val player =
        com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver.activeIdentity(
            context,
        ).profileId
    private val key =
        if (player == com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID) {
            "sources"
        } else {
            "sources.$player"
        }
    private val preferences = context.getSharedPreferences("cartdeck_gem_websites_v1", Context.MODE_PRIVATE)

    fun read(): List<GemWebsiteSource> {
        val json = JSONArray(preferences.getString(key, "[]") ?: "[]")
        return (0 until json.length()).map { index ->
            val item = json.getJSONObject(index)
            GemWebsiteSource(
                id = item.getString("id"),
                name = item.getString("name"),
                home = item.getString("home"),
                category = item.getString("category"),
                template = item.getString("template"),
                enabled = item.getBoolean("enabled"),
            ).also { require(it.validationError() == null) }
        }.also { sources ->
            require(sources.size <= 100 && sources.map { it.id }.distinct().size == sources.size)
        }
    }

    fun write(sources: List<GemWebsiteSource>): Boolean {
        if (sources.size > 100 || sources.any { it.validationError() != null }) return false
        val json = JSONArray()
        sources.forEach { source ->
            json.put(
                JSONObject()
                    .put("id", source.id)
                    .put("name", source.name)
                    .put("home", source.home)
                    .put("category", source.category)
                    .put("template", source.template)
                    .put("enabled", source.enabled),
            )
        }
        return preferences.edit().putString(key, json.toString()).commit()
    }
}
