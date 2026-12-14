package com.swordfish.lemuroid.app.shared.profile

internal enum class CartBody(val label: String, val family: String = "Classic", val legacyApproved: Boolean = true) {
    POCKET("Pocket"),
    ARCADE("Arcade"),
    SHIELD("Shield"),
    SPEED("Speed"),
    BUDDY("Buddy"),
    RANGER("Ranger", "Adventure / Wildbound", false),
    TITAN("Titan", "Mecha / Sentinel", false),
    SCOUT("Scout", "Sci-fi / Orbital", false),
    NOVA("Nova", "Space opera / Eternity", false),
    RELIC("Relic", "Fantasy / Kingdom", false),
}

internal enum class CartExpression(val label: String, val legacyApproved: Boolean = true) {
    HAPPY("Happy"),
    CALM("Calm"),
    EXCITED("Excited"),
    SLEEPY("Sleepy"),
    BRAVE("Brave"),
    CHEEKY("Cheeky"),
    CURIOUS("Curious"),
    FOCUSED("Focused", false),
    PROUD("Proud", false),
    DETERMINED("Determined", false),
    MISCHIEVOUS("Mischievous", false),
    WONDER("Wonder", false),
}

internal enum class CartAccessory(
    val label: String,
    val rearPlane: Boolean = false,
    val legacyApproved: Boolean = true,
) {
    NONE("None"),
    HEADPHONES("Headphones"),
    ANTENNA("Antenna"),
    CAPE("Cape", rearPlane = true),
    EXPLORER_PACK("Explorer Pack", rearPlane = true),
    RIBBON("Ribbon"),
    WHEELS("Wheels"),
    VISOR("Visor", rearPlane = false, legacyApproved = false),
    CROWN("Crown", rearPlane = false, legacyApproved = false),
    KNIGHT_CREST("Knight Crest", rearPlane = false, legacyApproved = false),
    ORBIT_RING("Orbit Ring", rearPlane = true, legacyApproved = false),
    RACER_SPOILER("Racer Spoiler", rearPlane = true, legacyApproved = false),
    HEADBAND("Headband", rearPlane = false, legacyApproved = false),
    TOOL_BELT("Tool Belt", rearPlane = false, legacyApproved = false),
    CRYSTAL_HALO("Crystal Halo", rearPlane = true, legacyApproved = false),
    PILOT_GOGGLES("Pilot Goggles", rearPlane = false, legacyApproved = false),
    ARCADE_JOYSTICK_PACK("Arcade Joystick Pack", rearPlane = true, legacyApproved = false),
    TREASURE_KEY("Treasure Key", rearPlane = false, legacyApproved = false),
    LAUREL("Laurel", rearPlane = false, legacyApproved = false),
    ENERGY_BAND("Energy Band", rearPlane = false, legacyApproved = false),
}

internal enum class CartDecal(val label: String, val legacyApproved: Boolean = true) {
    NONE("None"),
    STAR("Star"),
    ROCKET("Rocket"),
    DINO("Dino"),
    WAVE("Wave"),
    MOON("Moon"),
    HEART("Heart"),
    LIGHTNING("Lightning"),
    TREASURE("Treasure"),
    PAW("Paw"),
    RAINBOW("Rainbow"),
    CROWN("Crown", false),
    SWORD("Sword", false),
    SHIELD_CREST("Shield Crest", false),
    FLAME("Flame", false),
    SNOWFLAKE("Snowflake", false),
    ORBITAL_RING("Orbital Ring", false),
    PIXEL_SPARK("Pixel Spark", false),
    RACING_STRIPE("Racing Stripe", false),
    CRYSTAL("Crystal", false),
    RELIC_SEAL("Relic Seal", false),
    GEAR("Gear", false),
    MUSIC_NOTE("Music Note", false),
    LEAF("Leaf", false),
}

internal enum class CartBackground(val label: String, val legacyApproved: Boolean = true) {
    MIDNIGHT("Midnight"),
    AMETHYST("Amethyst"),
    OCEAN("Ocean"),
    SUNSET("Sunset"),
    FOREST("Forest", false),
    CIRCUIT_GRID("Circuit Grid", false),
    ARENA_LIGHTS("Arena Lights", false),
    KINGDOM_HALL("Kingdom Hall", false),
    FROST("Frost", false),
    STARLANE("Starlane", false),
    RELIC_SAND("Relic Sand", false),
    NEON_TRACK("Neon Track", false),
}

