package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckAppearancePreview
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType
import com.swordfish.lemuroid.app.shared.input.AlertDialog
import com.swordfish.lemuroid.app.shared.input.Dialog
import com.swordfish.lemuroid.app.shared.profile.CartBuilderCategory
import com.swordfish.lemuroid.app.shared.profile.CartIconPicker
import com.swordfish.lemuroid.app.shared.profile.CartOptionPicker
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.profile.JuniorCartPreset
import com.swordfish.lemuroid.app.shared.profile.MiniatureCartIdentity
import com.swordfish.lemuroid.app.shared.profile.ProfileIdentityArtwork
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.QuickPickPresetCard
import com.swordfish.lemuroid.app.shared.profile.StandardCartPreset
import com.swordfish.lemuroid.app.shared.profile.StandardQuickPickPresetCard
import kotlinx.coroutines.launch
import java.util.UUID

enum class StudioDestination(val code: String, val title: String) {
    HOME("CS-01", "Customisation Studio"),
    QUICK("CS-02", "Quick editions"),
    DESIGNER("CS-03", "Designer collections"),
    DESIGN_DETAILS("CS-04", "Design details"),
    CREATOR("CS-05", "Creator workshop"),
    FULL_PREVIEW("CS-06", "Full preview"),
    MY_DESIGNS("CS-07", "My designs"),
    MY_CARTY("CS-08", "My CARTY"),
    PLAYER_BANNERS("CS-09", "Player banners"),
    ACCESSIBILITY("CS-10", "Accessibility"),
}

enum class CreatorDomain(val title: String) {
    HARDWARE("Hardware"),
    CARTRIDGES("Cartridges"),
    SHELF("Shelf"),
    DECORATION("Decoration"),
    LIGHTING("Lighting"),
    INTERFACE("Interface"),
    TYPE("Typography"),
    MOTION("Motion & Effects"),
    MATERIALS("Materials"),
    CLIP("Clip-on controller"),
}

enum class StudioPreviewMode(val title: String) {
    SHELF("Shelf"),
    HANDHELD("Handheld"),
    APPLICATION("Application"),
}

data class CartdeckPlayerBanner(
    val id: String,
    val title: String,
    val subtitle: String,
    val startArgb: Long,
    val endArgb: Long,
    val accentArgb: Long,
    val patternId: String,
)

object CartdeckBannerCatalogue {
    val banners: List<CartdeckPlayerBanner> =
        listOf(
            CartdeckPlayerBanner(
                "signature",
                "Signature Midnight",
                "Midnight enamel with neon pink and cyan highlights",
                0xFF13131AL,
                0xFF282132L,
                0xFF19F5DAL,
                CartdeckSurfaceDesign.PATTERN_NONE,
            ),
            CartdeckPlayerBanner(
                "thunder-circuit",
                "Thunder Circuit",
                "Dark charcoal carbon with electric-yellow traces",
                0xFF151617L,
                0xFF343020L,
                0xFFFFDA24L,
                CartdeckSurfaceDesign.PATTERN_ENERGY_TRACES,
            ),
            CartdeckPlayerBanner(
                "tidal-pearl",
                "Tidal Pearl",
                "Deep sea slate with sea-glass current lines",
                0xFF12252FL,
                0xFF286A79L,
                0xFF83DCD5L,
                CartdeckSurfaceDesign.PATTERN_OCEAN_CURRENTS,
            ),
            CartdeckPlayerBanner(
                "ember-carbon",
                "Ember Carbon",
                "Heated carbon weave and forged amber highlights",
                0xFF1D1918L,
                0xFF46312BL,
                0xFFF38D4AL,
                CartdeckSurfaceDesign.PATTERN_HEAT_WEAVE,
            ),
            CartdeckPlayerBanner(
                "glacier-chrome",
                "Glacier Chrome",
                "Frosted alloy and crisp cyan speed facets",
                0xFF14242DL,
                0xFF2F4956L,
                0xFFA6ECFFL,
                CartdeckSurfaceDesign.PATTERN_ICE_FACETS,
            ),
            CartdeckPlayerBanner(
                "retro-1989",
                "Retro 1989",
                "Classic handheld grid with burgundy accent",
                0xFFDAD5C6L,
                0xFFF1EDE1L,
                0xFF8A3152L,
                CartdeckSurfaceDesign.PATTERN_PIXEL_GRID,
            ),
            CartdeckPlayerBanner(
                "orbital-vanguard",
                "Orbital Vanguard",
                "Armour composite olive with gold orbital bearings",
                0xFF111916L,
                0xFF29372BL,
                0xFFF0B447L,
                CartdeckSurfaceDesign.PATTERN_ORBITAL_BEARINGS,
            ),
            CartdeckPlayerBanner(
                "relic-kingdom",
                "Relic Kingdom",
                "Forest enamel and aged temple masonry",
                0xFF172218L,
                0xFF304532L,
                0xFFE0C27AL,
                CartdeckSurfaceDesign.PATTERN_TEMPLE_MASONRY,
            ),
            CartdeckPlayerBanner(
                "velocity-cobalt",
                "Velocity Cobalt",
                "High-speed cobalt lanes and arcade gold trim",
                0xFF101B35L,
                0xFF2257B5L,
                0xFFFFD255L,
                CartdeckSurfaceDesign.PATTERN_VELOCITY_LANES,
            ),
            CartdeckPlayerBanner(
                "fusion-sentinel",
                "Fusion Sentinel",
                "Burnished armour plating and emerald telemetry",
                0xFF261818L,
                0xFF47282AL,
                0xFF8BE6A0L,
                CartdeckSurfaceDesign.PATTERN_SENTINEL_PANELS,
            ),
            CartdeckPlayerBanner(
                "crystal-eternity",
                "Crystal Eternity",
                "Starlit indigo with silver crystal filigree",
                0xFF14192DL,
                0xFF384C7BL,
                0xFFB5B2FFL,
                CartdeckSurfaceDesign.PATTERN_CRYSTAL_FILIGREE,
            ),
            CartdeckPlayerBanner(
                "circuit-grand-prix",
                "Circuit Grand Prix",
                "Racing crimson and checkered apex geometry",
                0xFF20191DL,
                0xFF472A30L,
                0xFFF4DA73L,
                CartdeckSurfaceDesign.PATTERN_GRID_AND_APEX,
            ),
        ) + ProductionRecipes.players

    fun byId(id: String?): CartdeckPlayerBanner = banners.firstOrNull { it.id == id } ?: banners.first()
}

@Composable
internal fun PlayerBannerCard(
    banner: CartdeckPlayerBanner,
    playerName: String,
    identity: CartProfileIdentity,
    subtitle: String,
    highContrast: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val start = if (highContrast) Color.Black else Color(banner.startArgb)
    val end = if (highContrast) Color(0xFF141414) else Color(banner.endArgb)
    val accent = if (highContrast) Color.White else Color(banner.accentArgb)
    val ink = readableColor(Color.White, listOf(start, end), 4.5f)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 104.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Brush.horizontalGradient(listOf(start, end)))
                .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(18.dp)),
    ) {
        if (!highContrast) {
            Studio06.profileArt[banner.id]?.let {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(it),
                    null,
                    Modifier.matchParentSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    alignment = Alignment.CenterEnd,
                )
            }
        }
        if (!highContrast && banner.patternId != CartdeckSurfaceDesign.PATTERN_NONE) {
            Canvas(Modifier.matchParentSize()) {
                drawCartdeckSurfaceDesign(
                    patternId = banner.patternId,
                    stampId = CartdeckSurfaceDesign.STAMP_NONE,
                    frame = Rect(0f, 0f, size.width, size.height),
                    exclusions = emptyList(),
                    lineColour = accent,
                    stampColour = accent,
                    cellSize = 36.dp.toPx(),
                    clearance = 0f,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileIdentityArtwork(identity, "Player CARTY for $playerName", Modifier.size(68.dp))
            val bright = banner.id.startsWith("c08-") && !highContrast
            val caption =
                if (bright) {
                    Modifier.background(start.copy(alpha = .96f), RoundedCornerShape(8.dp)).padding(6.dp)
                } else {
                    Modifier
                }
            Column(Modifier.weight(1f).then(caption), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    playerName,
                    style =
                        ProductType(LocalShelfAppearance.current.lettering).player,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ink.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    banner.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = readableColor(accent, listOf(start, end), if (bright)4.5f else 3f),
                )
            }
        }
    }
}

internal val creatorDomainRoles: Map<CreatorDomain, List<Pair<String, String>>> =
    mapOf(
        CreatorDomain.HARDWARE to
            listOf(
                "chassis" to "Chassis",
                "secondary" to "Side rails",
                "bezel" to "Bezel",
                "glass" to "Screen surround",
                "button" to "Buttons",
                "accent" to "Hardware accent",
                "onChassis" to "Shell lettering",
                "onButton" to "Button lettering",
                "focus" to "Hardware focus",
            ),
        CreatorDomain.CARTRIDGES to
            listOf(
                "cartShell" to "Cartridge body tint", "cartSpine" to "Spine",
                "cartAccent" to "Cartridge highlight", "cartLabelField" to "Label field", "cartTitleText" to "Title",
            ),
        CreatorDomain.SHELF to
            listOf(
                "roomBackdrop" to "Room backdrop",
                "shelfBackboard" to "Shelf backboard",
                "shelfDeck" to "Shelf deck",
                "shelfLip" to "Shelf rail lip",
                "shelfGroove" to "Shelf groove",
                "edgeHighlight" to "Machined edge",
                "shelfShadow" to "Shelf shadow",
                "sectionDivider" to "Section divider",
                "vacantCell" to "Empty slot",
                "sectionText" to "Section lettering",
                "focusOutline" to "Shelf focus outline",
                "interactionAccent" to "Interaction accent",
            ),
        CreatorDomain.INTERFACE to
            listOf(
                "appBackground" to "App background",
                "appSurface" to "App surface",
                "appSurfaceVariant" to "Card surface",
                "appBanner" to "Product banner",
                "appDock" to "Navigation background",
                "appOnBackground" to "Background text",
                "appOnSurface" to "Surface text",
                "appPrimary" to "Primary action",
                "appOnPrimary" to "Primary action text",
                "appOutline" to "Outline & border",
            ),
    )

