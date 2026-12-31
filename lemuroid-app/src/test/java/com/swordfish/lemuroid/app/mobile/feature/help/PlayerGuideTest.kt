package com.swordfish.lemuroid.app.mobile.feature.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGuideTest {
    @Test fun playerGuideNavigationAndRecovery()  {
        val catalog = HelpCentreCatalog
        assertEquals(18, catalog.articles.count { it.id.startsWith("guide_") })
        for (i in 1..18) {
            val article = requireNotNull(catalog.findById("guide_$i"))
            assertTrue(article.body.isNotEmpty())
            assertTrue(article.relatedIds.all { catalog.findById(it) != null })
        }
        for (q in listOf("expired permission", "missing progress", "wrestlers", "roster", "add-on", "mod", "folder")) {
            assertTrue(q, catalog.search(q).any { it.id.startsWith("guide_") })
        }
        val tree = requireNotNull(catalog.findById("guide_7")).body.single { it.startsWith("Game/") }
        for (child in listOf("PSP_GAME", "UMD_DATA.BIN", "SAVEDATA", "TEXTURES", "Cheats")) {
            assertTrue(tree.contains("\n  $child"))
        }
    }
}