internal enum class CartIllustratedIcon(val label: String, val legacyApproved: Boolean = true) {
    DINO("Dino"),
    ROCKET("Rocket"),
    STAR("Star"),
    WHALE("Whale"),
    TURTLE("Turtle"),
    CAT("Cat"),
    PAW("Paw"),
    RAINBOW("Rainbow"),
    MOON("Moon"),
    TREASURE("Treasure"),
    CLOUD("Cloud"),
    PUZZLE("Puzzle"),
    KNIGHT("Knight", false),
    CRYSTAL("Crystal", false),
    GEAR("Gear", false),
    LIGHTNING_CREST("Lightning Crest", false),
    FLAG("Flag", false),
    CONTROLLER("Controller", false),
    TREASURE_KEY("Treasure Key", false),
    PLANET("Planet", false),
    RACEWAY("Raceway", false),
    MUSIC_NOTE("Music Note", false),
    FLAME("Flame", false),
    SNOWFLAKE("Snowflake", false),
}

internal enum class CartColourway(val label: String, val shell: Long, val accent: Long) {
    GILDED("Gilded", 0xFFD9B477, 0xFF8B643D),
    AMETHYST("Amethyst", 0xFFB38EE7, 0xFF7454A5),
    OCEAN("Ocean", 0xFF79D8D2, 0xFF397D88),
    BERRY("Berry", 0xFFED9AB7, 0xFFB85B88),
    SKY("Sky", 0xFF91BDF6, 0xFF4A76C4),
    EMBER("Ember", 0xFFF5A477, 0xFFB96243),
    DINO("Dino", 0xFFA3D687, 0xFF548F60),
    MOON("Moon", 0xFFD7D1F2, 0xFF8177B3),
    THUNDER("Thunder", 0xFFFFDA24, 0xFF34302A),
    CIRCUIT("Circuit", 0xFF39434B, 0xFFFFDA24),
    PEARL("Pearl", 0xFFEAF4E9, 0xFF549B9F),
    CARBON("Carbon", 0xFF4B515D, 0xFFB7C5D6),
    GLACIER("Glacier", 0xFFA6EDF5, 0xFF5683A3),
    CHROME("Chrome", 0xFFCCD7E2, 0xFF6C7E90),
    ORBITAL("Orbital", 0xFF233F74, 0xFFE1AD64),
    VANGUARD("Vanguard", 0xFF68834D, 0xFFCFBA75),
    KINGDOM("Kingdom", 0xFF9A5266, 0xFFE8C881),
    COBALT("Cobalt", 0xFF397BDC, 0xFFD7E8FC),
    SENTINEL("Sentinel", 0xFFC97435, 0xFFE7CC65),
    ETERNITY("Eternity", 0xFF9D87DB, 0xFF75E3E9),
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

internal enum class JuniorCartPreset(
    val title: String,
    val identity: MiniatureCartIdentity,
    val family: String = "Classic",
    val suggestedIcon: CartIllustratedIcon? = null,
) {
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
    THUNDER(
        "Thunder CARTY",
        MiniatureCartIdentity(
            CartBody.BUDDY,
            CartExpression.EXCITED,
            CartColourway.THUNDER,
            CartAccessory.ENERGY_BAND,
            CartDecal.LIGHTNING,
            CartBackground.CIRCUIT_GRID,
        ),
        "Electric adventure",
        CartIllustratedIcon.LIGHTNING_CREST,
    ),
    KNIGHT(
        "Knight CARTY",
        MiniatureCartIdentity(
            CartBody.RELIC,
            CartExpression.BRAVE,
            CartColourway.KINGDOM,
            CartAccessory.KNIGHT_CREST,
            CartDecal.SHIELD_CREST,
            CartBackground.KINGDOM_HALL,
        ),
        "Fantasy quests",
        CartIllustratedIcon.KNIGHT,
    ),
    RACER(
        "Racer CARTY",
        MiniatureCartIdentity(
            CartBody.SPEED,
            CartExpression.FOCUSED,
            CartColourway.COBALT,
            CartAccessory.RACER_SPOILER,
            CartDecal.RACING_STRIPE,
            CartBackground.NEON_TRACK,
        ),
        "Arcade racing",
        CartIllustratedIcon.FLAG,
    ),
    SPACE(
        "Space CARTY",
        MiniatureCartIdentity(
            CartBody.NOVA,
            CartExpression.WONDER,
            CartColourway.ORBITAL,
            CartAccessory.ORBIT_RING,
            CartDecal.ORBITAL_RING,
            CartBackground.STARLANE,
        ),
        "Space opera",
        CartIllustratedIcon.PLANET,
    ),
    CRYSTAL(
        "Crystal CARTY",
        MiniatureCartIdentity(
            CartBody.BUDDY,
            CartExpression.HAPPY,
            CartColourway.ETERNITY,
            CartAccessory.CRYSTAL_HALO,
            CartDecal.CRYSTAL,
            CartBackground.FROST,
        ),
        "Crystal fantasy",
        CartIllustratedIcon.CRYSTAL,
    ),
    MUSIC(
        "Music CARTY",
        MiniatureCartIdentity(
            CartBody.ARCADE,
            CartExpression.PROUD,
            CartColourway.BERRY,
            CartAccessory.HEADPHONES,
            CartDecal.MUSIC_NOTE,
            CartBackground.ARENA_LIGHTS,
        ),
        "Rhythm games",
        CartIllustratedIcon.MUSIC_NOTE,
    ),
    RELIC_EXPLORER(
        "Relic Explorer CARTY",
        MiniatureCartIdentity(
            CartBody.RANGER,
            CartExpression.CURIOUS,
            CartColourway.GILDED,
            CartAccessory.TREASURE_KEY,
            CartDecal.RELIC_SEAL,
            CartBackground.RELIC_SAND,
        ),
        "Treasure adventures",
        CartIllustratedIcon.TREASURE_KEY,
    ),
    FOREST(
        "Forest CARTY",
        MiniatureCartIdentity(
            CartBody.SCOUT,
            CartExpression.CHEEKY,
            CartColourway.VANGUARD,
            CartAccessory.EXPLORER_PACK,
            CartDecal.LEAF,
            CartBackground.FOREST,
        ),
        "Forest adventures",
        CartIllustratedIcon.PAW,
    ),
}

internal enum class StandardCartPreset(
    val title: String,
    val identity: MiniatureCartIdentity,
    val family: String = "Classic",
    val suggestedIcon: CartIllustratedIcon? = null,
) {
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
    THUNDER_RUNNER(
        "Thunder Runner",
        MiniatureCartIdentity(
            CartBody.SPEED,
            CartExpression.DETERMINED,
            CartColourway.THUNDER,
            CartAccessory.ENERGY_BAND,
            CartDecal.LIGHTNING,
            CartBackground.NEON_TRACK,
        ),
        "Thunder / Circuit",
        CartIllustratedIcon.LIGHTNING_CREST,
    ),
    CIRCUIT_PILOT(
        "Circuit Pilot",
        MiniatureCartIdentity(
            CartBody.SCOUT,
            CartExpression.FOCUSED,
            CartColourway.CIRCUIT,
            CartAccessory.PILOT_GOGGLES,
            CartDecal.GEAR,
            CartBackground.CIRCUIT_GRID,
        ),
        "Thunder / Circuit",
        CartIllustratedIcon.GEAR,
    ),
    ORBITAL_SCOUT(
        "Orbital Scout",
        MiniatureCartIdentity(
            CartBody.NOVA,
            CartExpression.CURIOUS,
            CartColourway.ORBITAL,
            CartAccessory.ORBIT_RING,
            CartDecal.ORBITAL_RING,
            CartBackground.STARLANE,
        ),
        "Orbital / Vanguard",
        CartIllustratedIcon.PLANET,
    ),
    KINGDOM_GUARD(
        "Kingdom Guard",
        MiniatureCartIdentity(
            CartBody.RELIC,
            CartExpression.BRAVE,
            CartColourway.KINGDOM,
            CartAccessory.KNIGHT_CREST,
            CartDecal.SHIELD_CREST,
            CartBackground.KINGDOM_HALL,
        ),
        "Relic / Kingdom",
        CartIllustratedIcon.KNIGHT,
    ),
    RELIC_HUNTER(
        "Relic Hunter",
        MiniatureCartIdentity(
            CartBody.RANGER,
            CartExpression.DETERMINED,
            CartColourway.GILDED,
            CartAccessory.TREASURE_KEY,
            CartDecal.RELIC_SEAL,
            CartBackground.RELIC_SAND,
        ),
        "Relic / Kingdom",
        CartIllustratedIcon.TREASURE_KEY,
    ),
    CRYSTAL_SAGE(
        "Crystal Sage",
        MiniatureCartIdentity(
            CartBody.RELIC,
            CartExpression.CALM,
            CartColourway.ETERNITY,
            CartAccessory.CRYSTAL_HALO,
            CartDecal.CRYSTAL,
            CartBackground.FROST,
        ),
        "Crystal / Eternity",
        CartIllustratedIcon.CRYSTAL,
    ),
    VELOCITY_ACE(
        "Velocity Ace",
        MiniatureCartIdentity(
            CartBody.SPEED,
            CartExpression.PROUD,
            CartColourway.COBALT,
            CartAccessory.RACER_SPOILER,
            CartDecal.RACING_STRIPE,
            CartBackground.NEON_TRACK,
        ),
        "Velocity / Cobalt",
        CartIllustratedIcon.RACEWAY,
    ),
    SENTINEL_UNIT(
        "Sentinel Unit",
        MiniatureCartIdentity(
            CartBody.TITAN,
            CartExpression.FOCUSED,
            CartColourway.SENTINEL,
            CartAccessory.VISOR,
            CartDecal.GEAR,
            CartBackground.CIRCUIT_GRID,
        ),
        "Fusion / Sentinel",
        CartIllustratedIcon.GEAR,
    ),
    PEARL_VOYAGER(
        "Pearl Voyager",
        MiniatureCartIdentity(
            CartBody.RANGER,
            CartExpression.WONDER,
            CartColourway.PEARL,
            CartAccessory.PILOT_GOGGLES,
            CartDecal.WAVE,
            CartBackground.OCEAN,
        ),
        "Tidal / Pearl",
        CartIllustratedIcon.WHALE,
    ),
    CARBON_ROGUE(
        "Carbon Rogue",
        MiniatureCartIdentity(
            CartBody.SCOUT,
            CartExpression.MISCHIEVOUS,
            CartColourway.CARBON,
            CartAccessory.HEADBAND,
            CartDecal.PIXEL_SPARK,
            CartBackground.ARENA_LIGHTS,
        ),
        "Ember / Carbon",
        CartIllustratedIcon.CONTROLLER,
    ),
    GLACIER_KEEPER(
        "Glacier Keeper",
        MiniatureCartIdentity(
            CartBody.TITAN,
            CartExpression.CALM,
            CartColourway.GLACIER,
            CartAccessory.LAUREL,
            CartDecal.SNOWFLAKE,
            CartBackground.FROST,
        ),
        "Glacier / Chrome",
        CartIllustratedIcon.SNOWFLAKE,
    ),
    EMBER_CHAMPION(
        "Ember Champion",
        MiniatureCartIdentity(
            CartBody.SHIELD,
            CartExpression.DETERMINED,
            CartColourway.EMBER,
            CartAccessory.TOOL_BELT,
            CartDecal.FLAME,
            CartBackground.ARENA_LIGHTS,
        ),
        "Ember / Carbon",
        CartIllustratedIcon.FLAME,
    ),
    ETERNITY_DREAMER(
        "Eternity Dreamer",
        MiniatureCartIdentity(
            CartBody.NOVA,
            CartExpression.SLEEPY,
            CartColourway.ETERNITY,
            CartAccessory.CRYSTAL_HALO,
            CartDecal.MOON,
            CartBackground.STARLANE,
        ),
        "Crystal / Eternity",
        CartIllustratedIcon.MOON,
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
