package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.gemrating.PlayerActivityService
import com.swordfish.lemuroid.app.mobile.feature.cartvault.VaultVisibility
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckBannerCatalogue
import com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance
import com.swordfish.lemuroid.app.mobile.feature.shelf.PlayerBannerCard
import com.swordfish.lemuroid.app.mobile.feature.shelf.StudioDestination
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.ProductType
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultConsoleScreen
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultConsoleScreenCore
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultManager
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultStateStore
import com.swordfish.lemuroid.app.shared.cartvault.ConsoleIdentity
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.library.CartridgeManagementScreen
import com.swordfish.lemuroid.app.shared.library.CleanupFailureReport
import com.swordfish.lemuroid.app.shared.library.CleanupFailureSection
import com.swordfish.lemuroid.app.shared.library.DeletePlanFormCore
import com.swordfish.lemuroid.app.shared.library.GameDeleteResult
import com.swordfish.lemuroid.app.shared.library.GameDeleter
import com.swordfish.lemuroid.app.shared.library.LibraryIndexWork
import com.swordfish.lemuroid.app.shared.library.SafWriteAccessState
import com.swordfish.lemuroid.app.shared.library.WriteUpgradeCardCore
import com.swordfish.lemuroid.app.shared.library.WriteUpgradeLauncher
import com.swordfish.lemuroid.app.shared.presentation.GamePresentationProfileStore
import com.swordfish.lemuroid.app.shared.presentation.PresentationProfileChoices
import com.swordfish.lemuroid.app.shared.presentation.PresentationProfileLoad
import com.swordfish.lemuroid.app.shared.profile.CartIdentityJourney
import com.swordfish.lemuroid.app.shared.profile.CartProfileIdentity
import com.swordfish.lemuroid.app.shared.profile.IdentityWorkspace
import com.swordfish.lemuroid.app.shared.profile.JuniorCartPreset
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroom
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroomScreen
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroomScreenCore
import com.swordfish.lemuroid.app.shared.profile.JuniorPolicyConfig
import com.swordfish.lemuroid.app.shared.profile.ManagedProfile
import com.swordfish.lemuroid.app.shared.profile.ManagerCredentialGate
import com.swordfish.lemuroid.app.shared.profile.PlayroomActivityInput
import com.swordfish.lemuroid.app.shared.profile.PlayroomTitleLookup
import com.swordfish.lemuroid.app.shared.profile.ProfileIdentityArtwork
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileLifecycleManager
import com.swordfish.lemuroid.app.shared.profile.ProfileManagerScreen
import com.swordfish.lemuroid.app.shared.profile.ProfileManagerScreenCore
import com.swordfish.lemuroid.app.shared.profile.ProfileOperation
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryState
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryStore
import com.swordfish.lemuroid.app.shared.profile.ProfileRemovalReview
import com.swordfish.lemuroid.app.shared.profile.ProfileRoleMarker
import com.swordfish.lemuroid.app.shared.profile.QuickPickPresetCard
import com.swordfish.lemuroid.app.shared.screen.StatusKind
import com.swordfish.lemuroid.app.shared.screen.StatusLine
import com.swordfish.lemuroid.app.shared.settings.StorageFrameworkPickerLauncher
import com.swordfish.lemuroid.lib.library.NativeGameSystems
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/*
 * Wave 3 Phase B hosts: the MainActivity-side bindings that mount the B3
 * screens into the existing navigation graph (see the NAV HOOK register in
 * tranche2/INTEGRATION-REGISTER.md). Each host owns exactly the seams its
 * screen core names — a store, a gate, a launcher — and nothing else: rules
 * stay in the cores, and no host invents data a core refused to fabricate.
 */

/** Earlier CARTVAULT profile fallback kept read-compatible when existing virtual consoles are present. */
private const val LEGACY_FALLBACK_PROFILE_ID = "default-profile"

internal fun resolveCartVaultProfileId(
    activeProfileId: String?,
    manager: CartVaultManager,
): String {
    if (activeProfileId != null) return activeProfileId
    val canonical = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
    return if (
        manager.consolesFor(canonical).isEmpty() &&
        manager.consolesFor(LEGACY_FALLBACK_PROFILE_ID).isNotEmpty()
    ) {
        LEGACY_FALLBACK_PROFILE_ID
    } else {
        canonical
    }
}

/**
 * The JUNIOR policy values the Wave 3 hosts run with. Content approvals have
 * no store or manager surface in-tree yet, so the approved set is empty and
 * the PREP-08 policy default-denies Junior content access, exactly as it is
 * designed to. Session-limit enforcement stays off (owner policy hold).
 */
internal val Wave3JuniorPolicyConfig =
    JuniorPolicyConfig(approvedContentIds = emptySet(), sessionLimitMinutes = null)

/**
 * Host-side owner of the B2-09 profile registry: one store, one in-memory
 * state, shared by the Profile Manager, CARTVAULT and Playroom hosts so every
 * surface sees the same active profile.
 */
internal class Wave3ProfileHost(
    context: Context,
) {
    private val store =
        ProfileRegistryStore(File(context.applicationContext.filesDir, "cartdeck/profile-registry.txt"))

    var state: ProfileRegistryState by mutableStateOf(store.read() ?: ProfileRegistryState())
        private set

    val activeProfile: ManagedProfile? get() = state.active()

    val hasManagerProfile: Boolean
        get() = state.profiles.any { !it.archived && it.kind == ProfileKind.MANAGER }

    /**
     * Ensures a canonical Owner (Manager) profile exists before additional profiles are added,
     * so creating a Junior or Standard profile can never leave the device without a Manager.
     */
    fun ensureManagerBaseline(current: ProfileRegistryState): ProfileRegistryState {
        if (current.profiles.any { !it.archived && it.kind == ProfileKind.MANAGER }) return current
        val ownerId = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
        val existingOwner = current.profile(ownerId)
        val updatedProfiles =
            if (existingOwner != null) {
                current.profiles.map {
                    if (it.profileId == ownerId) it.copy(kind = ProfileKind.MANAGER, archived = false) else it
                }
            } else {
                listOf(
                    ManagedProfile(
                        profileId = ownerId,
                        displayName = "Owner",
                        kind = ProfileKind.MANAGER,
                    ),
                ) + current.profiles
            }
        val nextActive = current.activeProfileId ?: ownerId
        return ProfileRegistryState(profiles = updatedProfiles, activeProfileId = nextActive)
    }

    /**
     * Manager-authenticated recovery for upgraded devices whose persisted registry contains only
     * Junior/Standard profiles with no Manager profile. Preserves all existing profiles and data.
     */
    suspend fun recoverOwnerManager(managerVerified: Boolean): Boolean {
        if (!managerVerified) return false
        val ownerId = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
        val withManager = ensureManagerBaseline(state)
        val managerId =
            withManager.profiles.firstOrNull { !it.archived && it.kind == ProfileKind.MANAGER }?.profileId ?: ownerId
        return persistAsync(withManager.copy(activeProfileId = managerId))
    }

    /** Persists [next] through the registry store; false when the write failed. */
    fun persist(next: ProfileRegistryState): Boolean {
        state = next
        return runCatching { store.write(next) }.isSuccess
    }

    suspend fun commitReview(
        expected: ProfileRegistryState,
        next: ProfileRegistryState,
    ): Boolean {
        val committed =
            withContext(Dispatchers.IO) { runCatching { store.replaceReviewed(expected, next) }.getOrDefault(false) }
        if (committed) state = next
        return committed
    }

    suspend fun persistAsync(next: ProfileRegistryState): Boolean {
        val ok = withContext(Dispatchers.IO) { runCatching { store.write(next) }.isSuccess }
        if (ok) {
            state = next
        }
        return ok
    }

    fun reload() {
        store.read()?.let { state = it }
    }
}

/** [SharedPreferences] exposed as the string map [CartVaultStateStore] persists through. */
internal class SharedPreferencesStringMap(
    private val preferences: SharedPreferences,
) : MutableMap<String, String> {
    override val size: Int get() = preferences.all.size

    override fun isEmpty(): Boolean = preferences.all.isEmpty()

    override fun containsKey(key: String): Boolean = preferences.contains(key)

    override fun containsValue(value: String): Boolean = preferences.all.containsValue(value)

    override fun get(key: String): String? = preferences.getString(key, null)

    override fun put(
        key: String,
        value: String,
    ): String? {
        val previous = get(key)
        preferences.edit().putString(key, value).apply()
        return previous
    }

    override fun remove(key: String): String? {
        val previous = get(key)
        preferences.edit().remove(key).apply()
        return previous
    }

    override fun putAll(from: Map<out String, String>) {
        val editor = preferences.edit()
        from.forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
    }

    override fun clear() {
        preferences.edit().clear().apply()
    }

    override val keys: MutableSet<String> get() = preferences.all.keys.toMutableSet()

    override val values: MutableCollection<String>
        get() =
            preferences.all.values
                .map { it as String }
                .toMutableList()

    override val entries: MutableSet<MutableMap.MutableEntry<String, String>>
        get() =
            preferences.all.entries
                .map { entry ->
                    object : MutableMap.MutableEntry<String, String> {
                        override val key: String = entry.key
                        override val value: String = entry.value as String

                        override fun setValue(newValue: String): String {
                            val previous = value
                            preferences.edit().putString(key, newValue).apply()
                            return previous
                        }
                    }
                }.toMutableSet()
}

