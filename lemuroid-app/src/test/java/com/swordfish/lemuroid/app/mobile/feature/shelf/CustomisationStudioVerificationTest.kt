package com.swordfish.lemuroid.app.mobile.feature.shelf

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.swordfish.lemuroid.app.mobile.feature.game.CartdeckConsoleShell
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuLink
import com.swordfish.lemuroid.app.mobile.feature.main.LemuroidTopAppBar
import com.swordfish.lemuroid.app.mobile.feature.main.MainNavigationBar
import com.swordfish.lemuroid.app.mobile.feature.main.MainRoute
import com.swordfish.lemuroid.app.mobile.feature.main.MainViewModel
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.product.LocalSafeSavePalette
import com.swordfish.lemuroid.app.mobile.feature.product.resolveSafeSavePalette
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartdeckEditionPreset
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.resolveCartdeckEdition
import com.swordfish.lemuroid.app.shared.profile.CartAccessory
import com.swordfish.lemuroid.app.shared.profile.CartBody
import com.swordfish.lemuroid.app.shared.profile.CartBuilderCategory
import com.swordfish.lemuroid.app.shared.profile.CartOptionPicker
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.StandardCartPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Automated verification and product-screen capture for CUSTOM-05 (Customisation Studio CS-01..CS-10),
 * CUSTOM-05B (Expanded CARTY inside Studio), and cross-surface appearance consistency.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CustomisationStudioVerificationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun studioHomeAndQuickThunderPreserveYellowHardwareWithDarkAppUi() {
        val thunder = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.THUNDER_ID)
        val context = compose.activity
        val resolved =
            resolveCartdeckAppearance(
                thunder,
                context.resolveCartdeckEdition(cartdeckEditionPreset(thunder.edition)),
            )
        assertEquals(Color(0xFFFFDA24), resolved.tokens.chassis)
        val materials = shelfMaterials(thunder)
        val safeSave = resolveSafeSavePalette(thunder, materials)
        assertTrue(
            "Thunder app background must remain dark for legibility",
            safeSave.backdrop.luminance() < 0.12f,
        )

        var saved: ShelfAppearance? = null
        compose.setContent {
            CustomisationStudioScreen(
                appearance = CartdeckCuratedDesigns.defaultAppearance(),
                onDismiss = {},
                onSave = { saved = it },
                initialDestination = StudioDestination.HOME,
                playerName = "Owner",
                playerKind = ProfileKind.MANAGER,
                playerIdentity = CartProfileIdentity(),
            )
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("Customisation Studio")[0].assertIsDisplayed()
        capture("studio-cs01-home").recycle()
        compose.onNodeWithText("My designs").performScrollTo()
        capture("studio-workshop").recycle()
        compose.onAllNodesWithText("Quick")[0].performScrollTo()

        // Navigate to CS-02 Quick editions and pick Thunder
        compose.onAllNodesWithText("Quick")[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Thunder").performClick()
        compose.waitForIdle()
        capture("studio-cs02-quick-thunder").recycle()

        // Apply changes and confirm Thunder persisted
        compose.onNodeWithText("Apply edition").performClick()
        compose.waitForIdle()
        assertEquals(CartdeckCuratedDesigns.THUNDER_ID, saved?.curatedDesignId)
    }

    @Test
    fun designerCollectionsCreatorCartyBannersAndAccessibilityRenderCleanly() {
        val currentDestination = androidx.compose.runtime.mutableStateOf(StudioDestination.DESIGNER)
        compose.setContent {
            androidx.compose.runtime.key(currentDestination.value) {
                CustomisationStudioScreen(
                    appearance = CartdeckCuratedDesigns.defaultAppearance(),
                    onDismiss = {},
                    onSave = {},
                    initialDestination = currentDestination.value,
                    playerName = "Alex",
                    playerKind = ProfileKind.STANDARD,
                    playerIdentity = CartProfileIdentity(),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Designer collections").assertIsDisplayed()
        val previews =
            CartdeckCuratedDesigns.designerCollections.map { design ->
                compose.onNodeWithContentDescription(
                    "${design.title} handheld and Shelf preview",
                    useUnmergedTree = true,
                ).fetchSemanticsNode().size
            }
        assertEquals(87, previews.size)
        assertEquals(82, CartdeckCuratedDesigns.designerCollections.count { !it.id.startsWith("c11-") })
        assertTrue(previews.all { it.height == previews.first().height && it.width > 0 })
        capture("studio-cs03-designer").recycle()
        compose.onNodeWithText("Ascension").performScrollTo()
        capture("consistent-designer").recycle()
        compose.onNodeWithText("Console Heritage").performScrollTo().performClick()
        compose.onNodeWithText("Showing 20 of 87 collections").performScrollTo().assertIsDisplayed()
        capture("custom08-heritage").recycle()
        compose.onNodeWithText("Living Worlds").performScrollTo().performClick()
        compose.onNodeWithText("Showing 5 of 87 collections").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Bright Editions").performScrollTo().performClick()
        compose.onNodeWithText("Showing 12 of 87 collections").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Petal Circuit").performScrollTo()
        capture("bright-filter").recycle()
        compose.onNodeWithText("All").performScrollTo().performClick()
        compose.onNodeWithText("Search by collection name or genre").performTextInput("Ascension")
        capture("c06-designer").recycle()

        // CS-05 Creator
        currentDestination.value = StudioDestination.CREATOR
        compose.waitForIdle()
        compose.onNodeWithText("Creator workshop").assertIsDisplayed()
        capture("studio-cs05-creator").recycle()
        compose.onNodeWithText("Handheld").performClick()
        compose.onNodeWithText("Find hardware").performScrollTo().performTextInput("Ascen")
        compose.onNodeWithText("Ascension").performScrollTo().performClick()
        capture("c06-creator").recycle()

        // CS-07 My designs
        currentDestination.value = StudioDestination.MY_DESIGNS
        compose.waitForIdle()
        compose.onNodeWithText("My designs").assertIsDisplayed()
        capture("studio-cs07-my-designs").recycle()

        // CS-08 My CARTY
        currentDestination.value = StudioDestination.MY_CARTY
        compose.waitForIdle()
        compose.onNodeWithText("My CARTY").assertIsDisplayed()
        capture("studio-cs08-carty").recycle()
        compose.onNodeWithText("Presets").performScrollTo().performClick()
        compose.onNodeWithText("Find standard presets").performScrollTo().performTextInput("Ascension")
        capture("c06-carty").recycle()

        // CS-09 Player banners
        currentDestination.value = StudioDestination.PLAYER_BANNERS
        compose.waitForIdle()
        compose.onNodeWithText("Player banners").assertIsDisplayed()
        capture("studio-cs09-banners").recycle()

        // CS-10 Accessibility
        currentDestination.value = StudioDestination.ACCESSIBILITY
        compose.waitForIdle()
        compose.onNodeWithText("Accessibility").assertIsDisplayed()
        capture("studio-cs10-accessibility").recycle()
    }

    @Test
    @Config(sdk = [28], application = Application::class, qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun compactLandscapeStudioKeepsActionsAndLivePreviewReachable() {
        var dismissed = false
        var saved: ShelfAppearance? = null
        compose.setContent {
            CustomisationStudioScreen(
                appearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.LIGHT_ID),
                onDismiss = { dismissed = true },
                onSave = { saved = it },
                initialDestination = StudioDestination.HOME,
                playerName = "Owner",
                playerKind = ProfileKind.MANAGER,
                playerIdentity = CartProfileIdentity(),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("Apply").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        capture("studio-landscape").recycle()

        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertTrue(dismissed)
        assertEquals(null, saved)
    }

    @Test
    fun thunderAppearanceConsistencyAcrossLibraryAndSafeSaveSurfaces() {
        val thunder = CartdeckCuratedDesigns.apply(ShelfAppearance(), CartdeckCuratedDesigns.THUNDER_ID)
        var backgroundColor = Color.Unspecified
        var primaryColor = Color.Unspecified
        var safeSaveBackdrop = Color.Unspecified
        compose.setContent {
            CartridgeLibraryTheme(appearance = thunder) {
                backgroundColor = MaterialTheme.colorScheme.background
                primaryColor = MaterialTheme.colorScheme.primary
                CartdeckSafeSaveTheme {
                    val palette = LocalSafeSavePalette.current
                    safeSaveBackdrop = palette.backdrop
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = palette.backdrop,
                        contentColor = palette.creamInk,
                    ) {
                        Column(Modifier.padding(20.dp)) {
                            Text("Appearance consistency · Thunder", style = MaterialTheme.typography.headlineSmall)
                            Text("Hardware shell #FFDA24 · Dark app UI #211E16")
                            CartdeckConsoleHardwarePreview(appearance = thunder, height = 220.dp)
                            PlayerBannerCard(
                                banner = CartdeckBannerCatalogue.byId("thunder-circuit"),
                                playerName = "Owner",
                                identity = CartProfileIdentity(),
                                subtitle = CartdeckCuratedDesigns.displayTitle(thunder),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertEquals(Color(0xFF211E16), backgroundColor)
        assertEquals(Color(0xFF211E16), safeSaveBackdrop)
        assertFalse("Primary accent must not revert to default purple", primaryColor == Color(0xFF6650A4))
        capture("appearance-consistency-thunder").recycle()
    }

    @Test
    @Config(qualifiers = "w412dp-h892dp-mdpi")
    fun cataloguePortrait() = renderCatalogue(false)

    @Test
    @Config(qualifiers = "w840dp-h430dp-land-mdpi")
    fun catalogueWide() = renderCatalogue(true)

    @Test
    fun authoredDesignerWorkshop() {
        compose.setContent {
            Column {
                listOf("ascension", "phantom-spirit", "roxy-retro-lounge", "ring-general").forEach {
                    val design = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c06-$it")
                    CartridgeLibraryTheme(design) {
                        Surface {
                            Column {
                                Text(CartdeckCuratedDesigns.displayTitle(design))
                                CartdeckConsoleHardwarePreview(design, 146.dp, landscape = true)
                            }
                        }
                    }
                }
            }
        }
        capture("owner-designer").recycle()
    }

    private fun renderCatalogue(landscape: Boolean) {
        val stage = androidx.compose.runtime.mutableStateOf(0)
        val mode = if (landscape)"wide" else "portrait"
        val all = Studio06.designers
        compose.setContent {
            val i = stage.value
            val original = CartdeckCuratedDesigns.apply(ShelfAppearance(), all[i].id)
            val appearance = if (i == 1)original.copy(lighting = Studio06.lighting[i].third) else original
            val avatar =
                Studio06.matches[all[i].id]?.let { StandardCartPreset.valueOf(it) }
                    ?: StandardCartPreset.entries.filter { it.name.startsWith("C06_") }[i % 22]
            CartridgeLibraryTheme(appearance) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                    ) {
                        Text(all[i].title, style = MaterialTheme.typography.titleLarge)
                        PlayerBannerCard(
                            Studio06.players[i],
                            "Alex",
                            CartProfileIdentity(avatar.identity),
                            all[i].materialSummary,
                        )
                        SectionBanner("Arcade", Studio06.sections[i].third)
                        if (!landscape)SectionBanner("Racing", Studio06.sections[(i + 1) % all.size].third)
                        val height = if (landscape)104.dp else 184.dp
                        androidx.compose.foundation.layout.Row {
                            CartdeckConsoleHardwarePreview(appearance, height, Modifier.weight(1f), landscape)
                            com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckAppearancePreview(
                                appearance,
                                Modifier.weight(1f),
                                height,
                                landscape,
                            )
                        }
                        if (!landscape)CartdeckApplicationUiPreview(appearance, height = 148.dp)
                        Text(if (i == 1)"Static lighting · " + appearance.lighting.intensity + "%" else "Lighting off")
                    }
                }
            }
        }
        for (i in all.indices) {
            compose.runOnIdle { stage.value = i }
            compose.waitForIdle()
            val bitmap = capture("c06-$mode-" + all[i].id)
            check(bitmap.width > 0 && bitmap.height > 0)
            bitmap.recycle()
        }
    }

    @Test
    @Config(qualifiers = "w412dp-h850dp-mdpi")
    fun mixedProfile() {
        val avatar =
            StandardCartPreset.entries.last().identity.copy(
                body = CartBody.POCKET,
                accessory = CartAccessory.C06_ENERGY_ARC,
            )
        val appearance =
            CartdeckCuratedDesigns.apply(
                ShelfAppearance(),
                "c06-ascension",
            ).copy(
                custom =
                    Studio06.hardware.first().third +
                        Studio06.shelf.last().third + Studio06.ui[1].third + Studio06.cartridges[2].third,
                cartridgeStyle = Studio06.cartridges[2].first,
            )
        compose.setContent {
            CartridgeLibraryTheme(appearance) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(12.dp)) {
                        PlayerBannerCard(Studio06.players[1], "Alex", CartProfileIdentity(avatar), "My CARTY")
                        CoordinatedLivePreview(appearance, StudioPreviewMode.SHELF, {})
                        CartOptionPicker(CartBuilderCategory.BODY, avatar, {})
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("c06-mixed").recycle()
    }

    @Test
    @Config(qualifiers = "w412dp-h892dp-mdpi")
    fun lightingComparisons() {
        val state = androidx.compose.runtime.mutableStateOf(ShelfAppearance())
        compose.setContent {
            val look = state.value
            CartridgeLibraryTheme(look) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(12.dp)) {
                        CartdeckConsoleHardwarePreview(look, 356.dp)
                        CartdeckConsoleHardwarePreview(look, 205.dp, landscape = true)
                        com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckAppearancePreview(
                            look,
                            height = 216.dp,
                        )
                        ShelfRail(look.lighting, look.highContrast)
                    }
                }
            }
        }
        val designs = listOf("c06-ascension", CartdeckCuratedDesigns.THUNDER_ID, "c06-phantom-spirit")
        for (id in designs) {
            val design = CartdeckCuratedDesigns.apply(ShelfAppearance(), id)
            val light =
                CartdeckLighting(
                    mode = CartdeckLighting.MODE_STATIC,
                    intensity = 90,
                    colour = 0xFF17F1FF,
                    finish = "neon",
                )

            fun shot(
                name: String,
                recipe: CartdeckLighting,
            ): Bitmap {
                compose.runOnIdle { state.value = design.copy(lighting = recipe) }
                compose.waitForIdle()
                return capture("c07-$id-$name")
            }
            val off = shot("off", light.copy(mode = CartdeckLighting.MODE_OFF))
            val on = shot("neon", light)
            assertFalse(off.sameAs(on))
            val dim = shot("dim", light.copy(intensity = 15))
            assertFalse(dim.sameAs(on))
            val solid = shot("solid", light.copy(finish = "solid"))
            val glow = shot("glow", light.copy(finish = "glow"))
            assertFalse(solid.sameAs(glow))
            assertFalse(glow.sameAs(on))
            val zero = shot("zero", light.copy(intensity = 0))
            assertTrue(off.sameAs(zero))
            listOf(off, on, dim, solid, glow, zero).forEach { it.recycle() }
        }
    }

    @Test
    @Config(qualifiers = "w844dp-h412dp-land-mdpi")
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun lightingControls() {
        lateinit var input: androidx.compose.ui.input.InputModeManager
        var applied: ShelfAppearance? = null
        compose.setContent {
            input = androidx.compose.ui.platform.LocalInputModeManager.current
            CustomisationStudioScreen(
                appearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c06-ascension"),
                onDismiss = {
                },
                onSave = { applied = it },
                initialDestination = StudioDestination.CREATOR,
                initialCreatorDomain = CreatorDomain.LIGHTING,
            )
        }
        compose.onNodeWithText("Static").performScrollTo().performClick()
        compose.onNodeWithText("Neon").performScrollTo().performClick()
        compose.onNodeWithText("+5%").performScrollTo().performClick()
        capture("c07-controls").recycle()
        compose.onNodeWithText("Restore applied lighting").performScrollTo().performClick()
        compose.onNodeWithText("Static").performScrollTo().performClick()
        compose.onNodeWithText("Find lighting").performScrollTo().performTextInput("Ascen")
        compose.onNodeWithText("Ascension").performScrollTo().assertIsDisplayed()
        capture("c07-recipes").recycle()
        compose.runOnIdle { input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        compose.onNodeWithText("Ascension").performSemanticsAction(SemanticsActions.RequestFocus)
            .assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("Apply draft").performClick()
        assertEquals(Studio06.lighting.first().third, requireNotNull(applied).lighting)
    }

    @Test
    @Config(qualifiers = "w412dp-h892dp-mdpi")
    fun protectedHardwareLighting() {
        val light = CartdeckLighting(mode = "static", colour = 0xff00ffff, intensity = 100, finish = "neon")
        val recipe = androidx.compose.runtime.mutableStateOf(light)
        val contrast = androidx.compose.runtime.mutableStateOf(false)
        val aperture = Rect(22f, 90f, 390f, 380f)
        val buttons = listOf(Rect(24f, 604f, 177f, 760f), Rect(235f, 604f, 388f, 760f))
        val design = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c06-ascension")
        val tokens =
            resolveCartdeckAppearance(
                design,
                compose.activity.resolveCartdeckEdition(cartdeckEditionPreset(design.edition)),
            ).tokens
        compose.setContent {
            CartdeckConsoleShell(
                tokens,
                aperture,
                Rect(0f, 0f, 412f, 892f),
                false,
                buttons,
                lighting = recipe.value,
                highContrast = contrast.value,
            )
        }

        fun snap(
            name: String,
            value: CartdeckLighting,
        ): Bitmap {
            compose.runOnIdle { recipe.value = value }
            compose.waitForIdle()
            return capture("c07-shell-" + name)
        }
        val disabled = light.copy(mode = "off")
        val before = snap("off", disabled)
        val after = snap("on", light)
        assertFalse(before.sameAs(after))
        for (rect in buttons + aperture) {
            val a =
                Bitmap.createBitmap(
                    before,
                    rect.left.toInt(),
                    rect.top.toInt(),
                    rect.width.toInt(),
                    rect.height.toInt(),
                )
            val b =
                Bitmap.createBitmap(
                    after,
                    rect.left.toInt(),
                    rect.top.toInt(),
                    rect.width.toInt(),
                    rect.height.toInt(),
                )
            assertTrue("Lighting painted into protected rectangle " + rect, a.sameAs(b))
            a.recycle()
            b.recycle()
        }
        for (zone in listOf("screen", "side-rails", "control-wells")) {
            val single = snap(zone, light.copy(zones = setOf(zone)))
            assertFalse(zone, before.sameAs(single))
            single.recycle()
        }
        compose.runOnIdle { contrast.value = true }
        val high = snap("contrast", light)
        val highOff = snap("contrast-off", disabled)
        assertTrue(high.sameAs(highOff))
        listOf(before, after, high, highOff).forEach { it.recycle() }
    }

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xhdpi")
    fun landscapeProductChrome() = productChrome("landscape")

    @Test
    @Config(qualifiers = "w393dp-h852dp-port-xhdpi")
    fun portraitProductChrome() = productChrome("portrait")

    private fun productChrome(orientation: String) {
        val destinations =
            listOf(
                MainRoute.HOME,
                MainRoute.GEM,
                MainRoute.CARTVAULT,
                MainRoute.CARTLINK,
                MainRoute.SAFESAVE,
                MainRoute.SETTINGS,
            )
        val route = androidx.compose.runtime.mutableStateOf(destinations.first())
        val fonts =
            WorkshopType(mapOf(TypeArea.Headings to Lettering.Technical, TypeArea.Interface to Lettering.Modern))
        compose.setContent {
            CartridgeLibraryTheme(ShelfAppearance(lettering = fonts)) {
                val nav = androidx.navigation.compose.rememberNavController()
                androidx.compose.material3.Scaffold(
                    topBar = { LemuroidTopAppBar(route.value, nav, MainViewModel.UiState(), {}, onOpenProfiles = {}) },
                    bottomBar = { MainNavigationBar(route.value, nav) },
                ) { padding ->
                    Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
                        repeat(18) { androidx.compose.material3.Text("Row " + it) }
                        androidx.compose.material3.Text("End of content")
                    }
                }
            }
        }
        destinations.forEach { target ->
            compose.runOnIdle { route.value = target }
            compose.waitForIdle()
            val avatar = compose.onNodeWithContentDescription("Active player identity", useUnmergedTree = true)
            avatar.assertIsDisplayed()
            val bounds = avatar.getUnclippedBoundsInRoot()
            assertTrue(bounds.top >= 0.dp && bounds.height >= 40.dp)
            val last = compose.onNodeWithText("End of content").performScrollTo().assertIsDisplayed()
            val dock = compose.onNodeWithText("Shelf", useUnmergedTree = true)
            assertTrue(last.getUnclippedBoundsInRoot().bottom <= dock.getUnclippedBoundsInRoot().top)
            if (target == MainRoute.CARTVAULT) {
                compose.onNodeWithContentDescription("Help").assertIsDisplayed()
            }
            capture("$orientation-" + target.name).recycle()
        }
    }

    @Test
    fun independentTypeRoles() {
        for (letter in Lettering.entries) {
            val settings = WorkshopType(mapOf(TypeArea.Headings to letter))
            val type = ProductType(settings)
            val original = ProductType(WorkshopType())
            check(type.theme.titleMedium == letter.style(original.theme.titleMedium))
            check(type.theme.labelSmall == letter.style(original.theme.labelSmall))
            val independent = ProductType(WorkshopType(mapOf(TypeArea.Interface to letter)))
            check(independent.theme.titleLarge == original.theme.titleLarge)
            check(independent.theme.bodyLarge == letter.style(original.theme.bodyLarge))
            check(independent.theme.labelSmall == letter.style(original.theme.labelSmall))
            val labels = ProductType(WorkshopType(mapOf(TypeArea.Labels to letter)))
            check(labels.badge == letter.style(original.badge))
            check(labels.spine == letter.style(original.spine))
            check(labels.face == letter.style(original.face))
            check(type.badge == original.badge)
            check(type.face == original.face && type.spine == original.spine)
            check(type.player == original.player && type.profileControl == original.profileControl)
            check(type.section == original.section && type.nameplate == original.nameplate)
            check(WorkshopType.read(org.json.JSONObject().put("typography", settings.json())) == settings)
        }
    }

    @Test
    @Config(qualifiers = "w393dp-h852dp-port-xhdpi")
    fun typePortrait() = typeMatrix("portrait", false)

    @Test
    @Config(qualifiers = "w852dp-h393dp-land-xhdpi")
    fun typeLandscape() = typeMatrix("landscape", true)

    private fun typeMatrix(
        mode: String,
        wide: Boolean,
    ) {
        val routes =
            listOf(
                MainRoute.HOME,
                MainRoute.GEM,
                MainRoute.CARTVAULT,
                MainRoute.CARTLINK,
                MainRoute.SAFESAVE,
                MainRoute.SETTINGS,
            )
        val route = androidx.compose.runtime.mutableStateOf(routes.first())
        val face = androidx.compose.runtime.mutableStateOf(Lettering.Original)
        compose.setContent {
            val look = ShelfAppearance(lettering = WorkshopType(TypeArea.entries.associateWith { face.value }))
            CartridgeLibraryTheme(look) {
                val nav = androidx.navigation.compose.rememberNavController()
                androidx.compose.material3.Scaffold(
                    topBar = { LemuroidTopAppBar(route.value, nav, MainViewModel.UiState(), {}, onOpenProfiles = {}) },
                    bottomBar = { MainNavigationBar(route.value, nav) },
                ) { inset ->
                    val labels: @androidx.compose.runtime.Composable () -> Unit = {
                        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                            PlayerBannerCard(
                                Studio06.players[1],
                                "Taylor",
                                CartProfileIdentity(StandardCartPreset.entries.last().identity),
                                "Current player",
                            )
                            SectionBanner("Racing", Studio06.sections[0].third)
                            GameMenuLink("Appearance") {}
                        }
                    }
                    val workshop: @androidx.compose.runtime.Composable () -> Unit = {
                        Column {
                            Text("Creator workshop", style = MaterialTheme.typography.titleLarge)
                            CoordinatedLivePreview(
                                look,
                                StudioPreviewMode.SHELF,
                                {},
                                compactHeight = if (wide) 134.dp else 184.dp,
                            )
                        }
                    }
                    Column(Modifier.padding(inset).padding(10.dp)) {
                        if (wide) {
                            Row(
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) { labels() }
                                Column(Modifier.weight(1f)) { workshop() }
                            }
                        } else {
                            labels()
                            workshop()
                        }
                    }
                }
            }
        }
        for (target in routes) {
            for (letter in listOf(Lettering.Original, Lettering.Classic)) {
                compose.runOnIdle {
                    route.value = target
                    face.value = letter
                }
                compose.waitForIdle()
                compose.onNodeWithText("Creator workshop").assertIsDisplayed()
                capture("type-$mode-${target.name}-$letter").recycle()
            }
        }
    }

    @Test
    @Config(qualifiers = "w412dp-h892dp-mdpi")
    fun brightEditionsAndDetails() {
        val state = androidx.compose.runtime.mutableStateOf(ShelfAppearance())
        compose.setContent {
            val look = state.value
            CartridgeLibraryTheme(look) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(12.dp)) {
                        StudioProductionHandheldPreview(look, StudioHandheldSystem.SNES, false, 420.dp)
                        com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckAppearancePreview(
                            look,
                            height = 238.dp,
                        )
                        repeat(3) { ShelfRail(look.lighting, look.highContrast, it) }
                    }
                }
            }
        }

        fun shot(
            name: String,
            value: ShelfAppearance,
        ): Bitmap {
            compose.runOnIdle { state.value = value }
            compose.waitForIdle()
            return capture("bright-$name")
        }
        val blue = CartdeckLighting(mode = "static", colour = 0xff2481ffL, zones = setOf("side-rails"))
        val base = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c06-ascension").copy(lighting = blue)
        val before = shot("ascension", base)
        val unchanged = mutableListOf<String>()
        for (role in detailLabels.keys) {
            val key = padKeys[role] ?: role
            val updated = base.copy(custom = base.custom + (key to 0xff02efffL))
            val result = shot("ascension-$role", updated)
            if (before.sameAs(result)) unchanged.add(role)
            result.recycle()
        }
        before.recycle()
        val bright = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c08-petal-circuit")
        val off = shot("off", bright)
        for (name in listOf("Candy Shop", "Aurora Ribbon", "Petal Circuit lighting")) {
            val recipe = Studio06.lighting.single { it.second == name }.third
            val on = shot(name.replace(' ', '-'), bright.copy(lighting = recipe))
            assertFalse(name, off.sameAs(on))
            on.recycle()
        }
        off.recycle()
        assertTrue(unchanged.toString(), unchanged.isEmpty())
    }

    @Test
    @Config(qualifiers = "w844dp-h412dp-land-mdpi")
    fun brightWorkshopNavigation() {
        compose.setContent {
            CustomisationStudioScreen(
                appearance = CartdeckCuratedDesigns.apply(ShelfAppearance(), "c08-petal-circuit"),
                onDismiss = {},
                onSave = {},
                initialDestination = StudioDestination.CREATOR,
                initialCreatorDomain = CreatorDomain.HARDWARE,
            )
        }
        compose.onNodeWithText("Details · colours").performScrollTo().performClick()
        compose.onNodeWithText("Hardware inlay", substring = true).performScrollTo().assertIsDisplayed()
        capture("bright-details").recycle()
        compose.onNodeWithText("Reset all details in this group").performScrollTo().performClick()
        compose.onNodeWithText("Apply draft").assertIsDisplayed()
    }

    @Test
    fun motionFromOverviewAndSelectedShelf() {
        val sections = listOf(ShelfSection("amber", "Amber"), ShelfSection("cool", "Glacier"))
        val amber = studioCollection(ShelfAppearance(), "c06-ascension")
        var saved = ShelfAppearance().scoped(setOf("amber"), amber)
        compose.setContent {
            CustomisationStudioScreen(saved, {}, { saved = it }, sections = sections)
        }
        compose.onNodeWithText("Motion & Effects").performScrollTo().performClick()
        compose.onNodeWithText("Environment").performScrollTo().performClick()
        compose.onNodeWithText("Energy layer").performScrollTo().assertIsDisplayed()
        capture("custom13-environment").recycle()
        compose.onNodeWithText("Shelf appearance · Global").performScrollTo().performClick()
        compose.onNodeWithText("Editing · Amber · Independent").assertExists()
        compose.onNodeWithText("Glacier").performScrollTo().performClick()
        compose.onNodeWithText("Copy · Amber").performScrollTo().performClick()
        compose.onNodeWithText("Edit selected (1)").performClick()
        compose.onNodeWithText("Apply · 1").performClick()
        compose.runOnIdle { assertEquals(amber, saved.forSection("cool")) }
    }

    @Test
    fun appliedAscensionUsesThePublishedSectionAndClock() {
        val first =
            com.swordfish.lemuroid.lib.library.db.entity.Game(
                id = 1,
                title = "Atlas",
                systemId = "gb",
                fileName = "atlas.gb",
                fileUri = "content://test/atlas",
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 0,
            )
        val games = listOf(first, first.copy(id = 2, title = "Orbit", fileUri = "content://test/orbit"))
        val data =
            ShelfLayout().reconcile(games.associate { shelfGameKey(it.systemId, it.fileUri) to it.title })
                .setFacing("game:" + shelfGameKey(first.systemId, first.fileUri), CartridgeFacing.FRONT)
        val id = data.sections.single().id
        val amber = studioCollection(ShelfAppearance(), "c06-ascension")
        val app = ShelfAppearance().scoped(setOf(id), amber)
        val restored = decode(encode(data.copy(appearance = app)))
        val clock = StudioClock()
        compose.setContent {
            CartridgeLibraryTheme(app) {
                androidx.compose.runtime.CompositionLocalProvider(LocalStudioClock provides clock) {
                    SectionSurface(restored.appearance, id) { resolved ->
                        check(resolved == amber && resolved.lighting.active(CartdeckLighting.SHELF_RAIL))
                        ShelfBoard(restored.copy(appearance = resolved), games, {}, {}, drawRoomBackdrop = false)
                    }
                }
            }
        }
        compose.onNodeWithContentDescription("Atlas, GB, front facing").assertIsDisplayed()
        compose.onNodeWithContentDescription("Orbit, GB, spine facing").assertIsDisplayed()
        compose.runOnIdle { clock.time.longValue = 1100 }
        val before = capture("custom13-ascension-applied")
        compose.runOnIdle { clock.time.longValue = 3900 }
        val after = capture("custom13-ascension-rise")
        assertFalse(before.sameAs(after))
        before.recycle()
        after.recycle()
    }

    @Test
    fun installationCueRequiresSuccessAndDemoReplays() {
        val clock = StudioClock()
        val complete = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalStudioClock provides clock) {
                Celebration(complete.value, CartEvent.INSTALL)
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        com.swordfish.lemuroid.app.shared.profile.CartyMotionEditor(CartProfileIdentity(), true) {}
                    }
                }
            }
        }
        compose.runOnIdle {
            assertEquals(CartEvent.HELLO, clock.cue)
            clock.time.longValue = 73
            complete.value = true
        }
        compose.runOnIdle {
            assertEquals(CartEvent.INSTALL, clock.cue)
            assertEquals(73L, clock.cueTime)
        }
        repeat(2) { i ->
            compose.runOnIdle { clock.time.longValue = 140L + i }
            compose.onNodeWithText("Demonstrate personality").performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(CartEvent.DEMO, clock.cue)
                assertEquals(140L + i, clock.cueTime)
            }
        }
    }

    private fun capture(name: String): Bitmap {
        lateinit var captured: Bitmap
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            assertTrue("DecorView must have non-zero size", view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val image = File("build/reports/product-screens", "$name.png")
            check(image.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
            image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            captured = bitmap
        }
        return captured
    }

    @Test
    @Config(qualifiers = "w412dp-h892dp-mdpi")
    fun mediaAndLettering() {
        val media = StandardCartPreset.entries.filter { it.name.startsWith("C07_MEDIA_") }
        check(media.size == 12)
        compose.setContent {
            CartridgeLibraryTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("My CARTY", style = MaterialTheme.typography.titleLarge)
                        for (row in media.chunked(3)) {
                            androidx.compose.foundation.layout.Row {
                                for (preset in row) {
                                    com.swordfish.lemuroid.app.shared.profile.MiniatureCartAvatar(
                                        preset.identity,
                                        preset.name,
                                        Modifier.size(124.dp),
                                    )
                                }
                            }
                        }
                        for (face in Lettering.entries) {
                            Text(face.name + " · Player 01", style = face.style(MaterialTheme.typography.headlineSmall))
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        capture("custom08-media").recycle()
    }

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-mdpi")
    fun cartySide() = pinnedCharacter("landscape")

    @Test
    @Config(qualifiers = "w393dp-h852dp-port-mdpi")
    fun cartyTop() = pinnedCharacter("portrait")

    private fun pinnedCharacter(orientation: String) {
        compose.setContent {
            CustomisationStudioScreen(
                appearance = CartdeckCuratedDesigns.defaultAppearance(),
                onDismiss = {},
                onSave = {},
                initialDestination = StudioDestination.MY_CARTY,
                playerName = "Alex",
                playerKind = ProfileKind.STANDARD,
                playerIdentity = CartProfileIdentity(),
            )
        }
        val art = compose.onNodeWithContentDescription("Live CARTY preview for Alex", useUnmergedTree = true)
        val before = art.assertIsDisplayed().getUnclippedBoundsInRoot()
        compose.onNodeWithText("Motion").performScrollTo().performClick()
        compose.onNodeWithText("Curious").performScrollTo().performClick()
        compose.onNodeWithText("Personality · Curious").performScrollTo().assertIsDisplayed()
        assertEquals(before, art.assertIsDisplayed().getUnclippedBoundsInRoot())
        capture("custom11-motion-$orientation").recycle()
        compose.onNodeWithText("Presets").performScrollTo().performClick()
        compose.onNodeWithText("Find standard presets").performScrollTo().performTextInput("Ascension")
        compose.onNodeWithText("Save identity").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        assertTrue(before == art.assertIsDisplayed().getUnclippedBoundsInRoot())
        capture("persistent-$orientation").recycle()
    }
}