@Composable
internal fun CartdeckApplicationUiPreview(
    appearance: ShelfAppearance,
    modifier: Modifier = Modifier,
    height: Dp = 152.dp,
    landscape: Boolean = false,
) {
    CartridgeLibraryTheme(appearance = appearance) {
        val scheme = MaterialTheme.colorScheme
        val materials = shelfMaterials(appearance)
        val banner = appearance.panelColour("appBanner", materials.roomBackdrop, materials.sectionText)
        val dock = appearance.panelColour("appDock", materials.shelfBackboard, materials.sectionText)
        Surface(
            modifier =
                modifier
                    .fillMaxWidth()
                    .height(height)
                    .livingFinish(appearance, false, 0, 2)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, scheme.outline, RoundedCornerShape(12.dp)),
            color = scheme.background,
            contentColor = scheme.onBackground,
        ) {
            if (landscape) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Production landscape side navigation rail
                    Surface(
                        modifier = Modifier.width(84.dp).fillMaxHeight(),
                        shape = RoundedCornerShape(10.dp),
                        color = dock,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                    ) {
                        Column(
                            Modifier.padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(7.dp),
                                color = scheme.primary,
                                contentColor = scheme.onPrimary,
                            ) {
                                Text(
                                    "Shelf",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                )
                            }
                            listOf("GEM", "Vault", "CARTLINK").forEach { nav ->
                                Text(
                                    nav,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = materials.sectionText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    // Landscape content pane
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().background(banner),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "CARTDECK · Landscape",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = materials.sectionText,
                                maxLines = 1,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = scheme.primary,
                                contentColor = scheme.onPrimary,
                            ) {
                                Text(
                                    "Continue",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = scheme.surface,
                            contentColor = scheme.onSurface,
                            border = BorderStroke(1.dp, scheme.outline),
                        ) {
                            Column(
                                Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    "Settings, Profiles & Shelf",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    "Coordinated dark or light UI surfaces stay crisp across all destinations.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().background(banner),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "CARTDECK",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = materials.sectionText,
                            maxLines = 1,
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ) {
                            Text(
                                "Continue",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        color = scheme.surface,
                        contentColor = scheme.onSurface,
                        border = BorderStroke(1.dp, scheme.outline),
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "Settings & Profiles",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                            )
                            Text(
                                "Coordinated app palette stays readable independently of hardware colour.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = scheme.surfaceVariant,
                            border = BorderStroke(1.5.dp, scheme.primary),
                        ) {
                            Text(
                                "Focused",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = scheme.surfaceVariant.copy(alpha = 0.55f),
                        ) {
                            Text(
                                "Disabled",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurface.copy(alpha = 0.5f),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CoordinatedLivePreview(
    appearance: ShelfAppearance,
    mode: StudioPreviewMode,
    onModeChange: (StudioPreviewMode) -> Unit,
    onFullPreview: (() -> Unit)? = null,
    compactHeight: Dp = 168.dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewTabs(mode, onModeChange)
        if (onFullPreview != null) {
            TextButton(onClick = onFullPreview, modifier = Modifier.fillMaxWidth()) { Text("Full preview") }
        }
        when (mode) {
            StudioPreviewMode.SHELF -> CartdeckAppearancePreview(appearance, height = compactHeight)
            StudioPreviewMode.HANDHELD -> {
                if (appearance.authoredDetails(false).isNotEmpty() || padKeys.values.any { it in appearance.custom } ||
                    appearance.lighting.zoneOverrides.isNotEmpty()
                ) {
                    StudioProductionHandheldPreview(appearance, StudioHandheldSystem.SNES, false, compactHeight)
                } else {
                    CartdeckConsoleHardwarePreview(appearance, height = compactHeight)
                }
            }
            StudioPreviewMode.APPLICATION -> CartdeckApplicationUiPreview(appearance, height = compactHeight)
        }
    }
}

/**
 * Unified CARTDECK Customisation Studio implementing CS-01 through CS-10 over the
 * existing ShelfAppearance / ShelfStore / CartdeckAppearanceResolver / CARTY authority.
 */
@Composable
internal fun CustomisationStudioDialog(
    appearance: ShelfAppearance,
    onDismiss: () -> Unit,
    onSave: (ShelfAppearance) -> Unit,
    initialDestination: StudioDestination = StudioDestination.HOME,
    exchange: DesignExchange? = null,
    initialCreatorDomain: CreatorDomain = CreatorDomain.HARDWARE,
    playerName: String = "Owner",
    playerKind: ProfileKind = ProfileKind.MANAGER,
    playerIdentity: CartProfileIdentity = CartProfileIdentity(),
    canEditIdentity: Boolean = true,
    onSaveIdentity: ((CartProfileIdentity) -> Unit)? = null,
    onSwitchPlayer: (() -> Unit)? = null,
    sections: List<ShelfSection> = emptyList(),
    onPublish: (ShelfAppearance, Map<String, ShelfBanner?>) -> Unit = { look, _ -> onSave(look) },
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        CustomisationStudioScreen(
            appearance = appearance,
            onDismiss = onDismiss,
            onSave = onSave,
            initialDestination = initialDestination,
            initialCreatorDomain = initialCreatorDomain, exchange = exchange,
            playerName = playerName,
            playerKind = playerKind,
            playerIdentity = playerIdentity,
            canEditIdentity = canEditIdentity,
            onSaveIdentity = onSaveIdentity,
            onSwitchPlayer = onSwitchPlayer,
            sections = sections,
            onPublish = onPublish,
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun CustomisationStudioScreen(
    appearance: ShelfAppearance,
    onDismiss: () -> Unit,
    onSave: (ShelfAppearance) -> Unit,
    initialDestination: StudioDestination = StudioDestination.HOME,
    exchange: DesignExchange? = null,
    initialCreatorDomain: CreatorDomain = CreatorDomain.HARDWARE,
    playerName: String = "Owner",
    playerKind: ProfileKind = ProfileKind.MANAGER,
    playerIdentity: CartProfileIdentity = CartProfileIdentity(),
    canEditIdentity: Boolean = true,
    onSaveIdentity: ((CartProfileIdentity) -> Unit)? = null,
    onSwitchPlayer: (() -> Unit)? = null,
    sections: List<ShelfSection> = emptyList(),
    onPublish: (ShelfAppearance, Map<String, ShelfBanner?>) -> Unit = { look, _ -> onSave(look) },
    modifier: Modifier = Modifier,
) {
    var destination by remember(initialDestination) { mutableStateOf(initialDestination) }
    val history = remember(initialDestination) { StudioHistory() }

    var creatorDomain by remember(initialCreatorDomain) { mutableStateOf(initialCreatorDomain) }

    fun visit(
        next: StudioDestination,
        domain: CreatorDomain = creatorDomain,
    ) {
        history.visit(destination, next, creatorDomain, domain)
        creatorDomain = domain
        destination = next
    }
    var savedBanners by remember { mutableStateOf(sections.associate { it.id to it.banner }) }
    var bannerEdits by remember { mutableStateOf(emptyMap<String, ShelfBanner?>()) }
    var bannerExpanded by remember { mutableStateOf(false) }

    fun publish(look: ShelfAppearance) {
        onPublish(look, bannerEdits)
        savedBanners = savedBanners + bannerEdits
        bannerEdits = emptyMap()
    }
    var showScope by remember { mutableStateOf(false) }
    var pendingScope by remember(showScope) { mutableStateOf<Set<String>?>(null) }
    var targets by remember { mutableStateOf(emptySet<String>()) }
    var inherit by remember { mutableStateOf(false) }
    var retain by remember { mutableStateOf(false) }
    val clock = LocalStudioClock.current
    var previewMode by remember {
        mutableStateOf(
            if (initialDestination == StudioDestination.CREATOR) {
                initialCreatorDomain.preview()
            } else {
                StudioPreviewMode.SHELF
            },
        )
    }
    var fullPreviewLandscape by remember { mutableStateOf(false) }

    // Saved baseline tracked inside Studio so Apply keeps Studio open with an accurate baseline.
    var appliedBaseline by remember { mutableStateOf(appearance) }
    var appliedIdentityBaseline by remember { mutableStateOf(playerIdentity) }

    // Draft appearance state (strictly local until Apply).
    var edition by remember { mutableStateOf(appearance.edition) }
    var highContrast by remember { mutableStateOf(appearance.highContrast) }
    var clipPanel by remember { mutableStateOf(appearance.clipPanel) }
    var reducedMotion by remember { mutableStateOf(appearance.reducedMotion) }
    val overrides = remember { mutableStateMapOf<String, Long>().apply { putAll(appearance.custom) } }
    val named = remember { mutableStateListOf<NamedAppearance>().apply { addAll(appearance.profiles) } }
    var selectedProfileId by remember { mutableStateOf(appearance.activeProfileId) }
    var originalDesignId by remember { mutableStateOf(appearance.curatedDesignId) }
    var selectedDesignId by remember { mutableStateOf(appearance.curatedDesignId) }
    var patternId by remember { mutableStateOf(appearance.patternId) }
    var stampId by remember { mutableStateOf(appearance.stampId) }
    var handheldStyle by remember { mutableStateOf(appearance.handheldStyle) }
    var cartridgeStyle by remember { mutableStateOf(appearance.cartridgeStyle) }
    var finishId by remember { mutableStateOf(appearance.finishId) }
    var bannerId by remember { mutableStateOf(appearance.bannerId) }
    var decal by remember { mutableStateOf(appearance.decal) }
    var lettering by remember { mutableStateOf(appearance.lettering) }
    var lighting by remember { mutableStateOf(appearance.lighting) }
    var modified by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    // Designer collection inspection + filtering
    var designerSearch by remember { mutableStateOf("") }
    var designerFilter by remember { mutableStateOf("All") }
    var inspectedDesignId by remember { mutableStateOf(CartdeckCuratedDesigns.designerCollections.first().id) }

    // Creator workshop state
    var pickerRole by remember { mutableStateOf<String?>(null) }
    var lightingPicker by remember { mutableStateOf(false) }

    // My Designs dialogs
    var nameAction by remember { mutableStateOf<String?>(null) }
    var typedName by remember { mutableStateOf("") }
    var renameTargetId by remember { mutableStateOf<String?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<NamedAppearance?>(null) }
    var confirmDirtyAction by remember { mutableStateOf<String?>(null) }
    var warning by remember { mutableStateOf<String?>(null) }

    // My CARTY local draft (CS-08)
    var cartyDraft by remember { mutableStateOf(playerIdentity) }
    var cartyTab by remember { mutableStateOf(if (playerKind == ProfileKind.JUNIOR) "Presets" else "Build") }
    var cartyCategory by remember { mutableStateOf(CartBuilderCategory.BODY) }
    var cartySavedNotice by remember { mutableStateOf<String?>(null) }

    // Personal decal staging
    val context = LocalContext.current
    val decalStore = remember(context) { CartdeckDecalStore(context) }
    val coroutineScope = rememberCoroutineScope()
    val stagedAssets = remember { mutableStateListOf<String>() }
    var appliedAssets by remember { mutableStateOf(emptySet<String>()) }
    DisposableEffect(decalStore) {
        onDispose {
            stagedAssets.filterNot { it in appliedAssets }.forEach(decalStore::discard)
        }
    }
    val imagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                coroutineScope.launch {
                    runCatching { decalStore.importImage(uri) }
                        .onSuccess { id ->
                            stagedAssets.add(id)
                            decal = CartdeckPersonalDecal(assetId = id)
                            modified = true
                            warning = null
                            statusMessage = null
                        }.onFailure { warning = it.message ?: "Could not import artwork" }
                }
            }
        }

    val baseRoles = studioPresetRoles(edition)
    val originalRoles = studioPresetRoles("original")
    val pinkRoles = studioPresetRoles("pink")
    val greenRoles = studioPresetRoles("green")

    fun draftPalette(): Map<String, Long> {
        val id = originalDesignId
        return if (modified && id != null) {
            overrides.toMap() + (Adjustment.Origin.key to id.motionKey().toLong())
        } else {
            overrides.toMap()
        }
    }

    fun currentDraft() =
        ShelfAppearance(
            edition = edition,
            custom = draftPalette(),
            sectionLooks = appliedBaseline.sectionLooks,
            highContrast = highContrast,
            reducedMotion = reducedMotion,
            clipPanel = clipPanel,
            profiles = named.toList(),
            activeProfileId = if (modified) null else selectedProfileId,
            curatedDesignId = if (modified) null else selectedDesignId,
            patternId = patternId,
            stampId = stampId,
            decal = decal,
            lettering = lettering, lighting = lighting,
            handheldStyle = handheldStyle,
            finishId = finishId, cartridgeStyle = cartridgeStyle,
            bannerId = bannerId,
        )
    val draft = currentDraft()
    val scopedBaseline = targets.firstOrNull()?.let { appliedBaseline.forSection(it) } ?: appliedBaseline
    val changed =
        if (targets.isEmpty()) {
            draft != appliedBaseline
        } else {
            val look = draft.copy(sectionLooks = emptyMap(), activeProfileId = null, profiles = emptyList())
            targets.any { id ->
                appliedBaseline.forSection(id).copy(
                    sectionLooks = emptyMap(), activeProfileId = null, profiles = emptyList(),
                ) != look
            }
        }
    val isDirty = changed || bannerEdits.isNotEmpty() || cartyDraft != appliedIdentityBaseline

    fun detachHardware() {
        if (handheldStyle == null)return
        val current = draft.forHandheld()
        handheldStyle = null
        finishId = current.finishId
        patternId = current.patternId
        stampId = current.stampId
    }

    fun loadLook(look: ShelfAppearance) {
        inherit = false
        edition = look.edition
        highContrast = look.highContrast
        reducedMotion = look.reducedMotion
        clipPanel = look.clipPanel
        overrides.clear()
        overrides.putAll(look.custom)
        named.clear()
        named.addAll(appliedBaseline.profiles)
        selectedProfileId = look.activeProfileId
        originalDesignId = look.curatedDesignId
        selectedDesignId = originalDesignId
        patternId = look.patternId
        stampId = look.stampId
        handheldStyle = look.handheldStyle
        cartridgeStyle = look.cartridgeStyle
        finishId = look.finishId
        bannerId = look.bannerId
        decal = look.decal
        lettering = look.lettering
        lighting = look.lighting
        modified = false
        statusMessage = null
        warning = null
    }

    fun discardUnapplied() {
        bannerEdits = emptyMap()
        loadLook(targets.firstOrNull()?.let { appliedBaseline.forSection(it) } ?: appliedBaseline)
        cartyDraft = appliedIdentityBaseline
        warning = null
        cartySavedNotice = null
        statusMessage = "Unapplied changes discarded."
    }

    fun selectFactoryQuick(id: String) {
        val previous = Adjustment.Character.read(draft)
        if (canEditIdentity && cartyDraft.motion.personality < 0 && previous > 0) {
            cartyDraft = cartyDraft.copy(motion = cartyDraft.motion.copy(personality = previous))
        }
        originalDesignId = CartdeckCuratedDesigns.byId(id)?.id
        if (id in listOf("original", "pink", "green")) {
            edition = id
            overrides.clear()
            selectedProfileId = null
            selectedDesignId = null
            patternId = CartdeckSurfaceDesign.PATTERN_NONE
            stampId = CartdeckSurfaceDesign.STAMP_NONE
            handheldStyle = null
            cartridgeStyle = null
            finishId = CartdeckSurfaceDesign.FINISH_NONE
            decal = null
            lighting = CartdeckLighting()
        } else {
            val applied = studioCollection(draft, id, retain)
            edition = applied.edition
            overrides.clear()
            overrides.putAll(applied.custom)
            selectedProfileId = null
            selectedDesignId = applied.curatedDesignId
            patternId = applied.patternId
            stampId = applied.stampId
            handheldStyle = applied.handheldStyle
            cartridgeStyle = applied.cartridgeStyle
            finishId = applied.finishId
            decal = null
            lighting = applied.lighting
        }
        modified = false
        warning = null
        statusMessage = null
    }

    fun selectCuratedDesign(design: CartdeckCuratedDesign) {
        val before = currentDraft()
        val authored =
            CartdeckCuratedDesigns.byId(
                originalDesignId,
            )?.let { studioCollection(before, it.id) }
        selectFactoryQuick(design.id)
        clock?.signal(CartEvent.COLLECTION)
        if (retain) {
            overrides.putAll(
                before.custom.filter { (key, value) ->
                    key != Adjustment.Source.key && key != Adjustment.Origin.key &&
                        authored?.custom?.get(key) != value
                },
            )
            if (before.lighting != authored?.lighting)lighting = before.lighting
            if (before.patternId != authored?.patternId)patternId = before.patternId
            if (before.stampId != authored?.stampId)stampId = before.stampId
            if (before.finishId != authored?.finishId)finishId = before.finishId
            if (before.cartridgeStyle != authored?.cartridgeStyle)cartridgeStyle = before.cartridgeStyle
            if (before.handheldStyle != authored?.handheldStyle)handheldStyle = before.handheldStyle
            decal = before.decal
            modified = true
        }
    }

    fun selectPersonalDesign(item: NamedAppearance) {
        originalDesignId = null
        edition = item.baseEdition
        overrides.clear()
        overrides.putAll(item.custom)
        selectedProfileId = item.id
        selectedDesignId = null
        patternId = item.patternId
        stampId = item.stampId
        handheldStyle = item.handheldStyle
        cartridgeStyle = item.cartridgeStyle
        finishId = item.finishId
        bannerId = item.playerBanner ?: bannerId
        if (canEditIdentity) item.carty?.let { CartProfileIdentity.decode(it) }?.let { cartyDraft = it }
        decal = item.decal
        lettering = item.lettering
        lighting = item.lighting
        modified = false
        warning = null
        statusMessage = null
    }

    fun changeRoleColour(
        role: String,
        value: Color,
    ) {
        val proposed = overrides.toMap() + (role to studioLongColour(value))
        val surface = shelfMaterials(ShelfAppearance(edition, proposed, highContrast, reducedMotion))
        val appBg = proposed["appBackground"]?.let { Color(it.toInt()) } ?: surface.roomBackdrop
        val appSurf = proposed["appSurface"]?.let { Color(it.toInt()) } ?: surface.shelfBackboard
        val appPrim = proposed["appPrimary"]?.let { Color(it.toInt()) } ?: surface.interactionAccent
        val unsafe =
            when (role) {
                "sectionText" -> colorContrast(value, surface.shelfBackboard) < 4.5f
                "focusOutline" ->
                    colorContrast(value, surface.shelfBackboard) < 3f ||
                        colorContrast(value, surface.vacantCell) < 3f
                "onChassis", "padOnChassis" ->
                    colorContrast(
                        value,
                        Color(proposed["chassis"]?.toInt() ?: baseRoles.getValue("chassis").toArgb()),
                    ) < 4.5f
                "onButton", "padOnButton" ->
                    colorContrast(
                        value,
                        Color(proposed["button"]?.toInt() ?: baseRoles.getValue("button").toArgb()),
                    ) < 4.5f
                "appOnBackground" -> colorContrast(value, appBg) < 4.5f
                "appOnSurface" -> colorContrast(value, appSurf) < 4.5f
                "appOnPrimary" -> colorContrast(value, appPrim) < 4.5f
                else -> false
            }
        if (unsafe) {
            warning = "This colour has insufficient contrast on that surface."
            return
        }
        overrides[role] = studioLongColour(value)
        modified = true
        warning = null
        statusMessage = null
        pickerRole = null
    }

    fun commitDraft(closeAfter: Boolean = false): Boolean {
        val draft = currentDraft()
        val saved =
            if (targets.isEmpty() && selectedProfileId != null && modified) {
                val selected = selectedProfileId
                val updated =
                    named.map { item ->
                        if (item.id == selected) {
                            item.copy(
                                baseEdition = edition,
                                custom = draftPalette(),
                                patternId = patternId,
                                stampId = stampId,
                                handheldStyle = handheldStyle,
                                finishId = finishId, cartridgeStyle = cartridgeStyle,
                                decal = decal,
                                lettering = lettering, lighting = lighting,
                                playerBanner = bannerId,
                                carty = cartyDraft.encode(),
                                updatedAt = System.currentTimeMillis(),
                            )
                        } else {
                            item
                        }
                    }
                named.clear()
                named.addAll(updated)
                draft.copy(profiles = updated, activeProfileId = selected)
            } else {
                draft
            }
        val toKeep =
            stagedAssets.filter { asset ->
                saved.decal?.assetId == asset ||
                    saved.profiles.any { it.decal?.assetId == asset }
            }.toSet()
        val promoted = runCatching { toKeep.forEach(decalStore::promote) }
        if (promoted.isFailure) {
            warning = promoted.exceptionOrNull()?.message ?: "Could not save artwork"
            return false
        }
        if (targets.isNotEmpty()) {
            appliedAssets = appliedAssets + toKeep
            val updated =
                when {
                    inherit -> appliedBaseline.scoped(targets, null)
                    bannerEdits.isNotEmpty() && !changed -> appliedBaseline
                    else -> appliedBaseline.scoped(targets, saved)
                }
            publish(updated)
            appliedBaseline = updated
            val names = sections.filter { it.id in targets }.joinToString { it.title }
            if (inherit) targets = emptySet()
            loadLook(targets.firstOrNull()?.let { updated.forSection(it) } ?: updated)
            if (closeAfter && canEditIdentity && cartyDraft != appliedIdentityBaseline) {
                onSaveIdentity?.invoke(cartyDraft)
                appliedIdentityBaseline = cartyDraft
            }
            statusMessage = "Updated $names · Global design unchanged."

            if (closeAfter)onDismiss()
            return true
        }
        publish(saved)
        selectedDesignId = saved.curatedDesignId
        selectedProfileId = saved.activeProfileId
        overrides.putAll(saved.custom)
        appliedBaseline = saved
        if (cartyDraft != appliedIdentityBaseline && canEditIdentity) {
            onSaveIdentity?.invoke(cartyDraft)
            appliedIdentityBaseline = cartyDraft
        }
        modified = false
        appliedAssets = appliedAssets + toKeep
        warning = null
        statusMessage = "Applied ${CartdeckCuratedDesigns.displayTitle(saved)} for $playerName."
        if (closeAfter) onDismiss()
        return true
    }

    fun requestClose() {
        if (isDirty) {
            confirmDirtyAction = "exit"
        } else {
            onDismiss()
        }
    }

    fun openCategory(next: CreatorDomain) {
        visit(StudioDestination.CREATOR, next)
        previewMode = next.preview()
    }

    fun requestBack() {
        if (showScope) {
            showScope = false
            return
        }
        history.previousDomain?.let {
            creatorDomain = it
            previewMode = it.preview()
        }
        val previous = history.back()
        destination = previous ?: StudioDestination.HOME
    }

    BackHandler { requestBack() }

    val scopePanel: @Composable () -> Unit = {
        val preview: (Set<String>) -> Unit = { pendingScope = it }
        ShelfScopePanel(sections, appliedBaseline, draft, targets, preview, { showScope = false }, { ids, look ->
            if (ids != targets || look != draft) {
                bannerEdits =
                    if (look == draft && bannerEdits.isNotEmpty()) {
                        ids.associateWith { bannerEdits.values.first() }
                    } else {
                        emptyMap()
                    }
                bannerExpanded = false
            }
            targets = ids
            if (look != null && look != draft) loadLook(look)
            showScope = false
            if (destination != StudioDestination.CREATOR) openCategory(CreatorDomain.SHELF)
        }, { ids ->
            targets = ids
            bannerEdits = emptyMap()
            inherit = true
            showScope = false
            commitDraft()
        })
    }

    val sectionAction =
        targets.isNotEmpty() && destination != StudioDestination.FULL_PREVIEW &&
            destination != StudioDestination.MY_CARTY
    val shown = pendingScope ?: targets
    val scopeTitle =
        if (shown.isEmpty()) {
            "Global"
        } else {
            if (shown.size == 1) {
                "Shelf · " + sections.firstOrNull { it.id in shown }?.title.orEmpty()
            } else {
                "${shown.size} Shelves · " + sections.filter { it.id in shown }.joinToString { it.title }
            }
        }
    val mixTitle = if (retain) "Keep personal adjustments" else "Use collection defaults"
    val primaryActionLabel =
        when (destination) {
            StudioDestination.HOME -> "Apply"
            StudioDestination.QUICK -> "Apply edition"
            StudioDestination.DESIGNER -> "Apply"
            StudioDestination.DESIGN_DETAILS -> "Apply design"
            StudioDestination.CREATOR -> "Apply draft"
            StudioDestination.FULL_PREVIEW -> "Return to editor"
            StudioDestination.MY_DESIGNS -> "Apply"
            StudioDestination.MY_CARTY -> "Save identity"
            StudioDestination.PLAYER_BANNERS -> "Apply banner"
            StudioDestination.ACCESSIBILITY -> "Save preferences"
        }

    CartridgeLibraryTheme(appearance = draft) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding(),
            ) {
                val isExpanded = maxWidth >= 840.dp
                val isMedium = maxWidth >= 600.dp && maxWidth < 840.dp
                val isShortLandscape = maxWidth > maxHeight && maxHeight < 480.dp
                val twoPane = isMedium || isExpanded || isShortLandscape
                val tileColumns =
                    when {
                        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.35f ->
                            if (maxWidth >= 800.dp) 2 else 1
                        twoPane -> if (maxWidth >= 620.dp) 2 else 1
                        maxWidth >= 960.dp -> 4
                        maxWidth >= 640.dp -> 3
                        maxWidth >= 340.dp -> 2
                        else -> 1
                    }

                val clipEditor = destination == StudioDestination.CREATOR && creatorDomain == CreatorDomain.CLIP
                val fixedPreview =
                    !twoPane && !clipEditor && destination == StudioDestination.CREATOR && maxHeight >= 650.dp &&
                        androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.35f
                val workspaceContent: @Composable () -> Unit = {
                    when (destination) {
                        StudioDestination.HOME -> {
                            if (exchange != null && playerKind != ProfileKind.JUNIOR) {
                                DesignTransfer(exchange, draft, cartyDraft) { saved ->
                                    named.add(saved)
                                    appliedBaseline = appliedBaseline.copy(profiles = appliedBaseline.profiles + saved)
                                }
                            }
                            StudioHomeContent(
                                playerName = playerName,
                                playerKind = playerKind,
                                playerIdentity = cartyDraft,
                                appliedAppearance = scopedBaseline,
                                draftAppearance = draft,
                                banner = CartdeckBannerCatalogue.byId(bannerId),
                                tileColumns = tileColumns,
                                showInlinePreview = !twoPane,
                                previewMode = previewMode,
                                onPreviewMode = { previewMode = it },
                                onFullPreview = {
                                    visit(StudioDestination.FULL_PREVIEW)
                                },
                                onClip = { openCategory(CreatorDomain.CLIP) },
                                onOpen = {
                                    if (it == StudioDestination.CREATOR) previewMode = creatorDomain.preview()
                                    visit(it)
                                },
                                onSwitchPlayer =
                                    onSwitchPlayer?.let {
                                        {
                                            if (isDirty) confirmDirtyAction = "switch" else it()
                                        }
                                    },
                            )
                        }
                        StudioDestination.QUICK ->
                            StudioQuickEditionsContent(
                                appliedAppearance = scopedBaseline,
                                draftAppearance = draft,
                                tileColumns = tileColumns,
                                showInlinePreview = !twoPane,
                                previewMode = previewMode,
                                onPreviewMode = { previewMode = it },
                                onFullPreview = {
                                    visit(StudioDestination.FULL_PREVIEW)
                                },
                                onSelectQuick = ::selectFactoryQuick,
                            )

                        StudioDestination.DESIGNER ->
                            StudioDesignerCollectionsContent(
                                appliedAppearance = scopedBaseline,
                                draftAppearance = draft,
                                search = designerSearch,
                                onSearch = { designerSearch = it },
                                filter = designerFilter,
                                onFilter = { designerFilter = it },
                                tileColumns = tileColumns,
                                onInspect = { design ->
                                    inspectedDesignId = design.id
                                    selectCuratedDesign(design)
                                    visit(StudioDestination.DESIGN_DETAILS)
                                },
                                onQuickApply = ::selectCuratedDesign,
                            )

                        StudioDestination.DESIGN_DETAILS -> {
                            val design =
                                CartdeckCuratedDesigns.byId(inspectedDesignId)
                                    ?: CartdeckCuratedDesigns.designerCollections.first()
                            StudioDesignDetailsContent(
                                design = design,
                                applied =
                                    scopedBaseline.curatedDesignId == design.id &&
                                        scopedBaseline.activeProfileId == null,
                                showInlinePreview = !twoPane,
                                previewMode = previewMode,
                                onPreviewMode = { previewMode = it },
                                onFullPreview = {
                                    visit(StudioDestination.FULL_PREVIEW)
                                },
                                onPersonaliseInCreator = {
                                    modified = true
                                    openCategory(CreatorDomain.HARDWARE)
                                },
                                match = if (canEditIdentity) Studio06.matches[design.id] else null,
                                onMatch = { identity ->
                                    cartyDraft = identity.copy(motion = cartyDraft.motion)
                                    modified = true
                                    statusMessage = "Matching CARTY selected. Apply to keep."
                                },
                            )
                        }

                        StudioDestination.CREATOR ->
                            StudioCreatorWorkshopContent(
                                draft = draft,
                                edition = edition,
                                baseRoles = baseRoles,
                                overrides = overrides,
                                domain = creatorDomain,
                                globalScope = targets.isEmpty(),
                                onClipPanel = {
                                    clipPanel = it
                                    statusMessage = null
                                },
                                showInlinePreview = !twoPane && !fixedPreview,
                                previewMode = previewMode,
                                onPreviewMode = { previewMode = it },
                                onFullPreview = {
                                    visit(StudioDestination.FULL_PREVIEW)
                                },
                                onRecipe = { recipe, colours ->
                                    if (recipe.endsWith("-cartridge")) cartridgeStyle = recipe
                                    if (recipe.endsWith("-handheld")) {
                                        handheldStyle = recipe
                                        overrides.putAll(colours.mapKeys { padKeys.getValue(it.key) })
                                        previewMode = StudioPreviewMode.HANDHELD
                                    } else {
                                        overrides.putAll(colours)
                                        previewMode =
                                            if (recipe.endsWith("-application")) {
                                                StudioPreviewMode.APPLICATION
                                            } else {
                                                StudioPreviewMode.SHELF
                                            }
                                    }
                                    selectedDesignId = null
                                    modified = true
                                    statusMessage = null
                                },
                                onSelectBaseEdition = { baseEd ->
                                    edition = baseEd
                                    modified = true
                                    statusMessage = null
                                },
                                onPickColour = { pickerRole = it },
                                onMatchDetails = {
                                    overrides.putAll(it)
                                    statusMessage = null
                                    modified = true
                                },
                                onResetRole = { role ->
                                    overrides.remove(role)
                                    modified = true
                                    statusMessage = null
                                },
                                original = CartdeckCuratedDesigns.byId(originalDesignId),
                                onRestoreOriginal = { design ->
                                    selectFactoryQuick(design.id)
                                    statusMessage = "Restored ${design.title} in preview. Apply to keep."
                                },
                                onResetCategory = {
                                    val baseline =
                                        targets.firstOrNull()?.let { appliedBaseline.forSection(it) } ?: appliedBaseline
                                    Adjustment.entries.filter {
                                        it.group == creatorDomain && it !in setOf(Adjustment.Source, Adjustment.Origin)
                                    }.forEach {
                                        overrides.remove(it.key)
                                        baseline.custom[it.key]?.let { value -> overrides[it.key] = value }
                                    }
                                    creatorDomainRoles[creatorDomain].orEmpty().forEach { (role, _) ->
                                        val key =
                                            if (creatorDomain == CreatorDomain.HARDWARE) padKeys[role] ?: role else role
                                        overrides.remove(key)
                                        baseline.custom[key]?.let { overrides[key] = it }
                                    }
                                    when (creatorDomain) {
                                        CreatorDomain.HARDWARE -> {
                                            detachHardware()
                                            finishId = baseline.forHandheld().finishId
                                        }
                                        CreatorDomain.CARTRIDGES -> cartridgeStyle = baseline.cartridgeStyle
                                        CreatorDomain.DECORATION -> {
                                            patternId = baseline.patternId
                                            stampId = baseline.stampId
                                            decal = baseline.decal
                                        }
                                        CreatorDomain.MATERIALS -> finishId = baseline.finishId
                                        CreatorDomain.TYPE -> lettering = baseline.lettering
                                        CreatorDomain.LIGHTING -> lighting = baseline.lighting
                                        else -> Unit
                                    }
                                    modified = true
                                    statusMessage = null
                                },
                                onResetWorkspace = {
                                    overrides.clear()
                                    patternId = CartdeckSurfaceDesign.PATTERN_NONE
                                    stampId = CartdeckSurfaceDesign.STAMP_NONE
                                    handheldStyle = null
                                    cartridgeStyle = null
                                    finishId = CartdeckSurfaceDesign.FINISH_NONE
                                    decal = null
                                    lettering = WorkshopType()
                                    lighting = CartdeckLighting()
                                    selectedProfileId = null
                                    selectedDesignId = null
                                    modified = true
                                    statusMessage = null
                                },
                                onSelectFinish = { id ->
                                    if (creatorDomain == CreatorDomain.HARDWARE) detachHardware()
                                    finishId = id
                                    modified = true
                                    statusMessage = null
                                },
                                onSelectPattern = { id ->
                                    patternId = id
                                    modified = true
                                    statusMessage = null
                                },
                                onSelectStamp = { id ->
                                    stampId = id
                                    modified = true
                                    statusMessage = null
                                },
                                onType = {
                                    lettering = it
                                    modified = true
                                    statusMessage = null
                                },
                                onUpdateLighting = { updated ->
                                    val change = updated.zones - lighting.zones
                                    change.singleOrNull()?.let { zone ->
                                        previewMode =
                                            when (zone) {
                                                "cartridge-edge", "ambient", CartdeckLighting.SHELF_RAIL ->
                                                    StudioPreviewMode.SHELF
                                                else -> StudioPreviewMode.HANDHELD
                                            }
                                    }
                                    lighting = updated
                                    modified = true
                                    statusMessage = null
                                },
                                onPickLightingColour = { lightingPicker = true },
                                canImportDecal = selectedProfileId != null,
                                onImportDecal = {
                                    imagePicker.launch(arrayOf("image/png", "image/webp", "image/jpeg"))
                                },
                                onUpdateDecal = { updated ->
                                    decal = updated
                                    modified = true
                                    statusMessage = null
                                },
                                onSaveAsNew = {
                                    typedName = ""
                                    nameAction = "create"
                                },
                            )

                        StudioDestination.FULL_PREVIEW ->
                            StudioFullPreviewContent(
                                draft = draft,
                                mode = previewMode,
                                onMode = { previewMode = it },
                                landscape = fullPreviewLandscape,
                                onSelectLandscape = { fullPreviewLandscape = it },
                                availableHeight = this@BoxWithConstraints.maxHeight,
                            )

                        StudioDestination.MY_DESIGNS ->
                            StudioMyDesignsContent(
                                appliedAppearance = scopedBaseline,
                                draftAppearance = draft,
                                designs = named,
                                selectedProfileId = selectedProfileId,
                                modified = modified,
                                onSelect = ::selectPersonalDesign,
                                onCreate = {
                                    typedName = ""
                                    nameAction = "create"
                                },
                                onEditInCreator = { item ->
                                    selectPersonalDesign(item)
                                    visit(StudioDestination.CREATOR)
                                },
                                onDuplicate = { item ->
                                    val copy =
                                        item.copy(
                                            id = UUID.randomUUID().toString(),
                                            name = item.name.take(50) + " Copy",
                                            createdAt = System.currentTimeMillis(),
                                            updatedAt = System.currentTimeMillis(),
                                        )
                                    named.add(copy)
                                    selectPersonalDesign(copy)
                                },
                                onRename = { item ->
                                    renameTargetId = item.id
                                    typedName = item.name
                                    nameAction = "rename"
                                },
                                onDeleteRequest = { deleteConfirmTarget = it },
                                onUpdateSelected = {
                                    val index = named.indexOfFirst { it.id == selectedProfileId }
                                    if (index >= 0) {
                                        named[index] =
                                            named[index].copy(
                                                baseEdition = edition,
                                                custom = draftPalette(),
                                                patternId = patternId,
                                                stampId = stampId,
                                                handheldStyle = handheldStyle,
                                                finishId = finishId, cartridgeStyle = cartridgeStyle,
                                                decal = decal,
                                                lettering = lettering, lighting = lighting,
                                                updatedAt = System.currentTimeMillis(),
                                            )
                                        modified = false
                                    }
                                },
                                onResetDefault = {
                                    selectFactoryQuick(CartdeckCuratedDesigns.SIGNATURE_ID)
                                },
                            )

                        StudioDestination.MY_CARTY ->
                            StudioMyCartyContent(
                                playerName = playerName,
                                playerKind = playerKind,
                                identity = cartyDraft,
                                canEdit = canEditIdentity,
                                selectedTab = cartyTab,
                                onTab = { cartyTab = it },
                                selectedCategory = cartyCategory,
                                onCategory = { cartyCategory = it },
                                notice = cartySavedNotice,
                                onUpdate = {
                                    if (cartyDraft.cart != it.cart)clock?.signal(CartEvent.OUTFIT)
                                    cartyDraft = it
                                    cartySavedNotice = null
                                    statusMessage = null
                                },
                                onReset = {
                                    cartyDraft = appliedIdentityBaseline
                                    cartySavedNotice = null
                                },
                            )

                        StudioDestination.PLAYER_BANNERS ->
                            StudioPlayerBannersContent(
                                playerName = playerName,
                                playerIdentity = cartyDraft,
                                selectedBannerId = bannerId,
                                appliedBannerId = appliedBaseline.bannerId,
                                highContrast = highContrast,
                                tileColumns = tileColumns,
                                onSelectBanner = {
                                    bannerId = it
                                    statusMessage = null
                                },
                            )

                        StudioDestination.ACCESSIBILITY ->
                            StudioAccessibilityContent(
                                draft = draft,
                                highContrast = highContrast,
                                reducedMotion = reducedMotion,
                                onHighContrast = {
                                    highContrast = it
                                    statusMessage = null
                                },
                                onReducedMotion = {
                                    reducedMotion = it
                                    statusMessage = null
                                },
                            )
                    }
                }

                Column(Modifier.fillMaxSize().clipToBounds()) studio@{
                    // Header bar
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (showScope || destination != StudioDestination.HOME) {
                            TextButton(
                                onClick = { requestBack() },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("‹ Back", maxLines = 1, softWrap = false) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                destination.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val stateSuffix =
                                when {
                                    modified && isDirty -> "Modified"
                                    isDirty -> "Unapplied"
                                    else -> "Applied"
                                }
                            Text(
                                "$playerName · ${CartdeckCuratedDesigns.displayTitle(draft)} · $stateSuffix",
                                style = MaterialTheme.typography.labelSmall,
                                color =
                                    if (isDirty) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        com.swordfish.lemuroid.app.mobile.feature.main.ProductHelpIcon(
                            MaterialTheme.colorScheme.primary,
                        ) {
                            context.startActivity(
                                com.swordfish.lemuroid.app.mobile.feature.help.HelpCentreActivity.intent(
                                    context = context,
                                    articleId = "customisation_levels",
                                ),
                            )
                        }
                        TextButton(
                            onClick = { requestClose() },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Close", maxLines = 1, softWrap = false)
                        }
                    }
                    HorizontalDivider()

                    if (destination != StudioDestination.FULL_PREVIEW) {
                        StudioRail(
                            destination,
                            creatorDomain,
                            scopeTitle.takeIf { sections.isNotEmpty() && playerKind != ProfileKind.JUNIOR },
                            { showScope = !showScope },
                            { next ->
                                showScope = false
                                visit(next)
                            },
                            { next ->
                                showScope = false
                                openCategory(next)
                            },
                        )
                    }
                    if (showScope && sections.isNotEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                            scopePanel()
                        }
                        return@studio
                    }
                    if (fixedPreview) {
                        CoordinatedLivePreview(
                            draft,
                            previewMode,
                            { previewMode = it },
                            {
                                visit(StudioDestination.FULL_PREVIEW)
                            },
                            compactHeight = if (this@BoxWithConstraints.maxHeight >= 800.dp) 194.dp else 144.dp,
                            modifier =
                                Modifier.padding(
                                    horizontal = 14.dp,
                                ),
                        )
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalDraftCart provides cartyDraft,
                        LocalShelfAppearance provides draft,
                    ) {
                        com.swordfish.lemuroid.app.shared.profile.IdentityWorkspace(
                            when {
                                destination != StudioDestination.MY_CARTY -> null
                                cartyTab == "Motion" -> cartyDraft.copy(icon = null)
                                else -> cartyDraft
                            },
                            "Live CARTY preview for $playerName",
                            Modifier.weight(1f),
                        ) {
                            Column(
                                modifier =
                                    Modifier
                                        .weight(1.25f)
                                        .fillMaxHeight()
                                        .verticalScroll(
                                            androidx.compose.runtime.key(
                                                destination,
                                                creatorDomain,
                                            ) { rememberScrollState() },
                                        )
                                        .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                statusMessage?.let { msg ->
                                    val pending =
                                        appliedBaseline != appearance &&
                                            msg.startsWith("Updated ")
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border =
                                            BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                            ),
                                    ) {
                                        Text(
                                            if (pending) "Waiting for Shelf confirmation…" else msg,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                                if (destination != StudioDestination.FULL_PREVIEW) {
                                    if (destination == StudioDestination.DESIGNER) {
                                        FilterChip(retain, { retain = !retain }, {
                                            Text(
                                                mixTitle,
                                            )
                                        })
                                    }
                                }
                                if (destination == StudioDestination.CREATOR &&
                                    creatorDomain == CreatorDomain.SHELF && sections.isNotEmpty() &&
                                    playerKind != ProfileKind.JUNIOR
                                ) {
                                    val primary = sections.firstOrNull { it.id == targets.firstOrNull() }
                                    if (primary == null) {
                                        Text(
                                            "Choose a Shelf above to edit its banner.",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    } else {
                                        val banner =
                                            if (primary.id in bannerEdits) {
                                                bannerEdits[primary.id]
                                            } else {
                                                savedBanners[primary.id]
                                            }
                                        TextButton(onClick = { bannerExpanded = !bannerExpanded }) {
                                            Text(if (bannerExpanded) "Hide banner controls" else "Section banner")
                                        }
                                        if (bannerExpanded) {
                                            if (targets.size > 1) Text("Banner edits apply to $scopeTitle")
                                            BannerOptions(
                                                primary.title,
                                                banner,
                                                named.mapNotNull { it.sectionStyle }.distinct(),
                                            ) { next ->
                                                bannerEdits = targets.associateWith { next }
                                            }
                                        } else if (banner?.enabled == true) {
                                            SectionBanner(primary.title, banner, tab = true, selected = true)
                                        }
                                    }
                                }
                                workspaceContent()
                                warning?.let {
                                    Text(
                                        it,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }

                            if (twoPane && !clipEditor && destination != StudioDestination.FULL_PREVIEW &&
                                destination != StudioDestination.MY_CARTY &&
                                destination != StudioDestination.PLAYER_BANNERS
                            ) {
                                Box(
                                    Modifier.width(
                                        1.dp,
                                    ).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant),
                                )
                                Column(
                                    modifier =
                                        Modifier
                                            .weight(0.85f)
                                            .fillMaxHeight()
                                            .verticalScroll(rememberScrollState())
                                            .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (!isShortLandscape) {
                                        Text(
                                            "Live preview",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    CoordinatedLivePreview(
                                        appearance = draft,
                                        mode = previewMode,
                                        onModeChange = { previewMode = it },
                                        onFullPreview = {
                                            visit(StudioDestination.FULL_PREVIEW)
                                        },
                                        compactHeight =
                                            if (isShortLandscape) {
                                                (this@BoxWithConstraints.maxHeight - 266.dp).coerceIn(96.dp, 170.dp)
                                            } else {
                                                230.dp
                                            },
                                    )
                                    Text(
                                        "Apply to keep this draft. Shelf layout and saves stay unchanged.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider()
                    // Sticky bottom action bar above system & IME insets
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                when {
                                    destination == StudioDestination.FULL_PREVIEW ->
                                        requestBack()
                                    destination == StudioDestination.MY_CARTY -> {
                                        cartyDraft = appliedIdentityBaseline
                                        requestBack()
                                    }
                                    isDirty -> discardUnapplied()
                                    destination != StudioDestination.HOME -> requestBack()
                                    else -> Unit
                                }
                            },
                            enabled = destination != StudioDestination.HOME || isDirty,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Cancel", maxLines = 1, softWrap = false) }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = {
                                when (destination) {
                                    StudioDestination.FULL_PREVIEW -> requestBack()
                                    StudioDestination.MY_CARTY -> {
                                        if (canEditIdentity) {
                                            onSaveIdentity?.invoke(cartyDraft)
                                            appliedIdentityBaseline = cartyDraft
                                            cartySavedNotice = "CARTY identity saved for $playerName."
                                            statusMessage = "Saved CARTY identity for $playerName."
                                        }
                                    }
                                    else -> commitDraft(closeAfter = false)
                                }
                            },
                            enabled = destination != StudioDestination.MY_CARTY || canEditIdentity,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                if (sectionAction) "Apply · ${targets.size}" else primaryActionLabel,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }

        // Colour picker modal (Creator roles)
        pickerRole?.let { role ->
            val baseKey = padKeys.entries.firstOrNull { it.value == role }?.key ?: role
            val curatedColours =
                CartdeckCuratedDesigns.designs.mapNotNull { design ->
                    design.colours[baseKey]?.let { StudioNamedColour(design.title, Color(it.toInt())) }
                }
            val editionColours =
                listOfNotNull(
                    originalRoles[baseKey]?.let { StudioNamedColour("Original", it) },
                    pinkRoles[baseKey]?.let { StudioNamedColour("Pink", it) },
                    greenRoles[baseKey]?.let { StudioNamedColour("Green", it) },
                )
            val current =
                overrides[role]?.let { Color(it.toInt()) }
                    ?: (if (baseKey in detailLabels) currentDraft().detailInk(baseKey) ?: baseRoles["accent"] else null)
                    ?: overrides[baseKey]?.let { Color(it.toInt()) } ?: baseRoles[baseKey]
                    ?: MaterialTheme.colorScheme.surface
            StudioColourPickerDialog(
                role = role,
                current = current,
                defaults = editionColours + curatedColours,
                onChoose = { changeRoleColour(role, it) },
                onDismiss = { pickerRole = null },
                warning = warning,
            )
        }

        if (lightingPicker) {
            StudioColourPickerDialog(
                role = "light colour",
                current = lighting.colour?.let { Color(it.toInt()) } ?: baseRoles.getValue("accent"),
                defaults =
                    listOf(
                        StudioNamedColour("Edition accent", baseRoles.getValue("accent")),
                        StudioNamedColour("Thunder yellow", Color(0xFFFFDA24)),
                        StudioNamedColour("Electric cyan", Color(0xFF19F5DA)),
                        StudioNamedColour("Acid green", Color(0xFF9BC74A)),
                        StudioNamedColour("Amber", Color(0xFFFFC06A)),
                        StudioNamedColour("Rose", Color(0xFFF2A9C9)),
                    ),
                onChoose = { chosen ->
                    lighting = lighting.copy(colour = studioLongColour(chosen))
                    modified = true
                    lightingPicker = false
                },
                onDismiss = { lightingPicker = false },
            )
        }

        if (nameAction != null) {
            val collision =
                named.any {
                    it.name.equals(typedName.trim(), ignoreCase = true) &&
                        (nameAction != "rename" || it.id != renameTargetId)
                }
            AlertDialog(
                onDismissRequest = { nameAction = null },
                title = { Text(if (nameAction == "rename") "Rename design" else "Save as personal design") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = typedName,
                            onValueChange = { typedName = it.take(60) },
                            label = { Text("Design name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (collision) {
                            Text("Name already used", color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = typedName.trim().isNotEmpty() && !collision,
                        onClick = {
                            if (nameAction == "rename") {
                                val index = named.indexOfFirst { it.id == renameTargetId }
                                if (index >= 0) {
                                    named[index] =
                                        named[index].copy(
                                            name = typedName.trim(),
                                            updatedAt = System.currentTimeMillis(),
                                        )
                                }
                            } else {
                                val item =
                                    NamedAppearance(
                                        name = typedName.trim(), playerBanner = bannerId, carty = cartyDraft.encode(),
                                        baseEdition = edition,
                                        custom = draftPalette(),
                                        patternId = patternId,
                                        stampId = stampId,
                                        handheldStyle = handheldStyle,
                                        finishId = finishId, cartridgeStyle = cartridgeStyle,
                                        decal = decal,
                                        lettering = lettering, lighting = lighting,
                                    )
                                named.add(item)
                                selectedProfileId = item.id
                                selectedDesignId = null
                                modified = false
                            }
                            nameAction = null
                        },
                    ) { Text("Save") }
                },
                dismissButton = { TextButton(onClick = { nameAction = null }) { Text("Cancel") } },
            )
        }

        deleteConfirmTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { deleteConfirmTarget = null },
                title = { Text("Delete \"${target.name}\"?") },
                text = {
                    Text(
                        "This removes the saved personal design from $playerName's list. " +
                            "If it is currently applied, your active look remains as a custom snapshot.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        named.remove(target)
                        if (selectedProfileId == target.id) {
                            selectedProfileId = null
                            modified = true
                        }
                        deleteConfirmTarget = null
                    }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { deleteConfirmTarget = null }) { Text("Cancel") } },
            )
        }

        confirmDirtyAction?.let { action ->
            AlertDialog(
                onDismissRequest = { confirmDirtyAction = null },
                title = { Text("Unsaved customisation changes") },
                text = {
                    Text(
                        if (action == "switch") {
                            "Apply or discard your draft for $playerName before switching players. " +
                                "Drafts never carry across profiles."
                        } else {
                            "Apply your draft to $playerName, or discard changes and restore the saved look?"
                        },
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDirtyAction = null
                        if (commitDraft(closeAfter = action != "switch") && action == "switch") {
                            onSwitchPlayer?.invoke()
                        }
                    }) { Text("Apply") }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { confirmDirtyAction = null }) { Text("Keep editing") }
                        TextButton(onClick = {
                            confirmDirtyAction = null
                            if (action == "switch") {
                                onDismiss()
                                onSwitchPlayer?.invoke()
                            } else {
                                onDismiss()
                            }
                        }) { Text("Discard") }
                    }
                },
            )
        }
    }
}

@Composable
private fun ClipPanelEditor(
    draft: ShelfAppearance,
    onClipPanel: (ClipPanel) -> Unit,
) {
    Text("Clip-on controller designs", style = MaterialTheme.typography.titleMedium)
    Text("Only the area behind a connected portrait grip changes. The rest of your handheld stays the same.")
    val panel = draft.clipPanel
    val resolvedPanel =
        com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance(
            draft,
        )
    Text("Selected · ${panel.mode.title} · Apply draft to keep this design")
    ClipPanelPreview(resolvedPanel)
    if (panel.mode == ClipPanelMode.DYNAMIC) {
        Text(
            if (draft.reducedMotion || draft.highContrast) {
                "Circuit motion is paused for accessibility."
            } else {
                "Circuit · Pulses follow the traces under the grip."
            },
        )
    }
    WorkshopGrid(ClipPanelMode.entries) { mode, modifier ->
        FilterChip(
            selected = panel.mode == mode,
            onClick = { onClipPanel(panel.copy(mode = mode)) },
            label = { Text(mode.title) },
            modifier = modifier,
        )
    }
    if (panel.mode.animated) {
        val prefix = panel.mode.name + "."
        var role by remember(panel.mode) { mutableStateOf<String?>(null) }
        val accent = resolvedPanel.tokens.accent
        val defaults =
            mapOf(
                "Primary" to accent,
                "Highlight" to
                    if (panel.mode == ClipPanelMode.DYNAMIC) {
                        Color(0xFFE1AA63)
                    } else {
                        androidx.compose.ui.graphics.lerp(accent, Color.White, 0.32f)
                    },
                "Background" to
                    androidx.compose.ui.graphics.lerp(
                        Color.Black,
                        accent,
                        if (panel.mode == ClipPanelMode.DYNAMIC) 0.12f else 0.09f,
                    ),
            )

        fun current(key: String) = panel.colours[prefix + key]?.let { Color(it.toInt()) } ?: defaults.getValue(key)
        Text(
            if (panel.colours.keys.any {
                    it.startsWith(prefix)
                }
            ) {
                "Custom colours · ${panel.mode.title}"
            } else {
                "Following theme colours"
            },
        )
        WorkshopGrid(defaults.keys.toList()) { key, modifier ->
            TextButton(onClick = { role = key }, modifier = modifier) {
                androidx.compose.foundation.Canvas(Modifier.size(16.dp)) { drawCircle(current(key)) }
                Text(" $key")
            }
        }
        TextButton(onClick = {
            onClipPanel(
                panel.copy(
                    colours =
                        panel.colours.filterKeys {
                            !it.startsWith(prefix)
                        },
                ),
            )
        }) { Text("Reset design to theme") }
        role?.let { key ->
            StudioColourPickerDialog(
                role = "${panel.mode.title} · $key",
                current = current(key),
                defaults =
                    listOf(
                        StudioNamedColour("Theme", defaults.getValue(key)),
                        StudioNamedColour("Neon", Color(0xFF00E7FF)),
                        StudioNamedColour("Sunset", Color(0xFFFF785C)),
                        StudioNamedColour("Midnight", Color(0xFF091324)),
                    ),
                onChoose = {
                    onClipPanel(panel.copy(colours = panel.colours + ((prefix + key) to studioLongColour(it))))
                    role = null
                },
                onDismiss = { role = null },
            )
        }
    }
    if (panel.mode == ClipPanelMode.SOLID) {
        var picking by remember { mutableStateOf(false) }
        TextButton(onClick = { picking = true }) { Text("Choose solid colour") }
        if (picking) {
            StudioColourPickerDialog(
                role = "clip-on colour",
                current = Color(panel.colour.toInt()),
                defaults =
                    listOf(
                        StudioNamedColour("Chassis", resolvedPanel.tokens.chassis),
                        StudioNamedColour("Accent", resolvedPanel.tokens.accent),
                    ),
                onChoose = {
                    onClipPanel(panel.copy(colour = studioLongColour(it)))
                    picking = false
                },
                onDismiss = { picking = false },
            )
        }
    }
}

@Composable
private fun StudioHomeContent(
    playerName: String,
    playerKind: ProfileKind,
    playerIdentity: CartProfileIdentity,
    appliedAppearance: ShelfAppearance,
    draftAppearance: ShelfAppearance,
    banner: CartdeckPlayerBanner,
    tileColumns: Int,
    showInlinePreview: Boolean,
    previewMode: StudioPreviewMode,
    onPreviewMode: (StudioPreviewMode) -> Unit,
    onFullPreview: () -> Unit,
    onClip: () -> Unit,
    onOpen: (StudioDestination) -> Unit,
    onSwitchPlayer: (() -> Unit)?,
) {
    PlayerBannerCard(
        banner = banner,
        playerName = playerName,
        identity = playerIdentity,
        subtitle = "Applied design: ${CartdeckCuratedDesigns.displayTitle(appliedAppearance)}",
        highContrast = draftAppearance.highContrast,
    )
    if (onSwitchPlayer != null && playerKind != ProfileKind.JUNIOR) {
        TextButton(onClick = onSwitchPlayer, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Switch player profile")
        }
    }
    if (showInlinePreview) {
        CoordinatedLivePreview(
            appearance = draftAppearance,
            mode = previewMode,
            onModeChange = onPreviewMode,
            onFullPreview = onFullPreview,
        )
    }
    Text("Your workshop", style = MaterialTheme.typography.titleMedium)
    OutlinedButton(onClick = onClip, modifier = Modifier.fillMaxWidth()) {
        Text("Clip-on controller designs")
    }
    val cards =
        listOf(
            Triple(StudioDestination.QUICK, "Quick", "12 factory colour editions"),
            Triple(
                StudioDestination.DESIGNER,
                "Designer",
                "${CartdeckCuratedDesigns.designerCollections.size} themed & heritage collections",
            ),
            Triple(StudioDestination.CREATOR, "Creator", "Individual colours, materials & lighting"),
            Triple(StudioDestination.MY_CARTY, "My CARTY", "Build a character or pick a preset"),
            Triple(
                StudioDestination.PLAYER_BANNERS,
                "Player banners",
                "${CartdeckBannerCatalogue.banners.size} profile designs",
            ),
            Triple(
                StudioDestination.MY_DESIGNS,
                "My designs",
                "${draftAppearance.profiles.size} personal saved designs",
            ),
            Triple(StudioDestination.ACCESSIBILITY, "Accessibility", "High contrast & reduced motion"),
        )
    cards.chunked(tileColumns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { (dest, title, subtitle) ->
                Surface(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 84.dp)
                            .clickable { onOpen(dest) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier.fillMaxWidth().height(76.dp).clip(MaterialTheme.shapes.small),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (dest) {
                                StudioDestination.MY_CARTY ->
                                    ProfileIdentityArtwork(
                                        playerIdentity,
                                        "My character",
                                        Modifier.size(54.dp),
                                    )
                                StudioDestination.DESIGNER -> {
                                    val scene =
                                        Studio06.scenes[draftAppearance.curatedDesignId]

                                    if (scene != null) {
                                        androidx.compose.foundation.Image(
                                            androidx.compose.ui.res.painterResource(scene),
                                            null,
                                            Modifier.matchParentSize(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        )
                                    } else {
                                        CartdeckConsoleHardwarePreview(
                                            draftAppearance,
                                            height = 74.dp,
                                            landscape = true,
                                        )
                                    }
                                }
                                StudioDestination.CREATOR -> CartdeckAppearancePreview(draftAppearance, height = 74.dp)
                                StudioDestination.QUICK ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        CartdeckCuratedDesigns.quickEditionIds.chunked(6).forEach { designs ->
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                designs.forEach { id ->
                                                    val design = CartdeckCuratedDesigns.byId(id)
                                                    val colour =
                                                        if (design == null) {
                                                            studioPresetRoles(id).getValue("chassis")
                                                        } else {
                                                            Color(
                                                                design.colours.getOrElse("chassis") {
                                                                    design.colours.values.first()
                                                                }.toInt(),
                                                            )
                                                        }
                                                    Box(
                                                        Modifier.weight(
                                                            1f,
                                                        ).height(
                                                            34.dp,
                                                        ).background(
                                                            colour,
                                                            MaterialTheme.shapes.small,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                StudioDestination.PLAYER_BANNERS ->
                                    Box(
                                        Modifier.fillMaxSize().background(
                                            Brush.horizontalGradient(
                                                listOf(Color(banner.startArgb), Color(banner.endArgb)),
                                            ),
                                        ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Studio06.profileArt[banner.id]?.let {
                                            androidx.compose.foundation.Image(
                                                androidx.compose.ui.res.painterResource(it),
                                                null,
                                                Modifier.matchParentSize(),
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                            )
                                        }
                                        ProfileIdentityArtwork(playerIdentity, "Banner preview", Modifier.size(42.dp))
                                    }
                                StudioDestination.MY_DESIGNS -> {
                                    val saved = draftAppearance.profiles.lastOrNull()
                                    CartdeckAppearancePreview(
                                        saved?.let { draftAppearance.selectProfile(it.id) } ?: draftAppearance,
                                        height = 74.dp,
                                    )
                                }
                                StudioDestination.ACCESSIBILITY ->
                                    Row {
                                        listOf(Color.White, Color.Black).forEach { shade ->
                                            Box(
                                                Modifier.weight(1f).fillMaxHeight().background(shade),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    "Aa",
                                                    color = if (shade == Color.Black) Color.White else Color.Black,
                                                    style = MaterialTheme.typography.titleLarge,
                                                )
                                            }
                                        }
                                    }
                                else -> Unit
                            }
                        }
                        Text(
                            title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            minLines = 2,
                            maxLines = 2,
                        )
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            minLines = 2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            repeat(tileColumns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StudioQuickEditionsContent(
    appliedAppearance: ShelfAppearance,
    draftAppearance: ShelfAppearance,
    tileColumns: Int,
    showInlinePreview: Boolean,
    previewMode: StudioPreviewMode,
    onPreviewMode: (StudioPreviewMode) -> Unit,
    onFullPreview: () -> Unit,
    onSelectQuick: (String) -> Unit,
) {
    if (showInlinePreview) {
        CoordinatedLivePreview(
            appearance = draftAppearance,
            mode = previewMode,
            onModeChange = onPreviewMode,
            onFullPreview = onFullPreview,
        )
    }
    CartdeckCuratedDesigns.quickEditionIds.chunked(tileColumns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { id ->
                val curated = CartdeckCuratedDesigns.byId(id)
                val title = curated?.title ?: id.replaceFirstChar { it.uppercase() }
                val preview =
                    if (curated != null) {
                        studioCollection(ShelfAppearance(), curated.id)
                    } else {
                        ShelfAppearance(edition = id)
                    }
                val isSelected =
                    if (curated != null) {
                        draftAppearance.curatedDesignId == curated.id && draftAppearance.activeProfileId == null
                    } else {
                        draftAppearance.edition == id &&
                            draftAppearance.curatedDesignId == null &&
                            draftAppearance.activeProfileId == null &&
                            draftAppearance.custom.isEmpty()
                    }
                val isApplied =
                    if (curated != null) {
                        appliedAppearance.curatedDesignId == curated.id && appliedAppearance.activeProfileId == null
                    } else {
                        appliedAppearance.edition == id &&
                            appliedAppearance.curatedDesignId == null &&
                            appliedAppearance.activeProfileId == null &&
                            appliedAppearance.custom.isEmpty()
                    }
                val swatches =
                    if (curated != null) {
                        listOf("chassis", "appBackground", "appSurface", "accent").mapNotNull { key ->
                            curated.colours[key]?.let { Color(it.toInt()) }
                        }
                    } else {
                        val map = studioPresetRoles(id)
                        listOf("chassis", "roomBackdrop", "shelfDeck", "accent").map { map.getValue(it) }
                    }
                Surface(
                    modifier =
                        Modifier
                            .weight(1f)
                            .border(
                                if (isSelected) 2.dp else 1.dp,
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                RoundedCornerShape(14.dp),
                            ).clickable { onSelectQuick(id) }
                            .semantics {
                                selected = isSelected
                                contentDescription = "$title edition"
                            },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CartdeckAppearancePreview(preview, height = 74.dp)
                        Text(
                            if (isSelected) "✓ $title" else title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            swatches.forEach { swatch ->
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .background(swatch, CircleShape)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                )
                            }
                        }
                        when {
                            isApplied ->
                                Text(
                                    "Applied",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            isSelected ->
                                Text(
                                    "Selected",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                        }
                    }
                }
            }
            repeat(tileColumns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StudioDesignerCollectionsContent(
    appliedAppearance: ShelfAppearance,
    draftAppearance: ShelfAppearance,
    search: String,
    onSearch: (String) -> Unit,
    filter: String,
    onFilter: (String) -> Unit,
    tileColumns: Int,
    onInspect: (CartdeckCuratedDesign) -> Unit,
    onQuickApply: (CartdeckCuratedDesign) -> Unit,
) {
    Text(
        "Choose a starting point with coordinated materials, patterns and engravings.",
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedTextField(
        value = search,
        onValueChange = onSearch,
        label = { Text("Search by collection name or genre") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    WorkshopTabs(
        listOf("All", "Living Worlds", "Bright Editions", "Console Heritage", "Classic", "Gaming Worlds", "Heritage"),
        filter,
        {
            it
        },
        onFilter,
    )
    val query = search.trim().lowercase()
    val filtered =
        CartdeckCuratedDesigns.designerCollections.filter { design ->
            val matchesFilter =
                when (filter) {
                    "Classic" ->
                        design.id in
                            listOf(
                                CartdeckCuratedDesigns.SIGNATURE_ID,
                                CartdeckCuratedDesigns.STEALTH_ACID_ID,
                                CartdeckCuratedDesigns.ARCANA_GILDED_ID,
                                CartdeckCuratedDesigns.WILDBOUND_FORGE_ID,
                            )
                    "Living Worlds" -> design.id.startsWith("c11-")
                    "Bright Editions" -> design.id in Studio06.details
                    "Console Heritage" -> design.id in Studio06.platforms
                    "Heritage" -> design.heritage
                    "Gaming Worlds" ->
                        !design.heritage && design.id !in Studio06.details &&
                            design.id !in
                            listOf(
                                CartdeckCuratedDesigns.SIGNATURE_ID,
                                CartdeckCuratedDesigns.STEALTH_ACID_ID,
                                CartdeckCuratedDesigns.ARCANA_GILDED_ID,
                                CartdeckCuratedDesigns.WILDBOUND_FORGE_ID,
                            )
                    else -> true
                }
            val matchesQuery =
                query.isEmpty() ||
                    design.title.lowercase().contains(query) ||
                    (design.id in Studio06.details && "bright editions".contains(query)) ||
                    Studio06.platforms[design.id]?.lowercase()?.contains(query) == true ||
                    design.description.lowercase().contains(query) ||
                    design.materialSummary.lowercase().contains(query)
            matchesFilter && matchesQuery
        }
    Text(
        "Showing ${filtered.size} of ${CartdeckCuratedDesigns.designerCollections.size} collections",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    filtered.chunked(tileColumns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { design ->
                val preview = studioCollection(ShelfAppearance(), design.id)
                val isSelected = draftAppearance.curatedDesignId == design.id && draftAppearance.activeProfileId == null
                val isApplied =
                    appliedAppearance.curatedDesignId == design.id && appliedAppearance.activeProfileId == null
                Surface(
                    modifier =
                        Modifier
                            .weight(1f)
                            .border(
                                if (isSelected) 2.dp else 1.dp,
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                RoundedCornerShape(14.dp),
                            ).clickable { onInspect(design) }
                            .semantics {
                                selected = isSelected
                                contentDescription = "${design.title} designer collection"
                            },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Keep the same two surfaces at the same scale for every collection.
                        // Authored scene art and the matching CARTY stay on the collection detail page.
                        Row(
                            modifier =
                                Modifier.fillMaxWidth().height(98.dp).semantics {
                                    contentDescription = "${design.title} handheld and Shelf preview"
                                },
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CartdeckConsoleHardwarePreview(preview, 98.dp, Modifier.weight(1f))
                            CartdeckAppearancePreview(preview, height = 98.dp, modifier = Modifier.weight(1f))
                        }
                        Text(
                            if (isSelected) "✓ ${design.title}" else design.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            minLines = 2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            design.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            minLines = 2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (isApplied) {
                                    "Applied"
                                } else if (design.heritage) {
                                    "Heritage"
                                } else {
                                    "Designer"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color =
                                    if (isApplied) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                            )
                            TextButton(onClick = { onQuickApply(design) }) { Text("Select") }
                        }
                    }
                }
            }
            repeat(tileColumns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StudioDesignDetailsContent(
    design: CartdeckCuratedDesign,
    applied: Boolean,
    showInlinePreview: Boolean,
    previewMode: StudioPreviewMode,
    onPreviewMode: (StudioPreviewMode) -> Unit,
    onFullPreview: () -> Unit,
    onPersonaliseInCreator: () -> Unit,
    match: String?,
    onMatch: (CartProfileIdentity) -> Unit,
) {
    val preview = studioCollection(ShelfAppearance(), design.id)
    Text(design.title, style = MaterialTheme.typography.headlineSmall)
    Text(design.description, style = MaterialTheme.typography.bodyMedium)
    match?.let {
        val preset = com.swordfish.lemuroid.app.shared.profile.StandardCartPreset.valueOf(it)
        val avatar = CartProfileIdentity(preset.identity, preset.suggestedIcon)
        OutlinedButton(onClick = { onMatch(avatar) }) {
            ProfileIdentityArtwork(avatar, preset.title, Modifier.size(42.dp))
            Text("Use matching CARTY")
        }
    }
    Studio06.scenes[design.id]?.let {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(it),
            design.title,
            Modifier.fillMaxWidth().height(104.dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        )
    }
    if (showInlinePreview) {
        CoordinatedLivePreview(
            appearance = preview,
            mode = previewMode,
            onModeChange = onPreviewMode,
            onFullPreview = onFullPreview,
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Material & finish", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(design.materialSummary, style = MaterialTheme.typography.bodySmall)
            Text(
                "Pattern: ${CartdeckSurfaceDesign.patterns[preview.patternId] ?: "None"} · " +
                    "Engraving: ${CartdeckSurfaceDesign.stamps[preview.stampId] ?: "None"} · " +
                    "Finish: ${CartdeckSurfaceDesign.finishes[preview.finishId] ?: "Standard matte"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("chassis", "secondary", "accent", "appBackground", "appSurface", "focus").forEach { key ->
                    design.colours[key]?.let { argb ->
                        Box(
                            Modifier
                                .size(24.dp)
                                .background(Color(argb.toInt()), CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                        )
                    }
                }
            }
            Text(
                if (design.id == CartdeckCuratedDesigns.SIGNATURE_ID) {
                    "Includes subtle Signature neon static lighting."
                } else {
                    "Lighting defaults off; enable anytime in Creator."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (applied) {
                Text(
                    "Currently applied to this player.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
            onClick = onPersonaliseInCreator,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        ) { Text("Personalise in Creator") }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StudioCreatorWorkshopContent(
    draft: ShelfAppearance,
    edition: String,
    baseRoles: Map<String, Color>,
    overrides: Map<String, Long>,
    domain: CreatorDomain,
    globalScope: Boolean,
    onClipPanel: (ClipPanel) -> Unit,
    showInlinePreview: Boolean,
    previewMode: StudioPreviewMode,
    onPreviewMode: (StudioPreviewMode) -> Unit,
    onFullPreview: () -> Unit,
    onRecipe: (String, Map<String, Long>) -> Unit,
    onSelectBaseEdition: (String) -> Unit,
    onPickColour: (String) -> Unit,
    onMatchDetails: (Map<String, Long>) -> Unit,
    onResetRole: (String) -> Unit,
    original: CartdeckCuratedDesign?,
    onRestoreOriginal: (CartdeckCuratedDesign) -> Unit,
    onResetCategory: () -> Unit,
    onResetWorkspace: () -> Unit,
    onSelectFinish: (String) -> Unit,
    onSelectPattern: (String) -> Unit,
    onSelectStamp: (String) -> Unit,
    onType: (WorkshopType) -> Unit,
    onUpdateLighting: (CartdeckLighting) -> Unit,
    onPickLightingColour: () -> Unit,
    canImportDecal: Boolean,
    onImportDecal: () -> Unit,
    onUpdateDecal: (CartdeckPersonalDecal?) -> Unit,
    onSaveAsNew: () -> Unit,
) {
    if (domain == CreatorDomain.CLIP) {
        if (globalScope) {
            ClipPanelEditor(draft, onClipPanel)
        } else {
            Text("Select Global above to edit the clip-on controller for this player.")
        }
        return
    }
    if (showInlinePreview) {
        CoordinatedLivePreview(
            appearance = draft,
            mode = previewMode,
            onModeChange = onPreviewMode,
            onFullPreview = onFullPreview,
        )
    }

    WorkshopAdjustments(domain, draft, onMatchDetails, onResetRole)
    if (original != null) {
        OutlinedButton(onClick = { onRestoreOriginal(original) }) { Text("Reset to Original Design") }
    }
    TextButton(onClick = onResetCategory) { Text("Restore applied " + domain.title.lowercase()) }
    if (domain == CreatorDomain.HARDWARE || domain == CreatorDomain.CARTRIDGES) {
        DetailWorkshop(
            draft,
            domain == CreatorDomain.CARTRIDGES,
            baseRoles,
            onPickColour,
            onResetRole,
            onMatchDetails,
        )
    }
    val effectiveHardware = draft.forHandheld()
    val recipes =
        when (domain) {
            CreatorDomain.HARDWARE -> ProductionRecipes.hardware
            CreatorDomain.CARTRIDGES -> ProductionRecipes.cartridges
            CreatorDomain.INTERFACE -> ProductionRecipes.ui
            CreatorDomain.SHELF -> ProductionRecipes.shelf
            else -> emptyList()
        }
    val selectedRoles = if (domain == CreatorDomain.HARDWARE) effectiveHardware.custom else draft.custom
    if (recipes.isNotEmpty()) {
        Text("Prepared looks", style = MaterialTheme.typography.titleMedium)
        val shown =
            cataloguePage(
                domain.title,
                recipes,
                recipes.firstOrNull {
                        row ->
                    row.third.all { selectedRoles[it.key] == it.value }
                }?.first,
                { it.first },
                { it.second },
            )
        WorkshopGrid(shown) { (id, name, colours), modifier ->
            val roles = if (domain == CreatorDomain.HARDWARE) colours.mapKeys { padKeys.getValue(it.key) } else colours
            val sample =
                draft.copy(
                    custom = draft.custom + roles,
                    handheldStyle = if (domain == CreatorDomain.HARDWARE) id else draft.handheldStyle,
                    cartridgeStyle = if (domain == CreatorDomain.CARTRIDGES) id else draft.cartridgeStyle,
                )
            WorkshopTile(modifier, name, roles.all { draft.custom[it.key] == it.value }, { onRecipe(id, colours) }) {
                when (domain) {
                    CreatorDomain.HARDWARE -> CartdeckConsoleHardwarePreview(sample, height = 90.dp, landscape = true)
                    CreatorDomain.INTERFACE ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            colours.values.forEach {
                                Box(
                                    Modifier.weight(1f).height(50.dp).background(Color(it.toInt())),
                                )
                            }
                        }
                    else -> CartdeckAppearancePreview(sample, height = 94.dp)
                }
            }
        }
        HorizontalDivider()
        Text("Fine tuning", style = MaterialTheme.typography.titleMedium)
    }
    when (domain) {
        CreatorDomain.HARDWARE,
        CreatorDomain.CARTRIDGES,
        CreatorDomain.SHELF,
        CreatorDomain.INTERFACE,
        -> {
            if (domain == CreatorDomain.CARTRIDGES) {
                Text("Base cartridge shell geometry", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("original", "pink", "green").forEach { baseId ->
                        FilterChip(
                            selected = edition == baseId,
                            onClick = { onSelectBaseEdition(baseId) },
                            label = { Text(baseId.replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
            }
            if (domain == CreatorDomain.HARDWARE) {
                Text("Material finish", style = MaterialTheme.typography.titleSmall)
                val finishPage =
                    cataloguePage(
                        "finishes",
                        CartdeckSurfaceDesign.finishes.entries.toList(),
                        effectiveHardware.finishId,
                        {
                            it.key
                        },
                        { it.value },
                    )
                WorkshopGrid(finishPage) { (id, label), modifier ->
                    WorkshopTile(modifier, label, effectiveHardware.finishId == id, { onSelectFinish(id) }) {
                        SurfaceSample(finish = id)
                    }
                }
            }
            if (domain == CreatorDomain.INTERFACE) {
                Text(
                    "Application colours stay independent of hardware colours " +
                        "(for example, Thunder pairs electric-yellow hardware with a dark interface).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            creatorDomainRoles[domain].orEmpty().forEach { (role, label) ->
                val key = if (domain == CreatorDomain.HARDWARE) padKeys[role] ?: role else role
                val color =
                    overrides[key]?.let { Color(it.toInt()) }
                        ?: overrides[role]?.let { Color(it.toInt()) } ?: baseRoles[role]
                        ?: MaterialTheme.colorScheme.surface
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .clickable { onPickColour(key) }
                            .semantics {
                                contentDescription = "$label, ${studioColourName(color)}, change colour"
                            }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .background(color, RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
                        )
                        Column {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${studioColourName(color)} · ${studioColourHex(color)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (overrides.containsKey(key)) {
                        TextButton(onClick = { onResetRole(key) }) { Text("Reset") }
                    }
                }
            }
        }

        CreatorDomain.DECORATION -> {
            SurfaceChoices("patterns", CartdeckSurfaceDesign.patterns, draft.patternId, onSelectPattern)
            HorizontalDivider()
            SurfaceChoices("stamps", CartdeckSurfaceDesign.stamps, draft.stampId, onSelectStamp)
            HorizontalDivider()
            Text("Personal image decal", style = MaterialTheme.typography.titleSmall)
            Text(
                "Personal artwork stays on this device and belongs to a saved personal design.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                enabled = canImportDecal,
                onClick = onImportDecal,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (draft.decal == null) "Import image" else "Replace image") }
            if (!canImportDecal) {
                Text(
                    "Save as a personal design first to attach a custom image decal.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            draft.decal?.let { current ->
                Text("Scale: ${(current.scale * 100).toInt()}%")
                Slider(
                    value = current.scale,
                    onValueChange = { onUpdateDecal(current.copy(scale = it)) },
                    valueRange = 0.25f..1f,
                )
                Text("Rotation: ${current.rotation.toInt()}°")
                Slider(
                    value = current.rotation,
                    onValueChange = { onUpdateDecal(current.copy(rotation = it)) },
                    valueRange = -90f..90f,
                )
                Text("Opacity: ${(current.opacity * 100).toInt()}%")
                Slider(
                    value = current.opacity,
                    onValueChange = { onUpdateDecal(current.copy(opacity = it)) },
                    valueRange = 0.10f..1f,
                )
                TextButton(onClick = { onUpdateDecal(null) }) { Text("Remove decal") }
            }
        }

        CreatorDomain.MOTION, CreatorDomain.CLIP -> Unit
        CreatorDomain.MATERIALS -> {
            Text("Surface finish")
            val finishes =
                cataloguePage(
                    "finishes",
                    CartdeckSurfaceDesign.finishes.entries.toList(),
                    draft.finishId,
                    { it.key },
                    { it.value },
                )
            WorkshopGrid(finishes) { (id, label), modifier ->
                WorkshopTile(modifier, label, draft.finishId == id, { onSelectFinish(id) }) {
                    SurfaceSample(finish = id)
                }
            }
        }
        CreatorDomain.TYPE -> {
            var area by remember { mutableStateOf(TypeArea.Headings) }
            WorkshopTabs(TypeArea.entries, area, { it.title }) {
                area = it
                onPreviewMode(
                    if (it == TypeArea.Headings || it == TypeArea.Player) {
                        StudioPreviewMode.APPLICATION
                    } else {
                        StudioPreviewMode.SHELF
                    },
                )
            }
            val type = draft.lettering
            val scale = type.sizes[area] ?: 100
            Text(
                "Text size · $scale%",
                style =
                    type.style(
                        area,
                        com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckTypography.bodyLarge,
                    ),
            )
            Slider(
                value = scale.toFloat(),
                onValueChange = { onType(type.copy(sizes = type.sizes + (area to it.toInt()))) },
                valueRange = 90f..115f,
                steps = 4,
            )
            val weight = type.weights[area] ?: 0
            WorkshopTabs(listOf(0, 400, 500, 700), weight, {
                when (it) {
                    0 -> "Default"
                    400 -> "Regular"
                    500 -> "Medium"
                    else -> "Bold"
                }
            }) {
                onType(type.copy(weights = if (it == 0) type.weights - area else type.weights + (area to it)))
            }
            TextButton(onClick = {
                onType(WorkshopType(type.choices - area, type.sizes - area, type.weights - area))
            }) { Text("Reset ${area.title.lowercase()}") }
            WorkshopGrid(Lettering.entries) { letter, modifier ->
                WorkshopTile(modifier, letter.name, draft.lettering[area] == letter, {
                    val rest = draft.lettering.choices - area
                    val inherited = letter == Lettering.Original && area != TypeArea.Interface
                    onType(draft.lettering.copy(choices = if (inherited) rest else rest + (area to letter)))
                }) {
                    Text(
                        "Aa 08",
                        style =
                            letter.style(
                                com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartdeckTypography.titleLarge,
                            ),
                    )
                }
            }
        }
        CreatorDomain.LIGHTING -> {
            val lighting = draft.lighting
            Text(
                if (draft.highContrast) "Lighting is hidden in high contrast." else "Lighting",
                style = MaterialTheme.typography.titleMedium,
            )
            val modes =
                linkedMapOf(
                    CartdeckLighting.MODE_OFF to "Off",
                    CartdeckLighting.MODE_STATIC to "Static",
                    CartdeckLighting.MODE_FEEDBACK to "Game feedback",
                    CartdeckLighting.MODE_CONTROLLER to "Controller activity",
                )
            WorkshopTabs(
                modes.keys.toList(),
                lighting.mode,
                { modes.getValue(it) },
                { onUpdateLighting(lighting.copy(mode = it)) },
            )
            if (lighting.mode != CartdeckLighting.MODE_OFF) {
                LightSample(lighting, draft.highContrast)
                Text("Finish", style = MaterialTheme.typography.titleSmall)
                WorkshopTabs(
                    CartdeckLighting.finishes.keys.toList(),
                    lighting.finish,
                    { CartdeckLighting.finishes.getValue(it) },
                    { onUpdateLighting(lighting.copy(finish = it)) },
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Intensity: ${lighting.intensity}%", Modifier.weight(1f))
                    listOf(-5, 5).forEach { step ->
                        val next = (lighting.intensity + step).coerceIn(0, 100)
                        OutlinedButton(
                            enabled = next != lighting.intensity,
                            onClick = { onUpdateLighting(lighting.copy(intensity = next)) },
                        ) { Text(if (step < 0) "−5%" else "+5%") }
                    }
                }
                Slider(
                    value = lighting.intensity.toFloat(),
                    onValueChange = { onUpdateLighting(lighting.copy(intensity = it.toInt().coerceIn(0, 100))) },
                    valueRange = 0f..100f,
                )
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = lighting.colour == null,
                        onClick = { onUpdateLighting(lighting.copy(colour = null)) },
                        label = { Text("Follow accent") },
                    )
                    OutlinedButton(onClick = onPickLightingColour) {
                        Box(
                            Modifier.size(
                                20.dp,
                            ).background(lighting.tint(MaterialTheme.colorScheme.primary), MaterialTheme.shapes.small),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Light colour")
                    }
                }
                Text("Lighting zones", style = MaterialTheme.typography.titleSmall)
                if (lighting.zones.isEmpty()) Text("Select a zone to see lighting.")
                CartdeckLighting.availableZones.forEach { (id, title) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = id in lighting.zones,
                            onCheckedChange = { checked ->
                                onUpdateLighting(
                                    lighting.copy(
                                        zones = if (checked) lighting.zones + id else lighting.zones - id,
                                    ),
                                )
                            },
                        )
                        Text(title)
                    }
                }
                NeonWorkshop(lighting, onUpdateLighting, onPreviewMode)
            } else {
                Text("Choose a recipe, then select Static or a feedback mode to turn on lighting.")
            }
            Text("Lighting recipes", style = MaterialTheme.typography.titleMedium)
            val options =
                cataloguePage(
                    "lighting",
                    ProductionRecipes.lighting,
                    ProductionRecipes.lighting.firstOrNull {
                        lighting.choose(it.third) == lighting
                    }?.first,
                    { it.first },
                    { it.second },
                )
            WorkshopGrid(options) { (_, name, recipe), modifier ->
                WorkshopTile(modifier, name, lighting.choose(recipe) == lighting, {
                    onUpdateLighting(lighting.choose(recipe))
                    onPreviewMode(
                        if (recipe.zones.any {
                                it in
                                    setOf(
                                        CartdeckLighting.SCREEN, CartdeckLighting.SIDE_RAILS,
                                        CartdeckLighting.CONTROL_WELLS,
                                    )
                            }
                        ) {
                            StudioPreviewMode.HANDHELD
                        } else {
                            StudioPreviewMode.SHELF
                        },
                    )
                }) { LightSample(recipe, draft.highContrast) }
            }
        }
    }

    HorizontalDivider()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onSaveAsNew, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text("Save as new")
        }
        TextButton(onClick = onResetWorkspace, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Reset workspace")
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StudioFullPreviewContent(
    availableHeight: androidx.compose.ui.unit.Dp,
    draft: ShelfAppearance,
    mode: StudioPreviewMode,
    onMode: (StudioPreviewMode) -> Unit,
    landscape: Boolean,
    onSelectLandscape: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PreviewTabs(mode, onMode)
        androidx.compose.foundation.layout.FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Orientation",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            FilterChip(
                selected = !landscape,
                onClick = { onSelectLandscape(false) },
                label = { Text("Portrait", maxLines = 1, softWrap = false) },
            )
            FilterChip(
                selected = landscape,
                onClick = { onSelectLandscape(true) },
                label = { Text("Landscape", maxLines = 1, softWrap = false) },
            )
        }
        val previewHeight =
            when (mode) {
                StudioPreviewMode.HANDHELD ->
                    minOf(if (landscape) 216.dp else 360.dp, (availableHeight - 142.dp).coerceAtLeast(120.dp))
                StudioPreviewMode.SHELF -> if (landscape) 220.dp else 284.dp
                StudioPreviewMode.APPLICATION -> if (landscape) 210.dp else 280.dp
            }
        when (mode) {
            StudioPreviewMode.SHELF ->
                CartdeckAppearancePreview(draft, height = previewHeight, landscape = landscape)
            StudioPreviewMode.HANDHELD -> {
                var selection by remember { mutableStateOf(StudioHandheldSystem.DS) }
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioHandheldSystem.entries.forEach { system ->
                        FilterChip(
                            selected = selection == system,
                            onClick = { selection = system },
                            label = { Text(system.title, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Text("Scroll to see the full chassis. Return to editor keeps your draft.")
                StudioProductionHandheldPreview(draft, selection, landscape, previewHeight)
                TextButton(onClick = { onMode(StudioPreviewMode.SHELF) }) { Text("Compare on Shelf") }
            }
            StudioPreviewMode.APPLICATION ->
                CartdeckApplicationUiPreview(draft, height = previewHeight, landscape = landscape)
        }
        Text(
            "${if (landscape) "Landscape" else "Portrait"} preview · " +
                "${CartdeckCuratedDesigns.displayTitle(draft)} · " +
                "High contrast: ${if (draft.highContrast) "On" else "Off"} · " +
                "Reduced motion: ${if (draft.reducedMotion) "On" else "Off"}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StudioMyDesignsContent(
    appliedAppearance: ShelfAppearance,
    draftAppearance: ShelfAppearance,
    designs: List<NamedAppearance>,
    selectedProfileId: String?,
    modified: Boolean,
    onSelect: (NamedAppearance) -> Unit,
    onCreate: () -> Unit,
    onEditInCreator: (NamedAppearance) -> Unit,
    onDuplicate: (NamedAppearance) -> Unit,
    onRename: (NamedAppearance) -> Unit,
    onDeleteRequest: (NamedAppearance) -> Unit,
    onUpdateSelected: () -> Unit,
    onResetDefault: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Applied design",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                CartdeckCuratedDesigns.displayTitle(appliedAppearance),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Personal designs belong only to the active player profile. Factory editions are immutable.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onCreate, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            Text("Create design")
        }
        OutlinedButton(onClick = onResetDefault, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Reset to Signature")
        }
    }
    if (selectedProfileId != null && modified) {
        OutlinedButton(onClick = onUpdateSelected, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Save changes to selected design")
        }
    }
    if (designs.isEmpty()) {
        Text(
            "No saved personal designs yet. Pick any Quick or Designer look or " +
                "customise in Creator, then tap Create design.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    designs.forEach { item ->
        val selected = selectedProfileId == item.id && !modified
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(14.dp),
                    ),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (selected) "✓ ${item.name}" else item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = { onSelect(item) }) { Text("Select") }
                    TextButton(onClick = { onEditInCreator(item) }) { Text("Edit") }
                    TextButton(onClick = { onDuplicate(item) }) { Text("Duplicate") }
                    TextButton(onClick = { onRename(item) }) { Text("Rename") }
                    TextButton(onClick = { onDeleteRequest(item) }) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
private fun StudioMyCartyContent(
    playerName: String,
    playerKind: ProfileKind,
    identity: CartProfileIdentity,
    canEdit: Boolean,
    selectedTab: String,
    onTab: (String) -> Unit,
    selectedCategory: CartBuilderCategory,
    onCategory: (CartBuilderCategory) -> Unit,
    notice: String?,
    onUpdate: (CartProfileIdentity) -> Unit,
    onReset: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(playerName, style = ProductType(LocalShelfAppearance.current.lettering).player)
        if (!canEdit) {
            Text(
                "Manager verification is required to edit this profile's CARTY.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        notice?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
    WorkshopTabs(listOf("Presets", "Build", "Motion", "Icons"), selectedTab, { it }) {
        onTab(it)
    }
    when (selectedTab) {
        "Motion" -> com.swordfish.lemuroid.app.shared.profile.CartyMotionEditor(identity, canEdit, onUpdate)
        "Presets" -> {
            if (playerKind != ProfileKind.JUNIOR) {
                Text(
                    "Standard presets (${StandardCartPreset.values().size})",
                    style = MaterialTheme.typography.titleMedium,
                )
                cataloguePage(
                    "Standard presets",
                    StandardCartPreset.entries,
                    StandardCartPreset.entries.firstOrNull {
                        it.identity == identity.cart
                    }?.name,
                    { it.name },
                    { it.title },
                ).chunked(2).forEach {
                        row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { preset ->
                            StandardQuickPickPresetCard(
                                preset = preset,
                                selected = identity.icon == null && identity.cart == preset.identity,
                                onSelect = {
                                    if (canEdit) {
                                        onUpdate(
                                            identity.copy(cart = preset.identity, icon = null),
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Text("JUNIOR presets (${JuniorCartPreset.values().size})", style = MaterialTheme.typography.titleMedium)
            }
            cataloguePage(
                "Junior presets",
                JuniorCartPreset.entries,
                JuniorCartPreset.entries.firstOrNull {
                    it.identity == identity.cart
                }?.name,
                { it.name },
                { it.title },
            ).chunked(2).forEach {
                    row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { preset ->
                        QuickPickPresetCard(
                            preset = preset,
                            selected = identity.icon == null && identity.cart == preset.identity,
                            onSelect = { if (canEdit) onUpdate(identity.copy(cart = preset.identity, icon = null)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        "Build" -> {
            WorkshopTabs(CartBuilderCategory.entries, selectedCategory, { it.title }, onCategory)
            val query = componentQuery(selectedCategory.title)
            CartOptionPicker(
                category = selectedCategory,
                query = query,
                current = identity.cart,
                onSelect = { if (canEdit) onUpdate(identity.copy(cart = it, icon = null)) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = canEdit,
                    onClick = { onUpdate(identity.copy(cart = MiniatureCartIdentity.randomise(), icon = null)) },
                ) { Text("Randomise") }
                TextButton(enabled = canEdit, onClick = onReset) { Text("Reset") }
            }
        }
        "Icons" -> {
            CartIconPicker(
                selected = identity.icon,
                query = componentQuery("icons"),
                onSelect = { if (canEdit) onUpdate(identity.copy(icon = it)) },
                colourway = identity.cart.colours,
            )
        }
    }
}

@Composable
private fun StudioPlayerBannersContent(
    playerName: String,
    playerIdentity: CartProfileIdentity,
    selectedBannerId: String,
    appliedBannerId: String,
    highContrast: Boolean,
    tileColumns: Int,
    onSelectBanner: (String) -> Unit,
) {
    val active = CartdeckBannerCatalogue.byId(selectedBannerId)
    PlayerBannerCard(
        banner = active,
        playerName = playerName,
        identity = playerIdentity,
        subtitle = active.subtitle,
        highContrast = highContrast,
    )
    Text(
        "Approved banner library (${CartdeckBannerCatalogue.banners.size})",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
    cataloguePage("banners", CartdeckBannerCatalogue.banners, selectedBannerId, {
        it.id
    }, { it.title }).chunked(tileColumns).forEach {
            row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { banner ->
                val isSelected = banner.id == selectedBannerId
                val isApplied = banner.id == appliedBannerId
                Surface(
                    modifier =
                        Modifier
                            .weight(1f)
                            .border(
                                if (isSelected) 2.dp else 1.dp,
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                RoundedCornerShape(14.dp),
                            ).clickable { onSelectBanner(banner.id) }
                            .semantics {
                                selected = isSelected
                                contentDescription = "${banner.title} player banner"
                            },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val image = Studio06.profileArt[banner.id]
                        if (image != null && !highContrast) {
                            androidx.compose.foundation.Image(
                                androidx.compose.ui.res.painterResource(image),
                                null,
                                Modifier.fillMaxWidth().height(46.dp),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(banner.startArgb), Color(banner.endArgb)),
                                        ),
                                    ).border(1.dp, Color(banner.accentArgb), RoundedCornerShape(10.dp)),
                            )
                        }
                        Text(
                            if (isSelected) "✓ ${banner.title}" else banner.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isApplied) {
                            Text(
                                "Applied",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            repeat(tileColumns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StudioAccessibilityContent(
    draft: ShelfAppearance,
    highContrast: Boolean,
    reducedMotion: Boolean,
    onHighContrast: (Boolean) -> Unit,
    onReducedMotion: (Boolean) -> Unit,
) {
    Text(
        "Accessibility preferences stay independent of factory editions and always take precedence " +
            "over decorative patterns, engravings, finishes and lighting.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("High contrast", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Maximises text and focus outline contrast and disables decorative overlays.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = highContrast, onCheckedChange = onHighContrast)
            }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Reduced motion",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Keeps lighting static and avoids unnecessary visual motion.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = reducedMotion, onCheckedChange = onReducedMotion)
            }
        }
    }
    Text("Text & focus preview", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    CartdeckApplicationUiPreview(draft, height = 148.dp)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PreviewTabs(
    mode: StudioPreviewMode,
    select: (StudioPreviewMode) -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StudioPreviewMode.values().forEach { tab ->
            FilterChip(selected = mode == tab, onClick = { select(tab) }, label = { Text(tab.title) })
        }
    }
}

@Composable
internal fun <T> cataloguePage(
    title: String,
    options: List<T>,
    current: String?,
    id: (T) -> String,
    label: (T) -> String,
): List<T> {
    val count = 10
    var query by androidx.compose.runtime.saveable.rememberSaveable(title) { mutableStateOf("") }
    var page by androidx.compose.runtime.saveable.rememberSaveable(title) {
        mutableStateOf(options.indexOfFirst { id(it) == current }.coerceAtLeast(0) / count)
    }
    val matches = options.filter { label(it).contains(query.trim(), ignoreCase = true) }
    val last = matches.lastIndex.coerceAtLeast(0) / count
    val active = page.coerceIn(0, last)
    OutlinedTextField(query, {
        query = it
        page = 0
    }, Modifier.fillMaxWidth(), label = { Text("Find " + title.lowercase()) }, singleLine = true)
    if (matches.isEmpty())Text("No matches. Try another name.")
    if (last > 0) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { page = active - 1 }, enabled = active > 0) { Text("Previous") }
            Text("${active + 1} / ${last + 1}")
            TextButton(onClick = { page = active + 1 }, enabled = active < last) { Text("Next") }
        }
    }
    return matches.drop(active * count).take(count)
}

// Only choosing the authored defaults opts in. Loading a stored look never rewrites its light switches.
internal fun studioCollection(
    base: ShelfAppearance,
    id: String,
    retain: Boolean = false,
): ShelfAppearance {
    val selected = CartdeckCuratedDesigns.apply(base, id)
    if (id != "c06-ascension" || retain) return selected
    return selected.copy(
        lighting =
            CartdeckLighting(
                mode = CartdeckLighting.MODE_STATIC,
                colour = 0xFFFF8426L,
                intensity = 82,
                zones = setOf(CartdeckLighting.SHELF_RAIL, "ambient", "cartridge-edge"),
            ),
    )
}

@Composable
private fun StudioRail(
    page: StudioDestination,
    domain: CreatorDomain,
    scope: String?,
    choose: () -> Unit,
    visit: (StudioDestination) -> Unit,
    category: (CreatorDomain) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        val scroll = rememberScrollState()
        val coroutine = rememberCoroutineScope()
        if (scope != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = choose,
                    modifier =
                        Modifier.weight(1f).heightIn(min = 48.dp).semantics {
                            contentDescription = "Change appearance scope · $scope"
                        },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                ) {
                    Text(
                        scope,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(" ▾")
                }
                if (scroll.maxValue in 1 until Int.MAX_VALUE) {
                    val forward = scroll.canScrollForward
                    TextButton(onClick = {
                        coroutine.launch {
                            scroll.animateScrollTo(
                                if (forward) minOf(scroll.maxValue, scroll.value + scroll.viewportSize * 3 / 4) else 0,
                            )
                        }
                    }) { Text(if (forward)"More ›" else "‹ Start") }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clipToBounds().horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(page == StudioDestination.HOME, { visit(StudioDestination.HOME) }, { Text("Overview") })
            FilterChip(page == StudioDestination.DESIGNER, { visit(StudioDestination.DESIGNER) }, { Text("Designer") })
            for ((next, label) in editorCategories) {
                FilterChip(page == StudioDestination.CREATOR && domain == next, { category(next) }, { Text(label) })
            }
            FilterChip(page == StudioDestination.MY_CARTY, { visit(StudioDestination.MY_CARTY) }, { Text("CARTY") })
            TextButton(onClick = { visit(StudioDestination.MY_DESIGNS) }) { Text("Saved") }
        }
        val palette = MaterialTheme.colorScheme
        Canvas(Modifier.fillMaxWidth().height(5.dp)) {
            val range = scroll.maxValue
            if (range > 0 && range != Int.MAX_VALUE) {
                val thumb =
                    (size.width * size.width / (size.width + range)).coerceAtLeast(
                        24.dp.toPx(),
                    ).coerceAtMost(size.width)
                val fraction = scroll.value.toFloat() / range
                val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                val position = if (rtl) 1f - fraction else fraction
                drawRect(palette.surfaceVariant)
                drawRect(
                    palette.primary,
                    androidx.compose.ui.geometry.Offset((size.width - thumb) * position, 0f),
                    androidx.compose.ui.geometry.Size(thumb, size.height),
                )
            }
        }
    }
}

private val editorCategories =
    listOf(
        CreatorDomain.SHELF to "Shelves", CreatorDomain.CARTRIDGES to "Cartridges",
        CreatorDomain.DECORATION to "Backgrounds", CreatorDomain.MATERIALS to "Materials",
        CreatorDomain.LIGHTING to "Lighting", CreatorDomain.MOTION to "Motion & Effects",
        CreatorDomain.TYPE to "Typography", CreatorDomain.HARDWARE to "Handheld style",
        CreatorDomain.CLIP to "Clip-on controller",
        CreatorDomain.INTERFACE to "App style",
    )

private fun CreatorDomain.preview() =
    when (this) {
        CreatorDomain.INTERFACE, CreatorDomain.TYPE -> StudioPreviewMode.APPLICATION
        CreatorDomain.SHELF, CreatorDomain.CARTRIDGES, CreatorDomain.MOTION,
        CreatorDomain.DECORATION, CreatorDomain.LIGHTING, CreatorDomain.MATERIALS,
        -> StudioPreviewMode.SHELF
        else -> StudioPreviewMode.HANDHELD
    }

@Composable
private fun componentQuery(name: String): String {
    var query by androidx.compose.runtime.saveable.rememberSaveable(name) { mutableStateOf("") }
    OutlinedTextField(query, {
        query = it
    }, Modifier.fillMaxWidth(), label = { Text("Find " + name.lowercase()) }, singleLine = true)
    return query.trim()
}

@Composable
private fun <T> WorkshopGrid(
    items: List<T>,
    cell: @Composable (T, Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns =
            (maxWidth.value / (124f * androidx.compose.ui.platform.LocalDensity.current.fontScale)).toInt().coerceIn(
                1,
                4,
            )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { cell(it, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun <T> WorkshopTabs(
    items: List<T>,
    active: T,
    title: (T) -> String,
    select: (T) -> Unit,
) {
    WorkshopGrid(items) { item, modifier ->
        val selected = item == active
        val palette = MaterialTheme.colorScheme
        Surface(
            selected = selected,
            onClick = { select(item) },
            modifier = modifier.heightIn(min = 48.dp),
            color = if (selected) palette.primary else palette.surfaceVariant,
            contentColor = if (selected) palette.onPrimary else palette.onSurfaceVariant,
            shape = MaterialTheme.shapes.medium,
        ) {
            Box(Modifier.padding(6.dp), contentAlignment = Alignment.Center) {
                Text(
                    title(item),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun WorkshopTile(
    modifier: Modifier,
    label: String,
    active: Boolean,
    choose: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = active,
        onClick = choose,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (active) colors.secondaryContainer else colors.surface,
        border = BorderStroke(if (active)2.dp else 1.dp, if (active)colors.primary else colors.outlineVariant),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                Modifier.fillMaxWidth().height(94.dp).clip(MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
            Text(
                if (active)"✓ " + label else label,
                style = MaterialTheme.typography.labelLarge,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SurfaceChoices(
    name: String,
    choices: Map<String, String>,
    current: String,
    select: (String) -> Unit,
) {
    Text(if (name == "patterns") "Surface pattern" else "Engraving", style = MaterialTheme.typography.titleMedium)
    val options = cataloguePage(name, choices.entries.toList(), current, { it.key }, { it.value })
    WorkshopGrid(options) { (id, label), modifier ->
        WorkshopTile(modifier, label, id == current, { select(id) }) {
            if (name == "patterns") SurfaceSample(pattern = id) else SurfaceSample(stamp = id)
        }
    }
}

@Composable
private fun SurfaceSample(
    pattern: String = "none",
    stamp: String = "none",
    finish: String = "none",
) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val ground = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.fillMaxWidth().height(50.dp).clip(MaterialTheme.shapes.small).background(ground)) {
        drawCartdeckSurfaceDesign(
            pattern, stamp, Rect(androidx.compose.ui.geometry.Offset.Zero, size),
            emptyList(), ink, ink, 21.dp.toPx(), 1.dp.toPx(), finishId = finish,
        )
    }
}

@Composable
private fun LightSample(
    light: CartdeckLighting,
    contrast: Boolean,
) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(38.dp).clip(MaterialTheme.shapes.small).background(Color(0xFF14141C))) {
        val track = Rect(size.width * .08f, size.height * .39f, size.width * .92f, size.height * .61f)
        drawRoundRect(
            light.tint(accent).copy(alpha = 1f),
            topLeft = androidx.compose.ui.geometry.Offset(3.dp.toPx(), size.height * .25f),
            size = androidx.compose.ui.geometry.Size(5.dp.toPx(), size.height * .5f),
        )
        if (!contrast && light.zones.isNotEmpty() && light.mode != CartdeckLighting.MODE_OFF) {
            if (light.zoneOverrides.isEmpty()) {
                drawLightingFinish(track, light.tint(accent), light.finish, track.inflate(size.height * .25f))
            } else {
                val zones = light.zones.toList()
                val width = track.width / zones.size
                zones.forEachIndexed { i, id ->
                    val rect = track.copy(left = track.left + i * width, right = track.left + (i + 1) * width)
                    val z = light.zone(id)
                    if (id == CartdeckLighting.SHELF_RAIL) {
                        drawNeonRail(rect, rect, light, accent)
                    } else {
                        drawLightingFinish(rect, z.tint(accent), z.finish, rect)
                    }
                }
            }
        }
    }
}
