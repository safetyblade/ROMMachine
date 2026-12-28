package com.swordfish.lemuroid.app.mobile.feature.shelf

internal object StudioEleven {
    private fun edition(
        world: Long,
        id: String,
        title: String,
        description: String,
        night: Long,
        panel: Long,
        shell: Long,
        glow: Long,
        rim: Long,
        pattern: String,
        seal: String,
    ): CartdeckCuratedDesign {
        val ink = 0xFFFFFBF7L
        val black = 0xFF0B0A13L
        return CartdeckCuratedDesign(
            id,
            title,
            description,
            "original",
            mapOf(
                "studio.Source" to world,
                "chassis" to shell, "secondary" to panel, "bezel" to night, "glass" to black,
                "button" to panel, "accent" to glow, "onChassis" to ink, "onButton" to ink, "focus" to rim,
                "roomBackdrop" to night, "shelfBackboard" to panel, "shelfDeck" to shell,
                "shelfLip" to glow, "shelfGroove" to night, "edgeHighlight" to rim,
                "shelfShadow" to black, "sectionDivider" to shell, "vacantCell" to panel,
                "sectionText" to ink, "focusOutline" to rim, "interactionAccent" to rim,
                "appBackground" to night, "appSurface" to panel, "appSurfaceVariant" to shell,
                "appOnBackground" to ink, "appOnSurface" to ink, "appPrimary" to glow,
                "appOnPrimary" to black, "appOutline" to rim,
                "cartShell" to shell, "cartSpine" to panel, "cartLabelField" to night,
                "cartTitleText" to ink, "cartAccent" to glow, "cartDetailInk" to rim,
            ),
            pattern,
            seal,
            materialSummary = description,
        )
    }

    val designs =
        listOf(
            edition(
                1, "c11-prism-palace", "Prism Palace", "Pearl enamel with faceted pastel light",
                0xFF201737L, 0xFF352651L, 0xFF614781L, 0xFFFFBCDCL, 0xFF95FAF6L,
                CartdeckSurfaceDesign.PATTERN_CRYSTAL_FILIGREE, CartdeckSurfaceDesign.STAMP_ARCANA,
            ),
            edition(
                2, "c11-enchanted-grove", "Enchanted Grove", "Fireflies over fern silhouettes and amber resin",
                0xFF081E1AL, 0xFF12382BL, 0xFF246047L, 0xFF9FF5BAL, 0xFFFFDD81L,
                CartdeckSurfaceDesign.PATTERN_CONTOUR, CartdeckSurfaceDesign.STAMP_SUMMIT,
            ),
            edition(
                3, "c11-chrome-society", "Chrome Society", "Champagne rings and mirror silver on graphite",
                0xFF17181BL, 0xFF282A31L, 0xFF494D58L, 0xFFFFDDB0L, 0xFFE3EEFFL,
                CartdeckSurfaceDesign.PATTERN_DIAGONAL, CartdeckSurfaceDesign.STAMP_CHEVRON,
            ),
            edition(
                4, "c11-midnight-aurora", "Midnight Aurora", "Polar curtains above a deep blue glass horizon",
                0xFF070E26L, 0xFF132042L, 0xFF1E4268L, 0xFF8BE9FFL, 0xFF79FFD3L,
                CartdeckSurfaceDesign.PATTERN_ICE_FACETS, CartdeckSurfaceDesign.STAMP_SONAR_SHELL,
            ),
            edition(
                5, "c11-disco-dream", "Disco Dream", "Mirror tiles and holographic violet under stage lights",
                0xFF220F2BL, 0xFF41173FL, 0xFF752B66L, 0xFFFF8AE2L, 0xFFFFDC83L,
                CartdeckSurfaceDesign.PATTERN_PIXEL_GRID, CartdeckSurfaceDesign.STAMP_SIGNAL,
            ),
        )
}
