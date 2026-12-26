package com.swordfish.lemuroid.app.mobile.feature.product

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GemWebsiteSourceTest {
    private val source =
        GemWebsiteSource(name = "Example", home = "https://example.com", category = "Games", template = "")

    @Test fun actualQueries() {
        val direct = source.copy(template = "https://example.com/search?q={query}")
        val disabled = source.copy(enabled = false, home = "https://disabled.example")
        val term = "Racing & puzzle"
        assertEquals(
            "https://example.com/search?q=Racing%20%26%20puzzle%20GBA",
            websiteQuery(term, "GBA", WebsiteScope.SAVED, listOf(direct, disabled)).toString(),
        )
        val page = websiteQuery(term, "GBA", WebsiteScope.SAVED, listOf(source))!!
        check(
            page.query.contains("Racing+&+puzzle+GBA") &&
                page.query.contains("site:example.com") &&
                !page.query.contains("itch.io"),
        )
        val all = websiteQuery(term, "", WebsiteScope.ALL, listOf(source, disabled))!!.query
        check(all.contains("site:itch.io") && all.contains("site:example.com") && !all.contains("disabled.example"))
        assertEquals(
            HomebrewDirectory.searchUri("Racing GBA"),
            websiteQuery("Racing", "GBA", WebsiteScope.HOMEBREW, listOf(source)),
        )
        assertNull(websiteQuery("", "GBA", WebsiteScope.ALL, listOf(source)))
        assertNull(websiteQuery("Racing", "", WebsiteScope.SAVED, listOf(disabled)))
    }

    @Test fun homeWebsiteRequiresNoQuery() {
        assertEquals("https://example.com", source.searchUri("")?.toASCIIString())
    }

    @Test fun bareAddressesNormalizeToHttps() {
        val bare = source.copy(home = " example.com/vault ", template = "example.com/search?q={query}")
        assertNull(bare.validationError())
        assertEquals("https://example.com/vault", bare.normalized().home)
        assertEquals("https://example.com/search?q=game", bare.searchUri("game")?.toASCIIString())
        assertEquals("", source.normalized().template)
        assertNotNull(source.copy(home = "http://example.com").validationError())
        assertNotNull(source.copy(home = "127.0.0.1").validationError())
        assertNotNull(source.copy(home = "example.local").validationError())
    }

    @Test fun searchEncodesReservedCharactersAndUnicode() {
        val configured = source.copy(template = "https://example.com/search?q={query}")
        assertNull(configured.validationError())
        assertEquals(
            "https://example.com/search?q=Pok%C3%A9mon%20%26%20a%2Fb",
            configured.searchUri("Pokémon & a/b")?.toASCIIString(),
        )
    }

    @Test fun rejectsOffHostTemplatesAndInvalidSchemes() {
        listOf(
            "https://example.org/search?q={query}",
            "http://example.com/search?q={query}",
            "https://example.com/{query}",
            "https://example.com/search?{query}=x",
            "https://example.com/search?q={query}&q2={query}",
            "https://example.com:8080/search?q={query}",
            "https://example.com/search?q={query}#fragment",
        ).forEach { invalid ->
            assertNotNull(invalid, source.copy(template = invalid).validationError())
        }
        listOf("file:///data/local", "https://127.0.0.1", "https://test.local", "https://a@example.com").forEach {
            assertNotNull(it, source.copy(home = it).validationError())
        }
    }
}
