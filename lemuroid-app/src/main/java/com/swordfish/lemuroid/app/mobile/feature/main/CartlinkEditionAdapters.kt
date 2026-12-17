package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Host-owned, compiled adapter catalog. Reference game selection is independent of this catalog. */
internal object CartlinkEditionAdapters {
    enum class SaveDecoder {
        EMERALD_EN_V1,
    }

    enum class BattleDecoder {
        EMERALD_EN_V1,
    }

    enum class ReleaseKind {
        OFFICIAL,
        ROM_HACK,
    }

    data class Adapter(
        val id: String,
        val editionId: String,
        val revision: String,
        val releaseKind: ReleaseKind,
        val systemId: String,
        val size: Long,
        val sha1: String,
        val coreLibraryName: String,
        val saveDecoder: SaveDecoder?,
        val battleDecoder: BattleDecoder?,
        val evidence: String,
        val schemaVersion: Int = 1,
    ) {
        fun decodeSave(bytes: ByteArray): String? =
            annotate(
                when (saveDecoder) {
                    SaveDecoder.EMERALD_EN_V1 -> CartlinkEmeraldParty.decodeVerifiedSave(bytes)
                    null -> null
                },
            )

        fun nativeBattleMethod(): String? =
            when (battleDecoder) {
                BattleDecoder.EMERALD_EN_V1 -> "cartlinkEmeraldBattle"
                null -> null
            }

        fun decodeBattle(values: IntArray): String? =
            annotate(
                when (battleDecoder) {
                    BattleDecoder.EMERALD_EN_V1 -> CartlinkLiveBattle.decode(values)
                    null -> null
                },
            )

        private fun annotate(snapshot: String?): String? =
            snapshot?.let {
                JSONObject(it)
                    .put("editionId", editionId)
                    .put("adapterId", id)
                    .put("schemaVersion", schemaVersion)
                    .put("releaseKind", releaseKind.name.lowercase())
                    .toString()
            }
    }

    val registered =
        listOf(
            Adapter(
                id = "gba-emerald-en-v1",
                editionId = "emerald",
                revision = "English USA/Europe original",
                releaseKind = ReleaseKind.OFFICIAL,
                systemId = "gba",
                size = 16_777_216L,
                sha1 = "f3ae088181bf583e55daf962a92bb46f4f1d07b7",
                coreLibraryName = "libmgba_libretro_android.so",
                saveDecoder = SaveDecoder.EMERALD_EN_V1,
                battleDecoder = BattleDecoder.EMERALD_EN_V1,
                evidence = "pret/pokeemerald: symbols, save structures and species constants",
            ),
        )

    init {
        check(registered.map { it.id }.distinct().size == registered.size)
        check(
            registered.map { Triple(it.systemId, it.sha1, it.coreLibraryName) }.distinct().size ==
                registered.size,
        )
        check(registered.all { it.sha1.matches(Regex("[0-9a-f]{40}")) && it.schemaVersion == 1 })
    }

    internal fun match(
        systemId: String,
        coreLibraryName: String,
        size: Long,
        sha1: String,
    ): Adapter? =
        registered.singleOrNull {
            it.systemId == systemId && it.coreLibraryName == coreLibraryName &&
                it.size == size && it.sha1 == sha1
        }

    /** Only materialized files from the current loader; no title, header or manual edition fallback. */
    fun resolve(
        systemId: String,
        coreLibraryPath: String,
        rom: File,
    ): Adapter? {
        val coreName = File(coreLibraryPath).name
        val size = rom.length()
        if (registered.none { it.systemId == systemId && it.coreLibraryName == coreName && it.size == size }) {
            return null
        }
        if (!rom.isFile) return null
        val hash =
            runCatching {
                val digest = MessageDigest.getInstance("SHA-1")
                rom.inputStream().use { stream ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > size) return null
                        digest.update(buffer, 0, n)
                    }
                    if (total != size) return null
                }
                if (rom.length() != size) return null
                digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            }.getOrNull() ?: return null
        return match(systemId, coreName, size, hash)
    }
}
