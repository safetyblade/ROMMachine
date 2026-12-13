package com.swordfish.lemuroid.app.shared.profile

internal enum class CartBody {
    POCKET,
    ARCADE,
    SHIELD,
    SPEED,
    BUDDY,
}

internal enum class CartExpression {
    HAPPY,
    CALM,
    EXCITED,
    SLEEPY,
    BRAVE,
    CHEEKY,
    CURIOUS,
}

internal enum class CartAccessory {
    NONE,
    HEADPHONES,
    ANTENNA,
    CAPE,
    EXPLORER_PACK,
    RIBBON,
    WHEELS,
}

internal enum class CartDecal {
    NONE,
    STAR,
    ROCKET,
    DINO,
    WAVE,
    MOON,
    HEART,
    LIGHTNING,
    TREASURE,
    PAW,
    RAINBOW,
}

internal enum class CartBackground {
    MIDNIGHT,
    AMETHYST,
    OCEAN,
    SUNSET,
}

internal enum class CartIllustratedIcon {
    DINO,
    ROCKET,
    STAR,
    WHALE,
    TURTLE,
    CAT,
    PAW,
    RAINBOW,
    MOON,
    TREASURE,
    CLOUD,
    PUZZLE,
}

internal enum class CartColourway(val shell: Long, val accent: Long) {
    GILDED(0xFFD9B477, 0xFF8B643D),
    AMETHYST(0xFFB38EE7, 0xFF7454A5),
    OCEAN(0xFF79D8D2, 0xFF397D88),
    BERRY(0xFFED9AB7, 0xFFB85B88),
    SKY(0xFF91BDF6, 0xFF4A76C4),
    EMBER(0xFFF5A477, 0xFFB96243),
    DINO(0xFFA3D687, 0xFF548F60),
    MOON(0xFFD7D1F2, 0xFF8177B3),
}

/** Presentation only: never grants permissions or changes the immutable player ID. */
internal data class MiniatureCartIdentity(
    val body: CartBody = CartBody.POCKET,
    val expression: CartExpression = CartExpression.HAPPY,
    val colours: CartColourway = CartColourway.GILDED,
    val accessory: CartAccessory = CartAccessory.NONE,
    val decal: CartDecal = CartDecal.NONE,
    val background: CartBackground = CartBackground.MIDNIGHT,
) {
    companion object {
        fun randomise(random: kotlin.random.Random = kotlin.random.Random.Default) =
            MiniatureCartIdentity(
                CartBody.values().random(random),
                CartExpression.values().random(random),
                CartColourway.values().random(random),
                CartAccessory.values().random(random),
                CartDecal.values().random(random),
                CartBackground.values().random(random),
            )
    }
}

internal enum class JuniorCartPreset(val title: String, val identity: MiniatureCartIdentity) {
    DINO(
        "Dino CARTY",
        MiniatureCartIdentity(
            CartBody.BUDDY,
            CartExpression.HAPPY,
            CartColourway.DINO,
            CartAccessory.ANTENNA,
            CartDecal.DINO,
            CartBackground.OCEAN,
        ),
    ),
    ROCKET(
        "Rocket CARTY",
        MiniatureCartIdentity(
            CartBody.SPEED,
            CartExpression.EXCITED,
            CartColourway.SKY,
            CartAccessory.ANTENNA,
            CartDecal.ROCKET,
            CartBackground.AMETHYST,
        ),
    ),
    OCEAN(
        "Ocean CARTY",
        MiniatureCartIdentity(
            CartBody.POCKET,
            CartExpression.CURIOUS,
            CartColourway.OCEAN,
            CartAccessory.NONE,
            CartDecal.WAVE,
            CartBackground.OCEAN,
        ),
    ),
    STAR(
        "Star CARTY",
        MiniatureCartIdentity(
            CartBody.BUDDY,
            CartExpression.EXCITED,
            CartColourway.GILDED,
            CartAccessory.RIBBON,
            CartDecal.STAR,
            CartBackground.SUNSET,
        ),
    ),
    TREASURE(
        "Treasure CARTY",
        MiniatureCartIdentity(
            CartBody.SHIELD,
            CartExpression.BRAVE,
            CartColourway.EMBER,
            CartAccessory.EXPLORER_PACK,
            CartDecal.TREASURE,
            CartBackground.SUNSET,
        ),
    ),
    JUNGLE(
        "Jungle CARTY",
        MiniatureCartIdentity(
            CartBody.BUDDY,
            CartExpression.CHEEKY,
            CartColourway.DINO,
            CartAccessory.EXPLORER_PACK,
            CartDecal.PAW,
            CartBackground.OCEAN,
        ),
    ),
    MOON(
        "Moon CARTY",
        MiniatureCartIdentity(
            CartBody.ARCADE,
            CartExpression.SLEEPY,
            CartColourway.MOON,
            CartAccessory.HEADPHONES,
            CartDecal.MOON,
            CartBackground.AMETHYST,
        ),
    ),
    RAINBOW(
        "Rainbow CARTY",
        MiniatureCartIdentity(
            CartBody.POCKET,
            CartExpression.HAPPY,
            CartColourway.BERRY,
            CartAccessory.RIBBON,
            CartDecal.RAINBOW,
            CartBackground.SUNSET,
        ),
    ),
}

internal enum class StandardCartPreset(val title: String, val identity: MiniatureCartIdentity) {
    GILDED(
        "Gilded",
        MiniatureCartIdentity(
            CartBody.SHIELD,
            CartExpression.BRAVE,
            CartColourway.GILDED,
            CartAccessory.HEADPHONES,
            CartDecal.STAR,
            CartBackground.MIDNIGHT,
        ),
    ),
    RETRO_ARCADE(
        "Retro Arcade",
        MiniatureCartIdentity(
            CartBody.ARCADE,
            CartExpression.CALM,
            CartColourway.AMETHYST,
            CartAccessory.ANTENNA,
            CartDecal.LIGHTNING,
            CartBackground.AMETHYST,
        ),
    ),
}

/** Stable named tokens, not enum ordinals. A null registry field represents a legacy identity. */
internal data class CartProfileIdentity(
    val cart: MiniatureCartIdentity = MiniatureCartIdentity(),
    val icon: CartIllustratedIcon? = null,
) {
    fun encode(): String =
        listOf(
            "cart-v1",
            cart.body.name,
            cart.expression.name,
            cart.colours.name,
            cart.accessory.name,
            cart.decal.name,
            cart.background.name,
            icon?.name ?: "-",
        ).joinToString(":")

    companion object {
        fun decode(value: String): CartProfileIdentity? {
            val parts = value.split(':')
            if (parts.size != 8 || parts[0] != "cart-v1") return null
            return runCatching {
                CartProfileIdentity(
                    MiniatureCartIdentity(
                        CartBody.valueOf(parts[1]),
                        CartExpression.valueOf(parts[2]),
                        CartColourway.valueOf(parts[3]),
                        CartAccessory.valueOf(parts[4]),
                        CartDecal.valueOf(parts[5]),
                        CartBackground.valueOf(parts[6]),
                    ),
                    if (parts[7] == "-") null else CartIllustratedIcon.valueOf(parts[7]),
                )
            }.getOrNull()
        }

        fun forProfile(profile: ManagedProfile?): CartProfileIdentity =
            profile?.identityRecipe?.let(::decode)
                ?: CartProfileIdentity(
                    if (profile?.kind == ProfileKind.JUNIOR) {
                        JuniorCartPreset.DINO.identity
                    } else {
                        MiniatureCartIdentity()
                    },
                )
    }
}
