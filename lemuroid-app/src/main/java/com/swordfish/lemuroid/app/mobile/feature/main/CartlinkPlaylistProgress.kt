package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONObject

/** Durable repetitions and outcome counts; incomplete command input is never restored. */
internal data class CartlinkPlaylistProgress(
    val index: Int = 0,
    val repetitions: Int = 0,
    val matched: Int = 0,
    val manual: Int = 0,
    val skipped: Int = 0,
) {
    fun complete(
        card: CartlinkCard.Playlist,
        automatic: Boolean,
    ): CartlinkPlaylistProgress {
        val entry = card.entries.getOrNull(index) ?: return this
        val next = repetitions + 1
        return copy(
            index = if (next == entry.target) index + 1 else index,
            repetitions = if (next == entry.target) 0 else next,
            matched = matched + if (automatic) 1 else 0,
            manual = manual + if (automatic) 0 else 1,
        )
    }

    fun skip(card: CartlinkCard.Playlist): CartlinkPlaylistProgress {
        val entry = card.entries.getOrNull(index) ?: return this
        return copy(index = index + 1, repetitions = 0, skipped = skipped + entry.target - repetitions)
    }

    fun encode(): String =
        JSONObject().put("index", index).put("reps", repetitions)
            .put("matched", matched).put("manual", manual).put("skipped", skipped).toString()

    companion object {
        fun decode(
            raw: String,
            card: CartlinkCard.Playlist,
        ): CartlinkPlaylistProgress =
            runCatching {
                val data = JSONObject(raw)
                val value =
                    CartlinkPlaylistProgress(
                        data.getInt("index"),
                        data.getInt("reps"),
                        data.getInt("matched"),
                        data.getInt("manual"),
                        data.getInt("skipped"),
                    )
                require(value.index in 0..card.entries.size)
                val target = card.entries.getOrNull(value.index)?.target
                require(if (target == null) value.repetitions == 0 else value.repetitions in 0 until target)
                require(listOf(value.matched, value.manual, value.skipped).all { it in 0..180 })
                require(
                    value.matched + value.manual + value.skipped ==
                        card.entries.take(value.index).sumOf { it.target } + value.repetitions,
                )
                value
            }.getOrDefault(CartlinkPlaylistProgress())
    }
}