/** Stage 3B.01 host: CARTVAULT Console Manager over persisted [CartVaultManager], BIOS readiness, and live engine inventory. */
@Composable
internal fun CartVaultConsolesDestination(
    profileHost: Wave3ProfileHost,
    games: List<Game> = emptyList(),
    biosManager: com.swordfish.lemuroid.lib.bios.BiosManager? = null,
    onOpenStorageBrowser: () -> Unit,
    onOpenSafeSave: (() -> Unit)? = null,
    onOpenFirmware: (() -> Unit)? = null,
    onSupport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store =
        remember(context) {
            CartVaultStateStore(
                SharedPreferencesStringMap(
                    context.getSharedPreferences("cartdeck_cartvault_manager", Context.MODE_PRIVATE),
                ),
            )
        }
    val manager = remember(store) { store.load() }
    val core =
        remember(manager) {
            CartVaultConsoleScreenCore(manager, recoveredFromCorruption = store.lastLoadRecovered)
        }
    val isJunior = profileHost.activeProfile?.kind == ProfileKind.JUNIOR
    val profileId = resolveCartVaultProfileId(profileHost.activeProfile?.profileId, manager)
    var model by remember(core, profileId) { mutableStateOf(core.model(profileId)) }
    var nativeVolumes by remember(context, games) {
        mutableStateOf<List<com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.Volume>>(emptyList())
    }
    var ps3Titles by remember(context) {
        mutableStateOf<List<com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.Ps3Title>>(emptyList())
    }
    var archivedPs3Titles by remember(context) {
        mutableStateOf<List<com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.ArchivedTitle>>(
            emptyList(),
        )
    }
    var biosReadyCount by remember(biosManager) { mutableStateOf<Pair<Int, Int>?>(null) }
    var inventoryLoaded by remember(context, games) { mutableStateOf(false) }
    var inventoryRevision by remember { mutableStateOf(0) }
    var vaultStatus by remember { mutableStateOf<String?>(null) }
    var vaultError by remember { mutableStateOf<String?>(null) }
    var vaultBusy by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(context, games, biosManager, inventoryRevision) {
        val (volumes, titles, archived, biosCounts) =
            withContext(Dispatchers.IO) {
                val discoveredVolumes =
                    runCatching {
                        com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.volumes(context, games)
                    }.getOrDefault(emptyList())
                val discoveredTitles =
                    runCatching {
                        com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.ps3Titles(context.filesDir)
                    }.getOrDefault(emptyList())
                val discoveredArchived =
                    runCatching {
                        com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.archivedPs3Titles(
                            context.filesDir,
                        )
                    }.getOrDefault(emptyList())
                val bios =
                    biosManager?.let { mgr ->
                        runCatching {
                            val info = mgr.getBiosInfo()
                            info.detected.size to (info.detected.size + info.notDetected.size)
                        }.getOrNull()
                    }
                listOf(discoveredVolumes, discoveredTitles, discoveredArchived, bios)
            }
        @Suppress("UNCHECKED_CAST")
        nativeVolumes = volumes as List<com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.Volume>
        @Suppress("UNCHECKED_CAST")
        ps3Titles = titles as List<com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.Ps3Title>
        @Suppress("UNCHECKED_CAST")
        archivedPs3Titles =
            archived as List<com.swordfish.lemuroid.app.shared.cartvault.NativeConsoleInventory.ArchivedTitle>
        @Suppress("UNCHECKED_CAST")
        biosReadyCount = biosCounts as Pair<Int, Int>?
        inventoryLoaded = true
    }

    fun persistAndRefresh() {
        store.save(manager)
        model = core.model(profileId)
    }

    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (isJunior) {
                StatusLine(
                    "Junior profile is read-only in CARTVAULT. Switch to a Manager or Standard profile to edit.",
                    StatusKind.ERROR,
                )
            }
            vaultStatus?.let { StatusLine(it, StatusKind.SUCCESS) }
            vaultError?.let { StatusLine(it, StatusKind.ERROR) }
            CartVaultConsoleScreen(
                model = model,
                onCreateConsole = { name ->
                    if (isJunior) {
                        vaultError = "Junior profiles cannot create virtual consoles."
                    } else {
                        val suffix = UUID.randomUUID().toString()
                        core.createConsole(
                            profileId,
                            ConsoleIdentity("console-$suffix", "pid-$suffix", name.trim()),
                        )
                        persistAndRefresh()
                    }
                },
                onRenameConsole = { consoleId, newName ->
                    if (isJunior) {
                        vaultError = "Junior profiles cannot rename virtual consoles."
                    } else {
                        core.renameConsole(profileId, consoleId, newName)
                        persistAndRefresh()
                    }
                },
                onArchiveConsole = { consoleId ->
                    if (isJunior) {
                        vaultError = "Junior profiles cannot archive virtual consoles."
                    } else {
                        core.archiveConsole(profileId, consoleId)
                        persistAndRefresh()
                    }
                },
                onDismissFirstUseNote = {
                    core.dismissFirstUseNote()
                    model = core.model(profileId)
                },
                onSupport = onSupport,
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
            ) {
                if (inventoryLoaded) {
                    val presentVolumes =
                        nativeVolumes.filter {
                            it.present && (NativeGameSystems.ps3Active || !it.label.startsWith("PS3 "))
                        }
                    androidx.compose.material3.Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(18.dp),
                        tonalElevation = 2.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            biosReadyCount?.let { (detected, total) ->
                                Text(
                                    "Firmware & BIOS: $detected of $total recognised files installed",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                )
                            }
                            Text(
                                "Installed engine storage volumes " +
                                    "(${presentVolumes.size} active of ${nativeVolumes.size})",
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                            )
                            if (presentVolumes.isEmpty()) {
                                Text(
                                    "No native engine memory cards, NANDs or virtual HDDs have been created yet.",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                )
                            } else {
                                presentVolumes.forEach { volume ->
                                    val sizeText =
                                        volume.bytes?.let {
                                            com.swordfish.lemuroid.app.shared.cartvault.ByteFormat.format(it)
                                        } ?: "Size unavailable"
                                    Text(
                                        "${volume.label} · ${volume.owner} · $sizeText",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            if (NativeGameSystems.ps3Active && ps3Titles.isNotEmpty()) {
                                Text(
                                    "Installed PlayStation 3 titles (${ps3Titles.size})",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                )
                                ps3Titles.forEach { title ->
                                    val sizeText =
                                        title.bytes?.let {
                                            com.swordfish.lemuroid.app.shared.cartvault.ByteFormat.format(it)
                                        } ?: "Size unavailable"
                                    val status = if (title.executablePresent) "Executable present" else "Data only"
                                    Text(
                                        "${title.title} (${title.id}) · ${title.engine} · $status · $sizeText",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    )
                                    if (!isJunior) {
                                        TextButton(
                                            enabled = !vaultBusy,
                                            onClick = {
                                                vaultBusy = true
                                                vaultStatus = null
                                                vaultError = null
                                                scope.launch {
                                                    val res =
                                                        withContext(Dispatchers.IO) {
                                                            runCatching {
                                                                com.swordfish.lemuroid.app.mobile.feature.product
                                                                    .LegacySafeSaveAccess.requireOwner(context)
                                                                val lease =
                                                                    checkNotNull(
                                                                        com.swordfish.lemuroid.lib.saves.safesave
                                                                            .SaveStorageLease.acquire(context),
                                                                    ) { "Close active games before archiving" }
                                                                lease.use {
                                                                    com.swordfish.lemuroid.app.shared.cartvault
                                                                        .NativeConsoleInventory.archivePs3Title(
                                                                            context.filesDir,
                                                                            title,
                                                                        )
                                                                }
                                                            }
                                                        }
                                                    res.onSuccess {
                                                        vaultStatus = "Archived PS3 title ${title.id} safely."
                                                    }.onFailure {
                                                        vaultError = it.message ?: "Could not archive PS3 title."
                                                    }
                                                    inventoryRevision++
                                                    vaultBusy = false
                                                }
                                            },
                                        ) { Text("Archive PS3 title ${title.id}") }
                                    }
                                }
                            }
                            if (NativeGameSystems.ps3Active && archivedPs3Titles.isNotEmpty()) {
                                Text(
                                    "Archived PlayStation 3 titles (${archivedPs3Titles.size})",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                )
                                archivedPs3Titles.forEach { archived ->
                                    Text(
                                        "${archived.title.title} (${archived.title.id}) · ${archived.engine}",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    )
                                    if (!isJunior) {
                                        TextButton(
                                            enabled = !vaultBusy,
                                            onClick = {
                                                vaultBusy = true
                                                vaultStatus = null
                                                vaultError = null
                                                scope.launch {
                                                    val res =
                                                        withContext(Dispatchers.IO) {
                                                            runCatching {
                                                                com.swordfish.lemuroid.app.mobile.feature.product
                                                                    .LegacySafeSaveAccess.requireOwner(context)
                                                                val lease =
                                                                    checkNotNull(
                                                                        com.swordfish.lemuroid.lib.saves.safesave
                                                                            .SaveStorageLease.acquire(context),
                                                                    ) { "Close active games before restoring" }
                                                                lease.use {
                                                                    com.swordfish.lemuroid.app.shared.cartvault
                                                                        .NativeConsoleInventory.restorePs3Title(
                                                                            context.filesDir,
                                                                            archived,
                                                                        )
                                                                }
                                                            }
                                                        }
                                                    res.onSuccess {
                                                        vaultStatus = "Restored PS3 title ${archived.title.id}."
                                                    }.onFailure {
                                                        vaultError = it.message ?: "Could not restore PS3 title."
                                                    }
                                                    inventoryRevision++
                                                    vaultBusy = false
                                                }
                                            },
                                        ) { Text("Restore PS3 title ${archived.title.id}") }
                                    }
                                }
                            }
                        }
                    }
                }
                onOpenFirmware?.let {
                    TextButton(onClick = it) { Text("Manage Firmware & BIOS") }
                }
                onOpenSafeSave?.let {
                    TextButton(onClick = it) { Text("Open SafeSave") }
                }
                TextButton(onClick = onOpenStorageBrowser) { Text("Browse CARTVAULT storage") }
            }
        }
    }
}

/**
 * Stage 3B.02 host: Profile Manager over the shared registry. The credential gate
 * reads the activity's verified state, which is set only through
 * [DeviceParentCredentialVerifier]'s device-credential prompt (MainActivity
 * owns the verifier and the verify action); a fresh process starts
 * unverified, matching ProfileSessionCoordinator's locked-start rule.
 * Profile switches are gated by [ProfileSessionAdapters.idleFence] so no switch
 * can race an active gameplay session, save lease, or pending save recovery.
 */
