package com.swordfish.lemuroid.app.shared.profile

internal enum class CartBody {
    CLASSIC,
    POCKET,
    ARCADE,
    ORBIT,
}

internal enum class CartExpression {
    HAPPY,
    CURIOUS,
    COOL,
    SLEEPY,
}

internal enum class CartColourway(val shell: Long, val accent: Long) {
    SIGNATURE(0xFF7654B8, 0xFFFFD477),
    JUNGLE(0xFF438A62, 0xFFBDE68B),
    OCEAN(0xFF397BB8, 0xFF9DE8F5),
    SUNSET(0xFFE47765, 0xFFFFD477),
    MOON(0xFF555D99, 0xFFC9CFFF),
    RAINBOW(0xFFBC79CA, 0xFF8CE4D3),
}

internal enum class CartAccessory {
    NONE,
    DINO,
    ROCKET,
    CROWN,
    LEAF,
    MOON,
}

internal enum class CartDecal {
    NONE,
    STAR,
    WAVE,
    TREASURE,
    RAINBOW,
}

internal enum class CartBackground {
    NONE,
    SPACE,
    GARDEN,
    SEA,
    SUNRISE,
}

/** Presentation only: never grants permissions or changes the immutable player ID. */
internal data class MiniatureCartIdentity(
    val body: CartBody = CartBody.CLASSIC,
    val expression: CartExpression = CartExpression.HAPPY,
    val colours: CartColourway = CartColourway.SIGNATURE,
    val accessory: CartAccessory = CartAccessory.NONE,
    val decal: CartDecal = CartDecal.NONE,
    val background: CartBackground = CartBackground.NONE,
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
        "Dino CART",
        MiniatureCartIdentity(
            colours = CartColourway.JUNGLE,
            accessory = CartAccessory.DINO,
        ),
    ),
    ROCKET(
        "Rocket CART",
        MiniatureCartIdentity(
            body = CartBody.ORBIT,
            accessory = CartAccessory.ROCKET,
            background = CartBackground.SPACE,
        ),
    ),
    OCEAN(
        "Ocean CART",
        MiniatureCartIdentity(
            colours = CartColourway.OCEAN,
            decal = CartDecal.WAVE,
            background = CartBackground.SEA,
        ),
    ),
    STAR(
        "Star CART",
        MiniatureCartIdentity(
            decal = CartDecal.STAR,
            background = CartBackground.SPACE,
        ),
    ),
    TREASURE(
        "Treasure CART",
        MiniatureCartIdentity(
            colours = CartColourway.SUNSET,
            decal = CartDecal.TREASURE,
            accessory = CartAccessory.CROWN,
        ),
    ),
    JUNGLE(
        "Jungle CART",
        MiniatureCartIdentity(
            colours = CartColourway.JUNGLE,
            accessory = CartAccessory.LEAF,
            background = CartBackground.GARDEN,
        ),
    ),
    MOON(
        "Moon CART",
        MiniatureCartIdentity(
            colours = CartColourway.MOON,
            accessory = CartAccessory.MOON,
            background = CartBackground.SPACE,
        ),
    ),
    RAINBOW(
        "Rainbow CART",
        MiniatureCartIdentity(
            colours = CartColourway.RAINBOW,
            decal = CartDecal.RAINBOW,
            background = CartBackground.SUNRISE,
        ),
    ),
}
