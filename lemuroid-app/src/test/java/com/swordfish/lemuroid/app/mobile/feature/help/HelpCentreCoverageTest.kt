package com.swordfish.lemuroid.app.mobile.feature.help

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpCentreCoverageTest {
    @Test fun offlineTopicsAndRecoveryLinks() {
        val catalog = HelpCentreCatalog
        val all = catalog.search("")
        assertEquals(all.size, all.distinctBy { it.id }.size)
        for (article in all) {
            assertTrue(article.id, article.body.isNotEmpty())
            assertTrue(article.id, article.relatedIds.all { catalog.findById(it) != null })
        }
        for ((query, id) in mapOf(
            "GameCube 720p" to "gamecube_picture",
            "cartpatch revision" to "cartpatch_files",
            "Riivolution resume" to "riivolution_files",
            "storage GDI" to "managed_files",
            "Vita modules" to "vita_port_data",
            "mapping multiplayer" to "controller_scope",
            "mini timer" to "cartlink_mini",
            "VMU A1" to "safesave_vmu",
        )) {
            val article = requireNotNull(catalog.findById(id))
            assertTrue(query, article in catalog.search(query, article.category))
            assertTrue(article.relatedIds.all { catalog.findById(it) != null })
        }
        assertTrue(catalog.search("VMU A1", HelpCategory.CARTLINK).isEmpty())
    }
}
