package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONObject

/** Read-only, session-scoped capability discovery. No ROM paths, memory or save access. */
internal object CartlinkContextProtocol {
    private val allowed = setOf("capabilities", "game", "selection", "runtime", "input", "battle")

    fun fightingEdition(title: String): String? {
        val name =
            title.substringAfterLast('/').substringAfterLast('\\').lowercase().trim()
                .replace(Regex("""(?:\.(?:xiso|iso|xbe|zip|7z|rvz|gcm|chd|cso|bin|cue|rom|pbp))+$"""), "")
                .replace(
                    Regex("""(?:\s*[\[(](?:usa|europe|japan|world|australia|pal|ntsc|rev |[a-z]{2},)[^\])]*[\])])+$"""),
                    "",
                )
                .replace(Regex("[^a-z0-9]+"), " ").trim()
                .replace(Regex(" (usa|europe|japan|world|australia)( rev [0-9]+)?$"), "")
        return when (name) {
            "super smash bros melee" -> "ssbm"
            "street fighter iii 3rd strike", "street fighter 3 3rd strike",
            "street fighter iii 3rd strike fight for the future",
            -> "sf3-3s"
            "tekken 5 dark resurrection", "tekken dark resurrection" -> "t5dr"
            "dead or alive 5 last round" -> "doa5lr"
            "soulcalibur2", "soulcaliburii", "soulcalibur ii", "soulcalibur 2",
            "soul calibur ii", "soul calibur 2",
            -> "sc2"
            else -> null
        }
    }

    fun fightingEdition(
        canonicalTitle: String,
        displayTitle: String,
    ): String? = fightingEdition(canonicalTitle) ?: fightingEdition(displayTitle)

    fun reply(
        raw: String,
        nonce: String,
        companionId: String,
        systemId: String,
        canonicalTitle: String,
        displayTitle: String,
        pokemonEdition: String?,
        generation: Int?,
        manualGeneration: Boolean,
        ruleset: String?,
        savedPartySnapshot: String? = null,
        liveBattleSnapshot: String? = null,
        fileName: String = "",
    ): String? {
        if (raw.toByteArray().size > 2048 || nonce.isBlank()) return null
        val catalogue = CartlinkCatalogue.contains(companionId)
        if (!catalogue &&
            companionId != CartlinkRegistry.POKEDECK_ID && companionId != CartlinkRegistry.FIGHTDEX_ID
        ) {
            return null
        }
        return runCatching {
            val req = JSONObject(raw)
            require(
                req.length() == 5 && req.getInt("v") == 2 &&
                    req.getString("type") == "context-request" && req.getString("nonce") == nonce,
            )
            val requestId = req.getInt("requestId")
            require(requestId in 1..100000)
            val topic = req.getString("topic")
            require(topic in allowed)
            val savedParty =
                savedPartySnapshot?.takeIf {
                    companionId == CartlinkRegistry.POKEDECK_ID && it.toByteArray().size <= 1600
                }?.let { runCatching { JSONObject(it) }.getOrNull() }?.takeIf {
                    it.optString("source") == "cartridge-save-snapshot" && !it.optBoolean("live", true)
                }
            val battle =
                liveBattleSnapshot?.takeIf {
                    companionId == CartlinkRegistry.POKEDECK_ID && it.toByteArray().size <= 1024
                }?.let { runCatching { JSONObject(it) }.getOrNull() }?.takeIf {
                    it.optString("source") == "native-battle-snapshot" && it.optBoolean("live", false)
                }
            val data = JSONObject()
            when (topic) {
                "capabilities" -> {
                    data.put("game", true).put("selection", false)
                        .put("runtime", savedParty != null)
                        .put("input", false)
                        .put("battle", battle != null)
                        .put("source", "cartridge-metadata")
                }
                "game" -> {
                    val pokemon = companionId == CartlinkRegistry.POKEDECK_ID
                    val editionId =
                        if (catalogue) {
                            CartlinkCatalogue.match(
                                companionId,
                                systemId,
                                canonicalTitle,
                                displayTitle,
                                fileName.substringBeforeLast('.'),
                            )
                        } else if (pokemon) {
                            pokemonEdition
                        } else {
                            fightingEdition(canonicalTitle, displayTitle) ?: fightingEdition(fileName)
                        }
                    data.put("systemId", systemId.take(32))
                        .put("editionId", editionId ?: JSONObject.NULL)
                        .put("editionSource", if (editionId == null) "unknown" else "title-match")
                    if (!pokemon && !catalogue) {
                        data.put("nativeTrainer", editionId == "sf3-3s")
                        data.put("nativePlaylist", true)
                    }
                    if (pokemon) {
                        data.put("generation", generation?.takeIf { it in 1..9 } ?: JSONObject.NULL)
                        val generationSource =
                            when {
                                manualGeneration -> "manual"
                                generation != null -> "inferred"
                                else -> "unknown"
                            }
                        data.put("generationSource", generationSource)
                        data.put("ruleset", ruleset?.take(32) ?: "standard")
                    }
                }
                "battle" ->
                    if (battle != null) {
                        for (key in battle.keys()) data.put(key, battle.get(key))
                    } else {
                        data.put("available", false).put("reason", "no-live-battle-provider")
                    }
                "runtime" ->
                    if (savedParty != null) {
                        for (key in savedParty.keys()) data.put(key, savedParty.get(key))
                    } else {
                        data.put("available", false).put("reason", "no-runtime-provider")
                    }
                else -> data.put("available", false).put("reason", "no-runtime-provider")
            }
            JSONObject().put("v", 2).put("type", "context-response").put("nonce", nonce)
                .put("requestId", requestId).put("topic", topic).put("data", data).toString()
        }.getOrNull()
    }
}
