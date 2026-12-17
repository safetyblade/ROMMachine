package com.swordfish.lemuroid.app.mobile.feature.main

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * First supported save-state context adapter: unmodified English Emerald.
 * Flash save snapshots only; never reads live RAM or publishes trainer identity.
 * See docs/engineering/CARTLINK_RUNTIME_EXTRACTION.md for format sources.
 */
internal object CartlinkEmeraldParty {
    private const val ROM_SHA1 = "f3ae088181bf583e55daf962a92bb46f4f1d07b7"
    private val sizes = intArrayOf(0xf2c, 0xf80, 0xf80, 0xf80, 0xf08, 0xf80, 0xf80, 0xf80, 0xf80, 0xf80, 0xf80, 0xf80, 0xf80, 0x7d0)
    private val orders = listOf(
        "GAEM", "GAME", "GEAM", "GEMA", "GMAE", "GMEA",
        "AGEM", "AGME", "AEGM", "AEMG", "AMGE", "AMEG",
        "EGAM", "EGMA", "EAGM", "EAMG", "EMGA", "EMAG",
        "MGAE", "MGEA", "MAGE", "MAEG", "MEGA", "MEAG",
    )
    // Internal Gen III Hoenn order is not National Pokédex order.
    private val hoenn = ("treecko grovyle sceptile torchic combusken blaziken mudkip marshtomp swampert " +
        "poochyena mightyena zigzagoon linoone wurmple silcoon beautifly cascoon dustox lotad lombre ludicolo " +
        "seedot nuzleaf shiftry nincada ninjask shedinja taillow swellow shroomish breloom spinda wingull pelipper " +
        "surskit masquerain wailmer wailord skitty delcatty kecleon baltoy claydol nosepass torkoal sableye " +
        "barboach whiscash luvdisc corphish crawdaunt feebas milotic carvanha sharpedo trapinch vibrava flygon " +
        "makuhita hariyama electrike manectric numel camerupt spheal sealeo walrein cacnea cacturne snorunt glalie " +
        "lunatone solrock azurill spoink grumpig plusle minun mawile meditite medicham swablu altaria wynaut " +
        "duskull dusclops roselia slakoth vigoroth slaking gulpin swalot tropius whismur loudred exploud " +
        "clamperl huntail gorebyss absol shuppet banette seviper zangoose relicanth aron lairon aggron castform " +
        "volbeat illumise lileep cradily anorith armaldo ralts kirlia gardevoir bagon shelgon salamence beldum " +
        "metang metagross regirock regice registeel kyogre groudon rayquaza latias latios jirachi deoxys chimecho").split(" ")

    fun verifiedRom(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() != 16_777_216L) return false
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { stream ->
            val buffer = ByteArray(65536)
            var total = 0L
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                total += n
                if (total > 16_777_216L) return false
                digest.update(buffer, 0, n)
            }
            if (total != 16_777_216L) return false
        }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == ROM_SHA1
    }.getOrDefault(false)

    private fun u8(a: ByteArray, i: Int) = a[i].toInt() and 255
    private fun u16(a: ByteArray, i: Int) = u8(a, i) or (u8(a, i + 1) shl 8)
    private fun u32(a: ByteArray, i: Int): Long =
        (u16(a, i).toLong() or (u16(a, i + 2).toLong() shl 16))
    private fun checksum(a: ByteArray, offset: Int, size: Int): Int {
        var sum = 0L
        for (i in offset until offset + size step 4) sum = (sum + u32(a, i)) and 0xffffffffL
        return ((sum + (sum ushr 16)) and 65535).toInt()
    }
    private data class Slot(val index: Long, val partyOffset: Int)
    private fun slot(a: ByteArray, base: Int): Slot? {
        val seen = mutableSetOf<Int>()
        var index: Long? = null
        var party = -1
        for (n in 0 until 14) {
            val o = base + n * 4096
            val id = u16(a, o + 0xff4)
            if (id !in sizes.indices || !seen.add(id) || u32(a, o + 0xff8) != 0x08012025L) return null
            if (checksum(a, o, sizes[id]) != u16(a, o + 0xff6)) return null
            val counter = u32(a, o + 0xffc)
            if (index != null && index != counter) return null
            index = counter
            if (id == 1) party = o
        }
        return Slot(index ?: return null, party.takeIf { it >= 0 } ?: return null)
    }
    internal fun speciesLookup(species: Int): String? =
        when (species) {
            in 1..251 -> species.toString()
            in 277..411 -> hoenn.getOrNull(species - 277)
            else -> null
        }

    private fun decodeMon(a: ByteArray, o: Int, slot: Int): JSONObject? {
        val flags = u8(a, o + 19)
        if (flags and 1 != 0 || flags and 2 == 0) return null
        val pid = u32(a, o)
        val key = pid xor u32(a, o + 4)
        val plain = ByteArray(48)
        for (i in 0 until 48) plain[i] =
            (u8(a, o + 32 + i) xor ((key ushr ((i % 4) * 8)).toInt() and 255)).toByte()
        var sum = 0
        for (i in 0 until 48 step 2) sum = (sum + u16(plain, i)) and 65535
        if (sum != u16(a, o + 28)) return null
        val order = orders[(pid % 24).toInt()]
        val growth = order.indexOf('G') * 12
        val attacks = order.indexOf('A') * 12
        val misc = order.indexOf('M') * 12
        val egg = flags and 4 != 0 || u32(plain, misc + 4) and 0x40000000L != 0L
        if (egg) return JSONObject().put("slot", slot).put("egg", true)
        val species = u16(plain, growth)
        val lookup = speciesLookup(species) ?: return null
        val level = u8(a, o + 84)
        val hp = u16(a, o + 86)
        val maxHp = u16(a, o + 88)
        if (level !in 1..100 || maxHp !in 1..714 || hp > maxHp) return null
        val moves = JSONArray()
        for (i in 0 until 4) {
            val move = u16(plain, attacks + i * 2)
            val pp = u8(plain, attacks + 8 + i)
            if (move !in 0..354 || pp > 64) return null
            if (move != 0) moves.put(JSONObject().put("moveId", move).put("pp", pp))
        }
        return JSONObject().put("slot", slot).put("pokemonLookup", lookup)
            .put("level", level).put("hp", hp).put("maxHp", maxHp)
            .put("statusBits", u32(a, o + 80) and 255).put("moves", moves)
    }

    /** Caller must establish exact ROM identity first. No raw bytes retained or returned. */
    fun decodeVerifiedSave(a: ByteArray): String? {
        if (a.size != 131072) return null
        val first = slot(a, 0)
        val second = slot(a, 0xe000)
        val latest = when {
            first == null -> second
            second == null -> first
            ((second.index - first.index) and 0xffffffffL) < 0x80000000L -> second
            else -> first
        } ?: return null
        val count = u32(a, latest.partyOffset + 0x234)
        if (count !in 0L..6L) return null
        val party = JSONArray()
        for (i in 0 until count.toInt()) {
            party.put(decodeMon(a, latest.partyOffset + 0x238 + i * 100, i + 1) ?: return null)
        }
        return JSONObject().put("available", true).put("source", "cartridge-save-snapshot")
            .put("editionId", "emerald").put("live", false).put("party", party).toString()
    }
}
