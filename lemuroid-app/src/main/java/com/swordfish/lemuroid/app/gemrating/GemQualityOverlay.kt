package com.swordfish.lemuroid.app.gemrating

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest

/** A pinned CC0 evidence overlay. No score is a certified release rating. Missing evidence is neutral. */
internal object GemQualityOverlay {
    private const val PATH = "gem/quality/quality-overlay.json"
    private const val SHA = "5fad44f48cf300ee062dd962826e28db2501a7e0804a71eca2f40852fd95c783"
    private const val VERSION = "gem-rank-2026.12.04.2-candidate"
    private val pins =
        mapOf(
            "gem/vdg-pins-a.json" to "6d226da9c6da44d77ca5f34db25324751294972a1a915faf7d9477dcf2f3b097",
            "gem/vdg-pins-b.json" to "dde94bf1269a57ca94601e2b817e75d954a473a150221493d9cdb795f03ec603",
            "gem/titlescreen-pins.json" to "a04193e5fe23389d3cc8b16c56658037b5ee7deb8ecb340b3b180eb21629e4c3",
        )

    data class Candidate(
        val releaseId: String,
        val title: String,
        val system: String,
        val statement: String,
        val entity: String,
        val source: String,
        val score: Double,
        val scope: String,
    )

    fun load(
        context: Context,
        catalogue: GemCataloguePackage.Loaded,
    ): Map<String, GemRatingRecommender.QualityPrior> =
        runCatching {
            require(catalogue.manifest.catalogueVersion == GemProductionCatalogue.VERSION)
            pins.forEach { (path, expected) ->
                require(context.assets.open(path).use { digest(it.readBytes()) } == expected)
            }
            val bytes = context.assets.open(PATH).use { it.readBytes() }
            require(bytes.size == 2_622_174 && digest(bytes) == SHA)
            val json = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
            require(json.getInt("schemaVersion") == 1 && json.getString("version") == VERSION)
            require(json.getString("status") == "reviewable-priors-not-verified-release-ratings")
            val baseline = json.getJSONObject("baselinePins")
            require(baseline.length() == pins.size && pins.all { baseline.getString(it.key) == it.value })
            val records = json.getJSONArray("records")
            require(records.length() == 3_907)
            val candidates =
                (0 until records.length()).map { index ->
                    val row = records.getJSONObject(index)
                    require(!row.getBoolean("exactReleaseVerified") && row.getString("license") == "CC0-1.0")
                    Candidate(
                        row.getString("releaseId"),
                        row.getString("title"),
                        row.getString("systemId"),
                        row.getString("sourceStatement"),
                        row.getString("sourceEntity"),
                        row.getString("source"),
                        row.getDouble("qualityScore100"),
                        row.getString("scope"),
                    )
                }
            select(candidates, catalogue.manifest.releases)
        }.getOrDefault(emptyMap())

    internal fun select(
        candidates: List<Candidate>,
        releases: List<GemCataloguePackage.Release>,
    ): Map<String, GemRatingRecommender.QualityPrior> {
        val index = releases.associateBy { it.releaseId }
        val knownSources = setOf("Metacritic", "GameRankings", "OpenCritic", "CriticDB", "Kritikanstvo")
        val knownScopes = setOf("platform-qualified", "work-single-platform", "work-aggregate")
        require(
            candidates.all {
                it.score.isFinite() && it.score in 0.0..100.0 && it.source in knownSources && it.scope in knownScopes &&
                    it.statement.startsWith("http://www.wikidata.org/entity/statement/") &&
                    it.entity.startsWith("http://www.wikidata.org/entity/Q")
            },
        )
        require(
            candidates.all {
                val release = index[it.releaseId]
                release != null && release.title == it.title && release.systemId == it.system
            },
        )
        return candidates.groupBy { it.releaseId }.mapNotNull { (id, rows) ->
            if (rows.map { it.entity }.distinct().size != 1) return@mapNotNull null
            val platform = rows.filter { it.scope == "platform-qualified" }
            val best = platform.ifEmpty { rows }
            // Equal-scope disagreement stays unknown, even if one provider's score is higher.
            val score = best.map { it.score }.distinct().singleOrNull() ?: return@mapNotNull null
            id to GemRatingRecommender.QualityPrior(score, platform.isNotEmpty())
        }.toMap()
    }

    private fun digest(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
}