private enum class ProfileSurfaceTab {
    PLAYERS,
    MANAGE,
}

@Composable
internal fun ProfileManagerDestination(
    onAppearance: (() -> Unit)? = null,
    onOpenStudio: ((com.swordfish.lemuroid.app.mobile.feature.shelf.StudioDestination) -> Unit)? = null,
    profileHost: Wave3ProfileHost,
    games: List<Game> = emptyList(),
    managerVerified: Boolean,
    onVerifyManager: () -> Unit,
    onOpenPlayroom: () -> Unit,
    onReturnToShelf: (() -> Unit)? = null,
    onEnterJuniorSession: (() -> Unit)? = null,
    onAuthenticateJuniorExit: (suspend () -> Boolean)? = null,
    modifier: Modifier = Modifier,
) {
    com.swordfish.lemuroid.app.mobile.feature.shelf.Celebration(
        true,
        com.swordfish.lemuroid.app.mobile.feature.shelf.CartEvent.PROFILE,
    )
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val switchFence =
        remember(context) {
            com.swordfish.lemuroid.app.shared.profile.ProfileSessionAdapters.idleFence(context)
        }
    val allowlistStore =
        remember(context) {
            com.swordfish.lemuroid.app.shared.profile.JuniorAllowlistStore.open(context)
        }
    var stateRevision by remember { mutableStateOf(0) }
    val core =
        remember(profileHost, managerVerified, stateRevision) {
            ProfileManagerScreenCore(
                Wave3JuniorPolicyConfig,
                ManagerCredentialGate { managerVerified },
                profileHost.state,
            )
        }
    var model by remember(core) { mutableStateOf(core.model()) }
    var persistFailed by remember(core) { mutableStateOf(false) }
    var switchBlocked by remember(core) { mutableStateOf<String?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var allowlists by remember(allowlistStore) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var selectedJuniorId by remember(managerVerified, profileHost.activeProfile?.profileId) {
        mutableStateOf<String?>(null)
    }
    val latestManagerVerified by rememberUpdatedState(managerVerified)
    var cartridgeSearch by remember(selectedJuniorId) { mutableStateOf("") }
    var selectedConsoleFilter by remember(selectedJuniorId) { mutableStateOf<String?>(null) }
    var visibleCartridgeLimit by remember(selectedJuniorId) { mutableStateOf(8) }
    var confirmClearApprovals by remember(selectedJuniorId) { mutableStateOf<ManagedProfile?>(null) }
    var showAdvancedAdmin by remember { mutableStateOf(false) }
    var selectedTab by remember {
        mutableStateOf(if (managerVerified) ProfileSurfaceTab.MANAGE else ProfileSurfaceTab.PLAYERS)
    }

    androidx.compose.runtime.LaunchedEffect(allowlistStore, managerVerified) {
        allowlists = withContext(Dispatchers.IO) { allowlistStore.readAll() }
    }

    fun apply(block: () -> Unit) {
        if (busy) return
        switchBlocked = null
        statusNotice = null
        block()
        val next = core.state
        model = core.model()
        scope.launch {
            persistFailed = !profileHost.persistAsync(next)
        }
    }

    fun clearJunior(profileId: String) {
        val expected = profileHost.state
        if (busy || !latestManagerVerified || expected.active()?.kind == ProfileKind.JUNIOR ||
            expected.profile(profileId)?.kind != ProfileKind.JUNIOR
        ) {
            return
        }
        busy = true
        scope.launch {
            try {
                val approved = onAuthenticateJuniorExit?.invoke() == true
                if (!approved) {
                    switchBlocked = "Confirm your device credential to turn off Junior protections."
                    return@launch
                }
                val idle =
                    switchFence.whileIdle {
                        withContext(Dispatchers.IO) { profileHost.reload() }
                        if (expected != profileHost.state) {
                            switchBlocked = "Profile changed. Review the current player and try again."
                        } else {
                            val authority = ProfileLifecycleManager(Wave3JuniorPolicyConfig) { approved }
                            when (val outcome = authority.setJunior(expected, profileId, false)) {
                                is ProfileOperation.Applied -> {
                                    persistFailed = !profileHost.persistAsync(outcome.state)
                                    stateRevision++
                                }
                                is ProfileOperation.Refused -> switchBlocked = outcome.reason
                            }
                        }
                    }
                if (!idle) switchBlocked = "Close gameplay before changing Junior protections."
            } finally {
                busy = false
            }
        }
    }

    fun createProfileWithManagerBaseline(
        rawName: String,
        kind: ProfileKind,
        identity: CartProfileIdentity? = null,
        onSaved: () -> Unit = {},
    ) {
        if (busy || !latestManagerVerified || profileHost.activeProfile?.kind == ProfileKind.JUNIOR) return
        val name = rawName.trim()
        if (name.isEmpty() || name.length > 32 ||
            profileHost.ensureManagerBaseline(profileHost.state).profiles.any {
                it.displayName.equals(name, ignoreCase = true)
            }
        ) {
            switchBlocked = "Enter a unique name of 1–32 characters."
            return
        }
        if (kind == ProfileKind.MANAGER) return
        busy = true
        persistFailed = false
        switchBlocked = null
        statusNotice = null
        scope.launch {
            try {
                val allowed =
                    switchFence.whileIdle {
                        if (!latestManagerVerified || profileHost.activeProfile?.kind == ProfileKind.JUNIOR) {
                            switchBlocked = "Manager verification required."
                        } else {
                            val baseline = profileHost.ensureManagerBaseline(profileHost.state)
                            val lifecycle = ProfileLifecycleManager(Wave3JuniorPolicyConfig) { latestManagerVerified }
                            val createdId = UUID.randomUUID().toString()
                            val created =
                                ManagedProfile(
                                    createdId,
                                    name,
                                    kind,
                                    identityRecipe = identity?.encode(),
                                )
                            when (val result = lifecycle.create(baseline, created)) {
                                is ProfileOperation.Refused -> switchBlocked = result.reason
                                is ProfileOperation.Applied -> {
                                    persistFailed = !profileHost.persistAsync(result.state)
                                    if (!persistFailed) {
                                        stateRevision++
                                        if (kind == ProfileKind.JUNIOR) {
                                            statusNotice = "Select Edit profile to approve games."
                                        } else {
                                            statusNotice = "Created Standard profile with isolated saves."
                                        }
                                        onSaved()
                                    }
                                }
                            }
                        }
                    }
                if (!allowed) switchBlocked = "Close the active game or save operation before creating a profile."
            } finally {
                busy = false
            }
        }
    }

    fun applySwitch(
        profileId: String,
        openPlayroomOnSuccess: Boolean = false,
        returnToShelfOnSuccess: Boolean = false,
    ) {
        if (busy) return
        busy = true
        switchBlocked = null
        statusNotice = null
        scope.launch {
            val currentlyJunior = profileHost.activeProfile?.kind == ProfileKind.JUNIOR
            val targetProfile = profileHost.state.profile(profileId)
            val leavingJunior = currentlyJunior && profileId != profileHost.activeProfile?.profileId
            // A1: Leaving an active JUNIOR session ALWAYS requires a fresh Manager authentication
            // challenge and never reuses an earlier setup credential.
            val freshExitOk =
                if (leavingJunior && onAuthenticateJuniorExit != null) {
                    onAuthenticateJuniorExit.invoke()
                } else {
                    true
                }
            if (!freshExitOk) {
                switchBlocked = "Manager authentication is required to leave JUNIOR mode."
                busy = false
                return@launch
            }
            val effectiveCore =
                if (leavingJunior && onAuthenticateJuniorExit != null) {
                    ProfileManagerScreenCore(
                        Wave3JuniorPolicyConfig,
                        ManagerCredentialGate { true },
                        profileHost.state,
                    )
                } else {
                    core
                }
            var nextState: ProfileRegistryState? = null
            var refusal: String? = null
            val allowed =
                switchFence.whileIdle {
                    effectiveCore.switch(profileId)
                    refusal = effectiveCore.lastResultText
                    if (refusal == null) {
                        nextState = effectiveCore.state
                    }
                }
            if (!allowed) {
                switchBlocked =
                    "Cannot switch profiles while a game is running or a save operation is in progress."
            } else if (refusal != null) {
                switchBlocked = refusal
                model = effectiveCore.model()
            } else if (nextState != null) {
                persistFailed = !profileHost.persistAsync(requireNotNull(nextState))
                model = effectiveCore.model()
                stateRevision++
                if (!persistFailed) {
                    if (targetProfile?.kind == ProfileKind.JUNIOR || openPlayroomOnSuccess) {
                        onEnterJuniorSession?.invoke()
                        withContext(Dispatchers.Main.immediate) { onOpenPlayroom() }
                    } else if (returnToShelfOnSuccess) {
                        withContext(Dispatchers.Main.immediate) { onReturnToShelf?.invoke() }
                    }
                }
            }
            busy = false
        }
    }

    val currentState = profileHost.state
    val activeProfile = currentState.active()
    val hasManager = profileHost.hasManagerProfile
    val activeProfiles = currentState.profiles.filter { !it.archived }
    val juniorProfiles = activeProfiles.filter { it.kind == ProfileKind.JUNIOR }
    val activeJunior =
        juniorProfiles.singleOrNull {
            managerVerified && it.profileId == selectedJuniorId && activeProfile?.kind != ProfileKind.JUNIOR
        }
    androidx.activity.compose.BackHandler(
        enabled = activeJunior != null && !showAdvancedAdmin && confirmClearApprovals == null,
    ) {
        selectedJuniorId = null
    }
    val inJuniorSession = activeProfile?.kind == ProfileKind.JUNIOR
    var showIdentityJourney by remember(activeProfile?.profileId) { mutableStateOf(false) }
    var addingIdentity by remember(activeProfile?.profileId) { mutableStateOf(false) }
    var colourOnly by remember(activeProfile?.profileId) { mutableStateOf(false) }
    var managedIdentityId by remember(activeProfile?.profileId) { mutableStateOf<String?>(null) }
    var removalReviewId by remember(activeProfile?.profileId) { mutableStateOf<String?>(null) }
    val managedIdentity = managedIdentityId?.let(currentState::profile)?.takeUnless { it.archived }
    var archiveError by remember(removalReviewId) { mutableStateOf<String?>(null) }
    val protectedOwner = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
    val reviewProfile = removalReviewId?.let(currentState::profile)
    val mayEditIdentity =
        when {
            inJuniorSession -> false
            managedIdentityId != null -> managerVerified && managedIdentity != null
            else -> activeProfile != null || currentState.profiles.isEmpty()
        }
    val mayAddIdentity = !inJuniorSession && managerVerified
    androidx.compose.runtime.LaunchedEffect(mayEditIdentity, mayAddIdentity, addingIdentity) {
        if (!(if (addingIdentity) mayAddIdentity else mayEditIdentity)) {
            showIdentityJourney = false
        }
    }
    androidx.compose.runtime.LaunchedEffect(managerVerified, inJuniorSession) {
        if (!managerVerified || inJuniorSession) {
            if (managedIdentityId != null) showIdentityJourney = false
            managedIdentityId = null
            removalReviewId = null
        }
    }
    var showMyProfile by remember(activeProfile?.profileId) { mutableStateOf(false) }
    var editProfileName by remember(activeProfile?.profileId) { mutableStateOf(false) }
    var draftProfileName by remember(activeProfile?.profileId) {
        mutableStateOf(activeProfile?.displayName.orEmpty())
    }
    androidx.activity.compose.BackHandler(
        enabled = showMyProfile && !showIdentityJourney && !inJuniorSession && selectedTab == ProfileSurfaceTab.PLAYERS,
    ) {
        if (!busy) {
            if (editProfileName) {
                editProfileName = false
            } else {
                showMyProfile = false
            }
        }
    }

    val clearTarget = confirmClearApprovals
    if (clearTarget != null && clearTarget == activeJunior) {
        com.swordfish.lemuroid.app.shared.input.AlertDialog(
            onDismissRequest = { confirmClearApprovals = null },
            title = { Text("Clear all approved cartridges?") },
            text = {
                Text(
                    "All cartridges will be removed from ${clearTarget.displayName}'s Playroom allowlist. " +
                        "Your library and saves are not deleted.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = clearTarget
                        confirmClearApprovals = null
                        scope.launch {
                            val updated = withContext(Dispatchers.IO) { allowlistStore.clearFor(target.profileId) }
                            allowlists = allowlists + (target.profileId to updated)
                            statusNotice = "Cleared Playroom approvals for ${target.displayName}."
                        }
                    },
                ) { Text("Clear all") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearApprovals = null }) { Text("Cancel") }
            },
        )
    }

    com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme {
        val brandPalette = com.swordfish.lemuroid.app.mobile.feature.product.LocalSafeSavePalette.current
        androidx.compose.material3.Surface(
            modifier = modifier.fillMaxSize(),
            color = brandPalette.backdrop,
            contentColor = brandPalette.creamInk,
        ) {
            if (reviewProfile != null && mayAddIdentity && !inJuniorSession) {
                ProfileRemovalReview(
                    profile = reviewProfile,
                    active = reviewProfile.profileId == currentState.activeProfileId,
                    onExit = { if (!busy) removalReviewId = null },
                    busy = busy,
                    error = archiveError,
                    onConfirm = { deleting ->
                        if (!busy && latestManagerVerified && reviewProfile.profileId != protectedOwner) {
                            busy = true
                            scope.launch {
                                try {
                                    val idle =
                                        switchFence.whileIdle {
                                            withContext(Dispatchers.IO) { profileHost.reload() }
                                            if (profileHost.state != currentState ||
                                                !latestManagerVerified || inJuniorSession
                                            ) {
                                                archiveError = "Player or permissions changed. Review again."
                                            } else {
                                                val authority =
                                                    ProfileLifecycleManager(
                                                        Wave3JuniorPolicyConfig,
                                                    ) { latestManagerVerified }
                                                val result =
                                                    if (deleting) {
                                                        authority.deleteIdentity(currentState, reviewProfile)
                                                    } else if (reviewProfile.archived) {
                                                        authority.unarchive(
                                                            currentState,
                                                            reviewProfile.profileId,
                                                        )
                                                    } else {
                                                        authority.archive(currentState, reviewProfile.profileId)
                                                    }
                                                when (result) {
                                                    is ProfileOperation.Refused -> archiveError = result.reason
                                                    is ProfileOperation.Applied ->
                                                        if (profileHost.commitReview(currentState, result.state)) {
                                                            statusNotice =
                                                                if (deleting) {
                                                                    "Identity deleted. Files kept."
                                                                } else {
                                                                    null
                                                                }
                                                            removalReviewId = null
                                                            stateRevision++
                                                        } else {
                                                            archiveError = "Could not save this change. Check storage."
                                                        }
                                                }
                                            }
                                        }
                                    if (!idle) archiveError = "Close gameplay and try again."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                )
                return@Surface
            }
            if (showIdentityJourney && (if (addingIdentity) mayAddIdentity else mayEditIdentity)) {
                CartIdentityJourney(
                    adding = addingIdentity,
                    profile = if (addingIdentity) null else managedIdentity ?: activeProfile,
                    existingNames = currentState.profiles.map { it.displayName },
                    busy = busy,
                    notice = if (persistFailed) "Profile changes could not be saved to storage." else switchBlocked,
                    onSave = { name, kind, identity ->
                        if (addingIdentity) {
                            createProfileWithManagerBaseline(name, kind, identity) {
                                showIdentityJourney = false
                                selectedTab = ProfileSurfaceTab.MANAGE
                            }
                        } else if (!busy && mayEditIdentity) {
                            val requestedManagedId = managedIdentityId
                            busy = true
                            persistFailed = false
                            statusNotice = null
                            switchBlocked = null
                            scope.launch {
                                try {
                                    val allowed =
                                        switchFence.whileIdle {
                                            val current = profileHost.state
                                            val baseline =
                                                if (current.active() == null) {
                                                    profileHost.ensureManagerBaseline(current)
                                                } else {
                                                    current
                                                }
                                            val target =
                                                if (requestedManagedId != null) {
                                                    baseline.profile(requestedManagedId)
                                                } else {
                                                    baseline.active()
                                                }
                                            if (target == null || current.activeProfileId != activeProfile?.profileId ||
                                                (requestedManagedId != null && !latestManagerVerified)
                                            ) {
                                                switchBlocked = "Profile or Manager authority changed."
                                            } else {
                                                val lifecycle =
                                                    ProfileLifecycleManager(Wave3JuniorPolicyConfig) {
                                                        latestManagerVerified
                                                    }
                                                val result = lifecycle.setIdentity(baseline, target.profileId, identity)
                                                when (result) {
                                                    is ProfileOperation.Refused -> switchBlocked = result.reason
                                                    is ProfileOperation.Applied -> {
                                                        persistFailed = !profileHost.persistAsync(result.state)
                                                        if (!persistFailed) {
                                                            stateRevision++
                                                            statusNotice = "Profile identity saved."
                                                            showIdentityJourney = false
                                                            managedIdentityId = null
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    if (!allowed) switchBlocked = "Close the active game or save operation first."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    },
                    onExit = {
                        showIdentityJourney = false
                        managedIdentityId = null
                        switchBlocked = null
                        persistFailed = false
                    },
                    startAtColour = colourOnly,
                )
                return@Surface
            }
            val compactProfile = compactProductHeight()
            val gap = if (compactProfile) 8.dp else 12.dp
            val profileScroll = rememberScrollState()
            androidx.compose.runtime.LaunchedEffect(selectedTab, showMyProfile, editProfileName, selectedJuniorId) {
                profileScroll.scrollTo(0)
            }
            Column(
                modifier =
                    Modifier.fillMaxWidth().verticalScroll(
                        profileScroll,
                    ).padding(horizontal = 16.dp, vertical = gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(ProfileSurfaceTab.PLAYERS to "Who's playing", ProfileSurfaceTab.MANAGE to "Manage profiles")
                        .forEach { (tab, label) ->
                            val current = selectedTab == tab
                            val palette = androidx.compose.material3.MaterialTheme.colorScheme
                            androidx.compose.material3.OutlinedButton(
                                modifier = Modifier.weight(1f).semantics { selected = current },
                                onClick = {
                                    editProfileName = false
                                    showMyProfile = false
                                    selectedJuniorId = null
                                    selectedTab = tab
                                },
                                colors =
                                    androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (current) palette.primaryContainer else palette.surface,
                                        contentColor = if (current) palette.onPrimaryContainer else palette.onSurface,
                                    ),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text(label) }
                        }
                }
                if (persistFailed) {
                    StatusLine("Profile changes could not be saved to storage.", StatusKind.ERROR)
                }
                switchBlocked?.let { reason ->
                    StatusLine(reason, StatusKind.ERROR)
                }
                statusNotice?.let { notice ->
                    StatusLine(notice, StatusKind.SUCCESS)
                }

                // Upgrade safety recovery card (always reachable if a legacy device has no Manager)
                if (currentState.profiles.isNotEmpty() && !hasManager) {
                    androidx.compose.material3.Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Owner (Manager) profile missing",
                                style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "Restore the Owner (Manager) profile so you can manage SafeSave, " +
                                    "Storage Browser, and JUNIOR sessions. Existing profiles stay intact.",
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            )
                            if (!managerVerified) {
                                androidx.compose.material3.Button(
                                    onClick = onVerifyManager,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Verify Manager credential to restore Owner") }
                            } else {
                                androidx.compose.material3.Button(
                                    enabled = !busy,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            val ok =
                                                switchFence.whileIdle {
                                                    profileHost.recoverOwnerManager(managerVerified = true)
                                                }
                                            if (ok) {
                                                stateRevision++
                                                statusNotice = "Owner (Manager) profile restored and activated."
                                            } else {
                                                switchBlocked =
                                                    "Close any active game or save task before restoring Owner."
                                            }
                                            busy = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Restore & switch to Owner (Manager)") }
                            }
                        }
                    }
                }

                if (selectedTab == ProfileSurfaceTab.PLAYERS && showMyProfile && !inJuniorSession) {
                    val profile = activeProfile
                    val ownerId = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
                    Text(
                        if (editProfileName) "Edit name" else "My profile",
                        style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                    )
                    if (editProfileName) Text(profile?.displayName ?: "Owner")
                    com.swordfish.lemuroid.app.shared.profile.ProfileRoleMarker(
                        profile?.kind ?: ProfileKind.MANAGER,
                        profile == null || profile.profileId == ownerId,
                    )
                    if (profile == null || profile.profileId == ownerId) {
                        Text("Protected Owner · This profile cannot be deleted.")
                    }
                    if (editProfileName && profile != null) {
                        val name = draftProfileName.trim()
                        val unique =
                            currentState.profiles.none {
                                it.profileId != profile.profileId && it.displayName.equals(name, ignoreCase = true)
                            }
                        val mayRename = profile.kind != ProfileKind.JUNIOR && profile == activeProfile
                        ProfileIdentityArtwork(
                            CartProfileIdentity.forProfile(profile),
                            "Profile identity",
                            Modifier.size(80.dp),
                        )
                        androidx.compose.material3.OutlinedTextField(
                            value = draftProfileName,
                            onValueChange = { draftProfileName = it.take(32) },
                            label = { Text("Display name") },
                            singleLine = true,
                            isError = name.isEmpty() || !unique,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("Your profile ID and game progress stay the same.")
                        androidx.compose.material3.Button(
                            enabled = !busy && mayRename && name.isNotEmpty() && unique,
                            onClick = {
                                if (!busy && profileHost.activeProfile?.profileId == profile.profileId) {
                                    busy = true
                                    statusNotice = null
                                    switchBlocked = null
                                    val renameCore =
                                        ProfileManagerScreenCore(
                                            Wave3JuniorPolicyConfig,
                                            ManagerCredentialGate { managerVerified },
                                            profileHost.state,
                                        )
                                    renameCore.rename(profile.profileId, name)
                                    val refusal = renameCore.lastResultText
                                    if (refusal != null) {
                                        switchBlocked = refusal
                                        busy = false
                                    } else {
                                        scope.launch {
                                            persistFailed = !profileHost.persistAsync(renameCore.state)
                                            if (!persistFailed) {
                                                stateRevision++
                                                statusNotice = "Profile name saved."
                                                editProfileName = false
                                            }
                                            busy = false
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Save name") }
                    } else {
                        val activeAppearance =
                            com.swordfish.lemuroid.app.mobile.feature.shelf.LocalShelfAppearance.current
                        com.swordfish.lemuroid.app.mobile.feature.shelf.PlayerBannerCard(
                            banner =
                                com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckBannerCatalogue.byId(
                                    activeAppearance.bannerId,
                                ),
                            playerName = profile?.displayName ?: "Owner",
                            identity = CartProfileIdentity.forProfile(profile),
                            subtitle =
                                com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns.displayTitle(
                                    activeAppearance,
                                ),
                            highContrast = activeAppearance.highContrast,
                        )
                        if (mayEditIdentity && (onOpenStudio != null || onAppearance != null)) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = {
                                    onOpenStudio?.invoke(
                                        com.swordfish.lemuroid.app.mobile.feature.shelf.StudioDestination.HOME,
                                    ) ?: onAppearance?.invoke()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Customisation Studio")
                            }
                            if (onOpenStudio != null) {
                                val bannersDest =
                                    com.swordfish.lemuroid.app.mobile.feature.shelf.StudioDestination.PLAYER_BANNERS
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { onOpenStudio.invoke(bannersDest) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Player banner")
                                }
                            }
                        }
                        if (mayEditIdentity) {
                            androidx.compose.material3.Button(
                                enabled = !busy,
                                onClick = {
                                    addingIdentity = false
                                    colourOnly = false
                                    showIdentityJourney = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Build or choose your CARTY") }
                            androidx.compose.material3.OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy,
                                onClick = {
                                    addingIdentity = false
                                    colourOnly = true
                                    showIdentityJourney = true
                                },
                            ) { Text("Profile colour") }
                        } else if (profile == null) {
                            androidx.compose.material3.Button(onClick = onVerifyManager) {
                                Text("Verify manager credential")
                            }
                        }
                        if (profile != null && profile.kind != ProfileKind.JUNIOR) {
                            androidx.compose.material3.OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !busy,
                                onClick = {
                                    draftProfileName = profile.displayName
                                    editProfileName = true
                                },
                            ) { Text("Edit name") }
                        } else if (profile != null) {
                            androidx.compose.material3.Button(onClick = onVerifyManager) {
                                Text("Verify manager credential")
                            }
                        } else {
                            Text("Set up the existing Owner profile before editing its name.")
                        }
                    }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            if (editProfileName) editProfileName = false else showMyProfile = false
                        },
                    ) { Text("Back") }
                } else if (selectedTab == ProfileSurfaceTab.PLAYERS) {
                    val currentKind = activeProfile?.kind ?: ProfileKind.MANAGER
                    val activeAppearance = LocalShelfAppearance.current
                    val palette = MaterialTheme.colorScheme
                    val role =
                        when (currentKind) {
                            ProfileKind.MANAGER -> "Owner · Original saves"
                            ProfileKind.JUNIOR -> "JUNIOR Playroom · Approved games"
                            ProfileKind.STANDARD -> "Standard player · Separate saves where supported"
                        }
                    val identity: @Composable () -> Unit = {
                        PlayerBannerCard(
                            banner = CartdeckBannerCatalogue.byId(activeAppearance.bannerId),
                            playerName = activeProfile?.displayName ?: "Owner",
                            identity = CartProfileIdentity.forProfile(activeProfile),
                            subtitle = role,
                            highContrast = activeAppearance.highContrast,
                        )
                    }
                    val actions: @Composable () -> Unit = {
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                            if (onOpenStudio != null || onAppearance != null) {
                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        onOpenStudio?.invoke(StudioDestination.HOME) ?: onAppearance?.invoke()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    androidx.compose.material3.Icon(
                                        androidx.compose.material.icons.Icons.Filled.Palette,
                                        contentDescription = null,
                                    )
                                    Text("Customisation Studio", Modifier.padding(start = 8.dp))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    enabled = !busy,
                                    onClick = { showMyProfile = true },
                                ) { Text("My profile") }
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    enabled = !busy,
                                    onClick = {
                                        if (mayAddIdentity) {
                                            addingIdentity = true
                                            colourOnly = false
                                            showIdentityJourney = true
                                        } else {
                                            selectedTab = ProfileSurfaceTab.MANAGE
                                        }
                                    },
                                ) { Text("Add player") }
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surfaceContainer,
                    ) {
                        Column(Modifier.padding(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Text("Current player", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                                if (!inJuniorSession && mayEditIdentity && onOpenStudio != null) {
                                    androidx.compose.material3.TextButton(
                                        enabled = !busy,
                                        onClick = { onOpenStudio.invoke(StudioDestination.MY_CARTY) },
                                    ) { Text("My CARTY") }
                                }
                            }
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                if (!inJuniorSession && maxWidth >= 560.dp) {
                                    Row(
                                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Column(Modifier.weight(1.1f)) { identity() }
                                        Column(Modifier.weight(1f)) { actions() }
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                                        identity()
                                        if (!inJuniorSession) actions()
                                    }
                                }
                            }
                        }
                    }
                    if (activeProfiles.isEmpty()) {
                        androidx.compose.material3.Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 2.dp,
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Single-player Owner mode",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "Add a player or set up a JUNIOR Playroom with approved games.",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                )
                                androidx.compose.material3.Button(
                                    onClick = { selectedTab = ProfileSurfaceTab.MANAGE },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Set up players or JUNIOR Playroom")
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (activeProfiles.any { it.profileId != currentState.activeProfileId }) {
                                Text("Switch player", style = MaterialTheme.typography.titleMedium)
                            }
                            activeProfiles.filter {
                                it.profileId != currentState.activeProfileId ||
                                    it.kind == ProfileKind.JUNIOR
                            }.forEach { profile ->
                                val isCurrent = profile.profileId == currentState.activeProfileId
                                val approvedCount = allowlists[profile.profileId]?.size ?: 0
                                val mutedInk =
                                    androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                                androidx.compose.material3.Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
                                        val stacked =
                                            maxWidth < 420.dp ||
                                                androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
                                        val switch: @Composable () -> Unit = {
                                            when {
                                                profile.kind == ProfileKind.JUNIOR -> {
                                                    Button(
                                                        modifier = if (stacked) Modifier.fillMaxWidth() else Modifier,
                                                        enabled = !busy,
                                                        onClick = {
                                                            if (isCurrent) {
                                                                onEnterJuniorSession?.invoke()
                                                                onOpenPlayroom()
                                                            } else {
                                                                applySwitch(
                                                                    profile.profileId,
                                                                    openPlayroomOnSuccess = true,
                                                                )
                                                            }
                                                        },
                                                    ) {
                                                        Text(if (isCurrent) "Playroom" else "Enter JUNIOR")
                                                    }
                                                }
                                                !isCurrent -> {
                                                    Button(
                                                        modifier = if (stacked) Modifier.fillMaxWidth() else Modifier,
                                                        enabled = !busy,
                                                        onClick = {
                                                            if (inJuniorSession && !managerVerified &&
                                                                onAuthenticateJuniorExit == null
                                                            ) {
                                                                onVerifyManager()
                                                            } else {
                                                                applySwitch(
                                                                    profile.profileId,
                                                                    returnToShelfOnSuccess =
                                                                        profile.kind == ProfileKind.MANAGER,
                                                                )
                                                            }
                                                        },
                                                    ) {
                                                        Text(
                                                            if (profile.kind == ProfileKind.MANAGER) {
                                                                "Return to Owner"
                                                            } else {
                                                                "Switch"
                                                            },
                                                        )
                                                    }
                                                }
                                                else -> {
                                                    val primaryColor =
                                                        androidx.compose.material3.MaterialTheme.colorScheme.primary
                                                    val labelStyle =
                                                        androidx.compose.material3.MaterialTheme.typography.labelLarge
                                                    Text("Active", style = labelStyle, color = primaryColor)
                                                }
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                            ) {
                                                ProfileIdentityArtwork(
                                                    CartProfileIdentity.forProfile(profile),
                                                    "CARTY for ${profile.displayName}",
                                                    Modifier.size(52.dp),
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        profile.displayName,
                                                        style =
                                                            ProductType(
                                                                activeAppearance.lettering,
                                                            ).profileControl,
                                                    )
                                                    Text(
                                                        when (profile.kind) {
                                                            ProfileKind.MANAGER -> "Owner · Manager"
                                                            ProfileKind.JUNIOR -> "JUNIOR · $approvedCount approved"
                                                            ProfileKind.STANDARD -> "Standard Player · Isolated saves"
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = mutedInk,
                                                    )
                                                }

                                                if (!stacked) switch()
                                            }
                                            if (stacked) switch()
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Clear, truthful Role Guide explaining only genuinely supported roles (B1)
                    androidx.compose.material3.Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        tonalElevation = 1.dp,
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "How player roles work",
                                style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                "Owner manages the library, original saves, SafeSave, storage and JUNIOR access.",
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "Standard players have separate saves where supported and no manager access.",
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "JUNIOR shows approved cartridges with separate saves. A manager must approve exit.",
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                } else {
                    if (activeJunior == null) {
                        androidx.compose.material3.Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 2.dp,
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Players and JUNIOR Playroom",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                                )
                                if (!managerVerified) {
                                    Text(
                                        "Manager access",
                                        style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        "Verify your device credential to create profiles, edit JUNIOR " +
                                            "approvals, or manage existing players.",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    )
                                    androidx.compose.material3.Button(
                                        onClick = onVerifyManager,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Verify manager credential")
                                    }
                                } else {
                                    androidx.compose.material3.Button(
                                        enabled = !busy && mayAddIdentity,
                                        onClick = {
                                            addingIdentity = true
                                            colourOnly = false
                                            showIdentityJourney = true
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Add player") }
                                }
                            }
                        }
                    }
                    if (activeJunior != null) {
                        androidx.compose.material3.Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 2.dp,
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Junior Playroom allowlist · ${activeJunior.displayName}",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                                )
                                ProfileIdentityArtwork(
                                    CartProfileIdentity.forProfile(activeJunior),
                                    "Editing ${activeJunior.displayName}",
                                    Modifier.size(72.dp),
                                )
                                TextButton(onClick = { selectedJuniorId = null }) { Text("Back to players") }
                                val approved = allowlists[activeJunior.profileId].orEmpty()
                                Text(
                                    "${approved.size} of ${games.size} cartridges approved. " +
                                        "Unapproved titles stay hidden in Playroom.",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                )
                                if (!managerVerified) {
                                    Text(
                                        "Verify your Manager credential above to add or remove approved cartridges.",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    )
                                } else if (games.isEmpty()) {
                                    Text(
                                        "No cartridges are on your shelf yet. Add games in CARTVAULT first, " +
                                            "then approve titles here.",
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    )
                                } else {
                                    androidx.compose.material3.OutlinedTextField(
                                        value = cartridgeSearch,
                                        onValueChange = {
                                            cartridgeSearch = it
                                            visibleCartridgeLimit = 8
                                        },
                                        label = { Text("Search cartridges") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    val systems = remember(games) { games.map { it.systemId }.distinct().sorted() }
                                    if (systems.size > 1) {
                                        androidx.compose.foundation.layout.Row(
                                            modifier =
                                                Modifier.horizontalScroll(
                                                    androidx.compose.foundation.rememberScrollState(),
                                                ),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            androidx.compose.material3.FilterChip(
                                                selected = selectedConsoleFilter == null,
                                                onClick = {
                                                    selectedConsoleFilter = null
                                                    visibleCartridgeLimit = 8
                                                },
                                                label = { Text("All consoles") },
                                            )
                                            systems.forEach { sys ->
                                                val label =
                                                    com.swordfish.lemuroid.app.mobile.shared.compose.ui
                                                        .cartridgeSystemLabel(sys)
                                                androidx.compose.material3.FilterChip(
                                                    selected = selectedConsoleFilter == sys,
                                                    onClick = {
                                                        selectedConsoleFilter =
                                                            if (selectedConsoleFilter == sys) null else sys
                                                        visibleCartridgeLimit = 8
                                                    },
                                                    label = { Text(label) },
                                                )
                                            }
                                        }
                                    }
                                    val query = cartridgeSearch.trim()
                                    val filteredGames =
                                        remember(games, query, selectedConsoleFilter) {
                                            games.filter { game ->
                                                val matchesConsole =
                                                    selectedConsoleFilter == null ||
                                                        game.systemId == selectedConsoleFilter
                                                matchesConsole &&
                                                    (
                                                        query.isEmpty() ||
                                                            game.displayName().contains(query, ignoreCase = true) ||
                                                            game.title.contains(query, ignoreCase = true)
                                                    )
                                            }.sortedBy { it.displayName().lowercase() }
                                        }
                                    androidx.compose.foundation.layout.Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (filteredGames.isNotEmpty()) {
                                            androidx.compose.material3.OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        val updated =
                                                            withContext(Dispatchers.IO) {
                                                                allowlistStore.setApprovedMany(
                                                                    activeJunior.profileId,
                                                                    filteredGames.map { it.cartridgeId },
                                                                    approved = true,
                                                                )
                                                            }
                                                        allowlists = allowlists + (activeJunior.profileId to updated)
                                                        val count = filteredGames.size
                                                        val who = activeJunior.displayName
                                                        statusNotice =
                                                            "Approved $count matching cartridge(s) for $who."
                                                    }
                                                },
                                            ) {
                                                Text("Approve visible (${filteredGames.size})")
                                            }
                                        }
                                        if (approved.isNotEmpty()) {
                                            TextButton(onClick = { confirmClearApprovals = activeJunior }) {
                                                Text("Clear all")
                                            }
                                        }
                                    }
                                    if (filteredGames.isEmpty()) {
                                        Text(
                                            "No cartridges match \"$query\".",
                                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                        )
                                    } else {
                                        val titleStyle = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                                        val consoleStyle = androidx.compose.material3.MaterialTheme.typography.bodySmall
                                        filteredGames.take(visibleCartridgeLimit).forEach { game ->
                                            val isAllowed = game.cartridgeId in approved
                                            val consoleLabel =
                                                com.swordfish.lemuroid.app.mobile.shared.compose.ui
                                                    .cartridgeSystemLabel(game.systemId)
                                            androidx.compose.material3.Card(
                                                onClick = {
                                                    scope.launch {
                                                        val updated =
                                                            withContext(Dispatchers.IO) {
                                                                allowlistStore.setApproved(
                                                                    activeJunior.profileId,
                                                                    game.cartridgeId,
                                                                    !isAllowed,
                                                                )
                                                            }
                                                        allowlists = allowlists + (activeJunior.profileId to updated)
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp),
                                            ) {
                                                androidx.compose.foundation.layout.Row(
                                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                                ) {
                                                    com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront(
                                                        game = game,
                                                        modifier = Modifier.width(48.dp),
                                                        showWordmark = false,
                                                    )
                                                    Column(Modifier.weight(1f)) {
                                                        Text(
                                                            game.displayName(),
                                                            style = titleStyle,
                                                            maxLines = 2,
                                                        )
                                                        Text(consoleLabel, style = consoleStyle)
                                                    }
                                                    androidx.compose.material3.FilterChip(
                                                        selected = isAllowed,
                                                        onClick = {
                                                            scope.launch {
                                                                val updated =
                                                                    withContext(Dispatchers.IO) {
                                                                        allowlistStore.setApproved(
                                                                            activeJunior.profileId,
                                                                            game.cartridgeId,
                                                                            !isAllowed,
                                                                        )
                                                                    }
                                                                val key = activeJunior.profileId
                                                                allowlists = allowlists + (key to updated)
                                                            }
                                                        },
                                                        label = { Text(if (isAllowed) "Approved" else "Approve") },
                                                    )
                                                }
                                            }
                                        }
                                        if (filteredGames.size > visibleCartridgeLimit) {
                                            val remaining = filteredGames.size - visibleCartridgeLimit
                                            TextButton(
                                                onClick = { visibleCartridgeLimit += 12 },
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text("Show more ($remaining remaining)")
                                            }
                                        }
                                    }
                                }
                                androidx.compose.material3.Button(
                                    enabled = !busy,
                                    onClick = {
                                        if (activeProfile?.profileId == activeJunior.profileId) {
                                            onEnterJuniorSession?.invoke()
                                            onOpenPlayroom()
                                        } else {
                                            applySwitch(activeJunior.profileId, openPlayroomOnSuccess = true)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Enter JUNIOR Playroom (${activeJunior.displayName})")
                                }
                            }
                        }
                    }

                    if (activeJunior == null && mayAddIdentity && activeProfiles.isNotEmpty()) {
                        Text(
                            "Manage player identities",
                            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                        )
                        val ownerId = com.swordfish.lemuroid.lib.library.db.entity.PlayerProfile.LEGACY_OWNER_ID
                        activeProfiles.forEach { profile ->
                            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ProfileIdentityArtwork(
                                        CartProfileIdentity.forProfile(profile),
                                        "Identity for ${profile.displayName}",
                                        Modifier.size(72.dp),
                                    )
                                    Text(
                                        profile.displayName +
                                            if (currentState.profiles.count {
                                                    it.displayName.equals(profile.displayName, true)
                                                } > 1
                                            ) {
                                                " · ${profile.profileId.takeLast(6)}"
                                            } else {
                                                ""
                                            },
                                    )
                                    ProfileRoleMarker(profile.kind, profile.profileId == ownerId)
                                    if (profile.profileId == ownerId) {
                                        Text("Protected Owner · cannot be removed")
                                    }
                                    androidx.compose.material3.Button(
                                        enabled = !busy,
                                        onClick = {
                                            managedIdentityId = profile.profileId
                                            addingIdentity = false
                                            colourOnly = false
                                            showIdentityJourney = true
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Edit identity · ${profile.displayName}") }
                                    if (profile.kind == ProfileKind.JUNIOR) {
                                        androidx.compose.material3.Button(enabled = !busy, onClick = {
                                            showAdvancedAdmin = false
                                            selectedJuniorId = profile.profileId
                                        }) { Text("Edit profile · ${profile.displayName}") }
                                    }
                                    if (profile.profileId != ownerId) {
                                        TextButton(
                                            enabled = !busy,
                                            onClick = { removalReviewId = profile.profileId },
                                        ) { Text("Review archive · ${profile.displayName}") }
                                    }
                                }
                            }
                        }
                    }
                    if (activeJunior == null && mayAddIdentity) {
                        currentState.profiles.filter {
                            it.archived && it.profileId != protectedOwner
                        }.forEach {
                                profile ->
                            TextButton(enabled = !busy, onClick = { removalReviewId = profile.profileId }) {
                                Text("Restore player · ${profile.displayName} · ${profile.profileId.takeLast(6)}")
                            }
                        }
                    }
                    if (managerVerified && currentState.profiles.isNotEmpty() && !inJuniorSession) {
                        TextButton(onClick = { showAdvancedAdmin = !showAdvancedAdmin }) {
                            Text(
                                if (showAdvancedAdmin) {
                                    "Hide advanced profile controls ▲"
                                } else {
                                    "Rename or archive profiles ▼"
                                },
                            )
                        }
                        if (showAdvancedAdmin) {
                            ProfileManagerScreen(
                                model = model,
                                onCreateProfile = {
                                        name ->
                                    createProfileWithManagerBaseline(name, ProfileKind.STANDARD)
                                },
                                onSwitchProfile = { profileId -> applySwitch(profileId) },
                                onRenameProfile = { profileId, newName -> apply { core.rename(profileId, newName) } },
                                onArchiveProfile = { profileId -> removalReviewId = profileId },
                                onUnarchiveProfile = { profileId -> removalReviewId = profileId },
                                onSetJunior = { profileId, junior ->
                                    if (junior) apply { core.setJunior(profileId, true) } else clearJunior(profileId)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Stage 3C.03 / Commission 003 (A1 + B2): Dedicated themed JUNIOR Playroom host.
 *
 * - Intercepts Android Back while a JUNIOR profile is active so Back can NEVER escape to Shelf/Settings.
 * - Routes the single Parent / Manager control strictly through fresh Manager authentication.
 * - Enforces default-deny [JuniorAllowlistStore] approvals and disables session-limit timers.
 */
@Composable
internal fun JuniorPlayroomDestination(
    profileHost: Wave3ProfileHost,
    games: List<Game>,
    managerVerified: Boolean,
    onPlay: (Game) -> Unit,
    onOpenManagerSettings: () -> Unit,
    authNotice: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeProfile = profileHost.activeProfile
    val activeKind = activeProfile?.kind ?: ProfileKind.STANDARD
    androidx.activity.compose.BackHandler(enabled = activeKind == ProfileKind.JUNIOR) {
        // Fail closed (A1): Android Back never exits JUNIOR Playroom without Manager authentication.
    }
    val allowlistStore =
        remember(context) {
            com.swordfish.lemuroid.app.shared.profile.JuniorAllowlistStore.open(context)
        }
    var approvedIds by remember(activeProfile?.profileId) { mutableStateOf<Set<String>>(emptySet()) }
    androidx.compose.runtime.LaunchedEffect(allowlistStore, activeProfile?.profileId) {
        val id = activeProfile?.profileId
        approvedIds =
            if (id != null && activeKind == ProfileKind.JUNIOR) {
                withContext(Dispatchers.IO) { allowlistStore.approvedFor(id) }
            } else {
                emptySet()
            }
    }
    val policy =
        remember(approvedIds) {
            JuniorPolicyConfig(approvedContentIds = approvedIds, sessionLimitMinutes = null)
        }
    val playroom =
        remember(policy, managerVerified) {
            JuniorPlayroom(policy) { managerVerified }
        }
    val gamesById = remember(games) { games.associateBy { it.cartridgeId } }
    val titles = remember(games) { games.associate { it.cartridgeId to it.title } }
    val core =
        remember(playroom, titles) {
            JuniorPlayroomScreenCore(playroom, PlayroomTitleLookup { titles[it] })
        }
    val summary = remember(games) { PlayerActivityService(context).load(games) }
    var revision by remember(core) { mutableStateOf(0) }
    val model =
        remember(core, revision, activeKind, games, summary, approvedIds) {
            core.model(
                profileKind = activeKind,
                candidateCartridgeIds = games.map { it.cartridgeId },
                activity =
                    summary.perCartridge.map {
                        PlayroomActivityInput(
                            it.cartridgeId,
                            it.sessions,
                            it.playMillis,
                            it.lastPlayedAt,
                            it.isFavorite,
                        )
                    },
            )
        }

    androidx.compose.foundation.layout.Box(
        modifier = modifier.fillMaxSize(),
    ) {
        JuniorPlayroomScreen(
            model = model,
            onPlay = { cartridgeId ->
                if (cartridgeId in approvedIds) {
                    gamesById[cartridgeId]?.let(onPlay)
                }
            },
            onOpenManagerSettings = onOpenManagerSettings,
            onDismissFirstUseNote = {
                core.dismissFirstUseNote()
                revision++
            },
            playerName = activeProfile?.displayName,
            artworkContent = { cartridgeId ->
                gamesById[cartridgeId]?.let { game ->
                    com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeFront(
                        game = game,
                        modifier = Modifier.width(176.dp),
                    )
                }
            },
            onRequestManagerExit = onOpenManagerSettings,
            consoleLabelLookup = { cartridgeId ->
                gamesById[cartridgeId]?.let { game ->
                    com.swordfish.lemuroid.app.mobile.shared.compose.ui.cartridgeSystemLabel(game.systemId)
                }
            },
            authNotice = authNotice,
            identityContent =
                if (activeKind == ProfileKind.JUNIOR) {
                    {
                        ProfileIdentityArtwork(
                            CartProfileIdentity.forProfile(activeProfile),
                            "My CARTY identity",
                            Modifier.size(56.dp),
                        )
                    }
                } else {
                    null
                },
            identityDetailContent =
                if (activeKind == ProfileKind.JUNIOR) {
                    {
                        val child = requireNotNull(activeProfile)
                        val scope = rememberCoroutineScope()
                        var choice by remember(child) { mutableStateOf<JuniorCartPreset?>(null) }
                        var saving by remember { mutableStateOf(false) }
                        var feedback by remember { mutableStateOf("") }
                        val preview = choice?.let { CartProfileIdentity(it.identity) }
                        Column(Modifier.fillMaxSize()) {
                            IdentityWorkspace(
                                preview ?: CartProfileIdentity.forProfile(child),
                                "My CARTY companion",
                                Modifier.weight(1f),
                            ) {
                                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                    androidx.compose.foundation.layout.Row(
                                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        JuniorCartPreset.entries.forEach { preset ->
                                            QuickPickPresetCard(preset, choice == preset, {
                                                if (!saving) {
                                                    choice = preset
                                                    feedback = ""
                                                }
                                            }, Modifier.width(140.dp))
                                        }
                                    }
                                    Text("Swipe to choose your CARTY, then save.")
                                    if (feedback.isNotBlank()) Text(feedback)
                                }
                            }
                            choice?.let { selected ->
                                androidx.compose.material3.Button(
                                    enabled = !saving,
                                    onClick = {
                                        saving = true
                                        scope.launch {
                                            try {
                                                val lifecycle = ProfileLifecycleManager(policy) { false }
                                                val fence =
                                                    com.swordfish.lemuroid.app.shared.profile.ProfileSessionAdapters
                                                        .idleFence(context)
                                                var saved = false
                                                fence.whileIdle {
                                                    withContext(Dispatchers.IO) { profileHost.reload() }
                                                    val result =
                                                        lifecycle.chooseOwnCarty(
                                                            profileHost.state,
                                                            child,
                                                            selected,
                                                        )
                                                    if (result is ProfileOperation.Applied) {
                                                        saved = profileHost.persistAsync(result.state)
                                                    }
                                                }
                                                feedback = if (saved) "CARTY saved!" else "Close the game and retry."
                                            } finally {
                                                saving = false
                                            }
                                        }
                                    },
                                ) { Text("Save CARTY") }
                            }
                        }
                    }
                } else {
                    null
                },
        )
    }
}

/** SmartVisual uses the same live display preference authority as cartridge setup and pause. */
@Composable
internal fun SmartVisualDestination(
    onSupport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val storedDrafts = remember(context) { GamePresentationProfileStore.open(context).load() }
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            DisplaySettingsScreen(scrollable = false)
            when (storedDrafts) {
                is PresentationProfileLoad.Recovered -> {
                    Text("Earlier presentation choices could not be read. They have been retained.")
                    TextButton(onClick = onSupport) { Text("Get support") }
                }
                is PresentationProfileLoad.Loaded -> {
                    val profiles = storedDrafts.profiles
                    if (
                        profiles.global != PresentationProfileChoices() ||
                        profiles.perSystem.isNotEmpty() || profiles.perGame.isNotEmpty()
                    ) {
                        Text("Earlier presentation profiles are retained separately and have not been applied.")
                        TextButton(onClick = onSupport) { Text("Get support with earlier profiles") }
                    }
                }
            }
        }
    }
}

/** True when a persisted write grant is held for the library folder. */
private fun writeGrantHeld(context: Context): Boolean {
    val preferences = SharedPreferencesHelper.getLegacySharedPreferences(context)
    val key = context.getString(com.swordfish.lemuroid.lib.R.string.pref_key_extenral_folder)
    val folder = preferences.getString(key, null)?.let(Uri::parse) ?: return false
    return context.contentResolver.persistedUriPermissions.any {
        it.uri == folder && it.isWritePermission
    }
}

/**
 * B3-05c host: Cartridge Management for one cartridge.
 *
 * The write-upgrade card's [WriteUpgradeLauncher] binds to PREP-10's
 * StorageFrameworkPickerLauncher write-access mode. That picker is
 * asynchronous, so the launcher returns the grant state held *now*: when a
 * write grant is already persisted it answers true without opening the
 * picker; otherwise it opens the picker and answers false, and the card core
 * is rebuilt from the real persisted-grant state when the activity resumes —
 * the screen never claims write access the provider did not grant.
 *
 * Delete runs the baseline path (library refresh lock, idle game access,
 * [GameDeleter]) with the form's validated plan; cleanup failures land in the
 * screen's cleanup section, whose retry re-attempts the failed record type
 * through the same public APIs [GameDeleter] uses.
 */
@Composable
internal fun CartridgeManagementDestination(
    onCreateModified: (Game) -> Unit,
    authoriseVita: suspend () -> Boolean,
    game: Game,
    database: RetrogradeDatabase,
    saveBinding: CartridgeSaveBinding,
    vaultVisibility: VaultVisibility,
    onDeleted: () -> Unit,
    onBrowseFiles: () -> Unit,
    onLaunchGame: ((Game, Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var grantsRevision by remember { mutableStateOf(0) }
    var importSaveOpen by remember(game.cartridgeId) { mutableStateOf(false) }
    if (importSaveOpen) {
        androidx.activity.compose.BackHandler { importSaveOpen = false }
        androidx.compose.material3.Surface(
            modifier = modifier.fillMaxSize(),
            color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
            contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.fillMaxSize()) {
                TextButton(onClick = { importSaveOpen = false }) {
                    Text("Back to ${game.displayName()}")
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.swordfish.lemuroid.app.mobile.feature.product.LocalSaveCommit provides authoriseVita,
                ) {
                    com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveScreen(
                        games = listOf(game),
                        binding = saveBinding,
                        preselectedGame = game,
                        onLaunchGame = onLaunchGame,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        return
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) grantsRevision++
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val writeHeld = remember(grantsRevision) { writeGrantHeld(context) }
    val cardCore =
        remember(game.cartridgeId, writeHeld) {
            WriteUpgradeCardCore(
                WriteUpgradeLauncher {
                    if (writeGrantHeld(context)) {
                        true
                    } else {
                        StorageFrameworkPickerLauncher.pickFolderForWriteAccess(context)
                        false
                    }
                },
                initialState =
                    if (writeHeld) SafWriteAccessState.WRITE_GRANTED else SafWriteAccessState.READ_ONLY,
            )
        }
    val formCore = remember(game.cartridgeId) { DeletePlanFormCore(game.cartridgeId) }
    var cleanupReport by remember(game.cartridgeId) {
        mutableStateOf(CleanupFailureReport(game.cartridgeId, emptyList()))
    }
    var deleted by remember(game.cartridgeId) { mutableStateOf(false) }
    var busy by remember(game.cartridgeId) { mutableStateOf(false) }
    var failureText by remember(game.cartridgeId) { mutableStateOf<String?>(null) }
    var revision by remember(game.cartridgeId) { mutableStateOf(0) }
    val cardModel = remember(revision, cardCore) { cardCore.model() }
    val formModel = remember(revision, formCore) { formCore.model() }

    Column(modifier.verticalScroll(rememberScrollState())) {
        CartridgeCompanion(game)
        com.swordfish.lemuroid.app.shared.game.vita.VitaLaunchContract.titleId(game.systemId, game.fileUri)?.let { id ->
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                var managing by remember(game.cartridgeId) { mutableStateOf(false) }
                TextButton(onClick = { managing = !managing }) {
                    Text(if (managing) "Close management" else "Manage Game · ${game.displayName()}")
                }
                if (managing) {
                    onLaunchGame?.let { launch ->
                        TextButton(enabled = !busy && !deleted, onClick = { launch(game, false) }) { Text("Launch") }
                    }
                    com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaTitleActions(
                        id,
                        database,
                        authoriseVita,
                        !busy && !deleted,
                        revision,
                    ) { removed ->
                        if (removed) {
                            deleted = true
                            onDeleted()
                        } else {
                            com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
                                .reconcileFromProduct(context, database, true)
                            revision++
                        }
                    }
                    com.swordfish.lemuroid.app.mobile.feature.settings.bios.VitaDataAction(
                        id = id,
                        authorise = authoriseVita,
                        enabled = !busy && !deleted,
                        onInstalled = {
                            com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue
                                .reconcileFromProduct(context, database, false)
                            revision++
                        },
                    )
                }
            }
        }
        failureText?.let { StatusLine(it, StatusKind.ERROR) }
        androidx.compose.material3.Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 2.dp,
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "SafeSave · ${game.displayName()}",
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Import a compatible save file directly into this cartridge with automatic safety backup.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                )
                androidx.compose.material3.Button(
                    onClick = { importSaveOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Import Save for ${game.displayName()}")
                }
            }
        }
        if (com.swordfish.lemuroid.app.mobile.feature.cartvault.patchable(game)) {
            androidx.compose.material3.OutlinedButton(
                onClick = { onCreateModified(game) },
                enabled = !busy && !deleted,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            ) { Text("Create modified cartridge") }
        }
        CartridgeManagementScreen(
            upgradeCard = cardModel,
            deleteForm = formModel,
            cleanup = CleanupFailureSection.model(cleanupReport),
            onOfferUpgrade = {
                cardCore.offer()
                revision++
            },
            onDeclineUpgrade = {
                cardCore.decline()
                revision++
            },
            onAttemptUpgrade = {
                cardCore.attempt()
                revision++
            },
            onProgressHandling = { handling ->
                formCore.setProgressHandling(handling)
                revision++
            },
            onConfirmDelete = {
                if (!busy && !deleted) {
                    busy = true
                    failureText = null
                    scope.launch {
                        var deleteResult: GameDeleteResult? = null
                        val result =
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    LibraryIndexWork.refreshLock.withLock {
                                        check(
                                            GameProcessLock.withIdleAccess(context) {
                                                deleteResult =
                                                    GameDeleter(
                                                        context.applicationContext,
                                                        database,
                                                        saveBinding,
                                                        CustomCoverManager(context.applicationContext),
                                                    ).delete(
                                                        game,
                                                        vaultVisibility,
                                                        deleteProgress = formCore.plan.deleteProgress,
                                                    )
                                            },
                                        ) { "Close the running game first" }
                                    }
                                }
                            }
                        busy = false
                        result.fold(
                            onSuccess = {
                                deleted = true
                                cleanupReport =
                                    CleanupFailureReport.from(
                                        game.cartridgeId,
                                        deleteResult?.cleanupFailures.orEmpty(),
                                    )
                                if (cleanupReport.hasFailures) {
                                    revision++
                                } else {
                                    onDeleted()
                                }
                            },
                            onFailure = { error ->
                                failureText =
                                    error.message ?: "Could not delete the game. Check it before trying again."
                            },
                        )
                    }
                }
            },
            onRetryCleanup = { recordType ->
                scope.launch {
                    val cleaned =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                retryCleanupStep(context, game, recordType, saveBinding, vaultVisibility)
                            }.isSuccess
                        }
                    if (cleaned) {
                        cleanupReport =
                            CleanupFailureReport(
                                game.cartridgeId,
                                cleanupReport.items.filterNot { it.recordType == recordType },
                            )
                        revision++
                    }
                }
            },
        )
        TextButton(onClick = onBrowseFiles) { Text("Browse cartridge files") }
        if (deleted) {
            TextButton(onClick = onDeleted) { Text("Return to Shelf") }
        }
    }
}

/**
 * Re-attempts one failed post-delete cleanup step through its public API —
 * the same steps [GameDeleter]'s cleanup performs (its attempt list is
 * private, so the labels are mirrored here). Unknown labels fail loudly.
 */
private fun retryCleanupStep(
    context: Context,
    game: Game,
    recordType: String,
    saveBinding: CartridgeSaveBinding,
    vaultVisibility: VaultVisibility,
) {
    val cartridgeId = game.cartridgeId
    when (recordType) {
        "Save" -> saveBinding.deleteCartridgeData(cartridgeId)
        "Activity" -> GemActivityStats(context).removeCartridge(cartridgeId)
        "Achievement" -> {
            val root = File(context.noBackupFilesDir, "gem-achievements-v1")
            root
                .listFiles()
                .orEmpty()
                .filter { it.isFile && it.name.endsWith(".properties") }
                .forEach { file ->
                    val player = file.name.removeSuffix(".properties")
                    runCatching {
                        GemAchievementLedger(context, player).removeCartridge(cartridgeId)
                    }
                }
        }
        "Rating" -> GemRatingLocalStore.open(context).removeCartridge(cartridgeId)
        "Corrections" -> GemLocalCorrections(context).clear(game)
        "Cover" -> CustomCoverManager(context).deleteCoversForGames(listOf(game))
        "Visibility" -> vaultVisibility.setHidden(cartridgeId, false)
        else -> throw IllegalArgumentException("Unknown cleanup record type: $recordType")
    }
}
