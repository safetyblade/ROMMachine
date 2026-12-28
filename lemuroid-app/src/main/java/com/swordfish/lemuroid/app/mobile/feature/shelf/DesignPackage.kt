package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.graphics.BitmapFactory
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32

internal fun styleJson(b: ShelfBanner) =
    JSONObject().put(
        "icon",
        b.icon,
    ).put(
        "accent",
        b.accent,
    ).put("compact", b.compact).put("pattern", b.pattern).apply {
        b.artId?.let { put("art", it) }
        if (b.effect != 0)put("effect", b.effect)
    }

internal fun readStyle(o: JSONObject) =
    ShelfBanner(
        icon = o.getString("icon"),
        accent = o.getString("accent"),
        compact = o.getBoolean("compact"),
        pattern = o.getString("pattern"),
        effect = o.optInt("effect").also { require(it in Adjustment.Atmosphere.bounds) },
        artId =
            o.optString("art").takeIf {
                it.isNotEmpty()
            }?.also { require(it in Studio06.shelfArt) },
    ).also {
        require(
            it.icon in listOf("", "★", "◆", "♥", "♫", "⚡", "●") &&
                it.accent in listOf("Theme", "Pine", "Amber", "Ocean", "Berry") &&
                CartdeckSurfaceDesign.validPattern(it.pattern),
        )
    }

internal data class PortableDesign(
    val name: String,
    val appearance: ShelfAppearance,
    val identity: CartProfileIdentity,
    val style: ShelfBanner? = null,
    val image: ByteArray? = null,
) {
    fun saved(asset: String? = null): NamedAppearance {
        require((asset == null) == (image == null))
        return NamedAppearance(
            name = name,
            baseEdition = appearance.edition,
            custom = appearance.custom,
            patternId = appearance.patternId,
            stampId = appearance.stampId,
            handheldStyle = appearance.handheldStyle,
            finishId = appearance.finishId, cartridgeStyle = appearance.cartridgeStyle,
            lighting = appearance.lighting, lettering = appearance.lettering,
            decal =
                appearance.decal?.copy(
                    assetId = requireNotNull(asset),
                ),
            playerBanner = appearance.bannerId, carty = identity.encode(), sectionStyle = style,
        )
    }
}

// A canonical stored ZIP subset. Rebuilding the exact directory seals the central and local
// headers together. No archive path ever reaches a filesystem or a general-purpose extractor.
internal object DesignPackage {
    const val MIME = "application/vnd.cartdeck.design"
    const val EXT = ".cartdeckdesign"
    private const val MAX_JSON = 32768
    private const val MAX_IMAGE = CartdeckDecalStore.MAX_IMPORT_BYTES
    private val roles =
        setOf(
            "chassis",
            "secondary",
            "bezel",
            "glass",
            "button",
            "accent",
            "onChassis",
            "onButton",
            "focus",
            "roomBackdrop",
            "shelfBackboard",
            "shelfDeck",
            "shelfLip",
            "shelfGroove",
            "edgeHighlight",
            "shelfShadow",
            "sectionDivider",
            "vacantCell",
            "sectionText",
            "focusOutline",
            "interactionAccent",
            "appBackground",
            "appSurface",
            "appSurfaceVariant",
            "appOnBackground",
            "appOnSurface",
            "appPrimary",
            "appOnPrimary",
            "appOutline", "cartShell", "cartSpine", "cartLabelField", "cartTitleText", "cartAccent", "cartDetailInk",
        )

    private fun manifest(design: PortableDesign): ByteArray {
        val a = design.appearance
        require(
            design.name.isNotBlank() && design.name.length <= 60 &&
                design.name.none {
                    it.isISOControl() || it == '[' || it == '{' || it == '/' || it == '\\'
                },
        ) { "Choose a name without slashes or control characters." }
        ShelfLayout(appearance = a.copy(profiles = emptyList(), activeProfileId = null)).validate()
        require(
            a.custom.all {
                (
                    (it.key in roles || it.key in padKeys.values || it.key in setOf("appBanner", "appDock")) &&
                        it.value in 0..0xffffffffL
                ) || Adjustment.valid(it.key, it.value)
            },
        )
        require(CartdeckBannerCatalogue.banners.any { it.id == a.bannerId })
        require((a.decal == null) == (design.image == null))
        val result =
            JSONObject().apply {
                put("format", "cartdeckdesign")
                put("version", 1)
                put("name", design.name)
                put("edition", a.edition)
                put("custom", JSONObject(a.custom.toSortedMap()))
                put("pattern", a.patternId)
                put("stamp", a.stampId)
                put("finish", a.finishId)
                a.handheldStyle?.let { id ->
                    require(Studio06.hardware.any { it.first == id })
                    put("handheldStyle", id)
                }
                a.cartridgeStyle?.let { id ->
                    require(Studio06.cartridges.any { it.first == id })
                    put("cartridgeStyle", id)
                }
                put("typography", a.lettering.json())
                put("lighting", lightingToJson(a.lighting))
                put("banner", a.bannerId)
                put("carty", design.identity.encode())
                design.style?.let { put("sectionStyle", styleJson(readStyle(styleJson(it)))) }
                a.decal?.let {
                    put(
                        "decal",
                        decalToJson(it).apply {
                            remove("assetId")
                            put("file", "decal.png")
                        },
                    )
                }
            }
        return result.toString().toByteArray().also { require(it.size <= MAX_JSON) }
    }

    private fun validatePng(bytes: ByteArray) {
        require(bytes.size in 45..MAX_IMAGE)
        val data = ByteBuffer.wrap(bytes)
        require(data.long == 0x89504e470d0a1a0aUL.toLong())
        var first = true
        var pixels = false
        while (data.hasRemaining()) {
            val length = data.int
            require(length in 0..data.remaining() - 8)
            val start = data.position()
            val kind = data.int
            require(
                if (first) {
                    kind == 0x49484452 && length == 13
                } else {
                    kind in
                        setOf(
                            0x49444154,
                            0x49454e44,
                            0x73424954,
                            0x73524742,
                            0x67414d41,
                            0x6348524d,
                            0x504c5445,
                            0x74524e53,
                            0x70485973,
                        )
                },
            )
            if (first) require(data.getInt(start + 4) in 1..1024 && data.getInt(start + 8) in 1..1024)
            first = false
            data.position(start + 4 + length)
            require(CRC32().apply { update(bytes, start, length + 4) }.value.toInt() == data.int)
            if (kind == 0x49444154) pixels = true
            if (kind == 0x49454e44) {
                require(length == 0 && !data.hasRemaining() && pixels)
                requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)).recycle()
                return
            }
        }
        error("Incomplete decal")
    }

    fun write(design: PortableDesign): ByteArray {
        design.image?.let(::validatePng)
        val json = manifest(design)
        val out = ByteBuffer.allocate(json.size + (design.image?.size ?: 0) + 512).order(ByteOrder.LITTLE_ENDIAN)
        val offsets = mutableListOf<Int>()
        val files = listOfNotNull("manifest.json" to json, design.image?.let { "decal.png" to it })

        fun short(n: Int) {
            out.putShort(n.toShort())
        }

        fun entries(directory: Boolean) {
            files.forEachIndexed { index, (name, data) ->
                if (directory) {
                    out.putInt(0x02014b50)
                    short(20)
                } else {
                    offsets.add(out.position())
                    out.putInt(0x04034b50)
                }
                short(20)
                short(0)
                short(0)
                short(0)
                short(33)
                out.putInt(CRC32().apply { update(data) }.value.toInt())
                out.putInt(data.size)
                out.putInt(data.size)
                short(name.length)
                short(0)
                if (directory) {
                    short(0)
                    short(0)
                    short(0)
                    out.putInt(0)
                    out.putInt(offsets[index])
                }
                out.put(name.toByteArray())
                if (!directory) out.put(data)
            }
        }
        entries(false)
        val offset = out.position()
        entries(true)
        val length = out.position() - offset
        out.putInt(0x06054b50)
        out.putInt(0)
        short(files.size)
        short(files.size)
        out.putInt(length)
        out.putInt(offset)
        short(0)
        return out.array().copyOf(out.position())
    }

    fun read(input: InputStream): PortableDesign {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(n > 0 && output.size() + n <= MAX_JSON + MAX_IMAGE + 512)
            output.write(buffer, 0, n)
        }
        val bytes = output.toByteArray()
        val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        fun entry(
            name: String,
            limit: Int,
        ): ByteArray {
            val start = data.position()
            require(data.remaining() >= 30 + name.length && data.int == 0x04034b50)
            val size = data.getInt(start + 18)
            require(size in 1..limit && data.getInt(start + 22) == size && data.getShort(start + 8).toInt() == 0)
            data.position(start + 30)
            require(ByteArray(name.length).also { data.get(it) }.contentEquals(name.toByteArray()))
            require(data.remaining() >= size)
            return ByteArray(size).also { data.get(it) }
        }
        val text = entry("manifest.json", MAX_JSON).toString(Charsets.UTF_8)
        // Limit recursion before handing untrusted JSON to the platform parser.
        require(text.count { it == '[' || it == '{' } <= 24)
        val o = JSONObject(text)
        require(o.getInt("version") == 1 && o.getString("format") == "cartdeckdesign")
        val palette = o.getJSONObject("custom")
        val decal = o.optJSONObject("decal")?.let { decalFromJson(it.put("assetId", UUID.randomUUID().toString())) }
        val a =
            ShelfAppearance(
                edition =
                    o.getString(
                        "edition",
                    ),
                handheldStyle = o.optString("handheldStyle").takeIf { it.isNotEmpty() },
                cartridgeStyle = o.optString("cartridgeStyle").takeIf { it.isNotEmpty() },
                custom =
                    palette.keys().asSequence().associateWith {
                        palette.getLong(it)
                    },
                patternId =
                    o.getString(
                        "pattern",
                    ),
                stampId =
                    o.getString(
                        "stamp",
                    ),
                finishId =
                    o.getString(
                        "finish",
                    ),
                lettering = WorkshopType.read(o),
                lighting = lightingFromJson(o.getJSONObject("lighting")),
                bannerId = o.getString("banner"),
                decal = decal,
            )
        val design =
            PortableDesign(
                o.getString(
                    "name",
                ),
                a,
                requireNotNull(
                    CartProfileIdentity.decode(o.getString("carty")),
                ),
                o.optJSONObject("sectionStyle")?.let(::readStyle),
                decal?.let {
                    entry("decal.png", MAX_IMAGE)
                },
            )
        require(bytes.contentEquals(write(design))) { "Invalid design archive or unsupported content." }
        return design
    }
}
