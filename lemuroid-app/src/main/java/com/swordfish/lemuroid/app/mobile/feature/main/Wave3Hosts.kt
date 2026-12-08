package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.gemrating.PlayerActivityService
import com.swordfish.lemuroid.app.mobile.feature.cartmod.VaultVisibility
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.DisplaySettingsScreen
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultConsoleScreen
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultConsoleScreenCore
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultManager
import com.swordfish.lemuroid.app.shared.cartvault.CartVaultStateStore
import com.swordfish.lemuroid.app.shared.cartvault.ConsoleIdentity
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.shared.game.pc.PcBundleListing
import com.swordfish.lemuroid.app.shared.game.pc.PcBundleListingProvider
import com.swordfish.lemuroid.app.shared.game.pc.PcJourneyProgressStore
import com.swordfish.lemuroid.app.shared.game.pc.PcJourneyScreen
import com.swordfish.lemuroid.app.shared.game.pc.PcJourneyScreenCore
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
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroom
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroomScreen
import com.swordfish.lemuroid.app.shared.profile.JuniorPlayroomScreenCore
import com.swordfish.lemuroid.app.shared.profile.JuniorPolicyConfig
import com.swordfish.lemuroid.app.shared.profile.ManagedProfile
import com.swordfish.lemuroid.app.shared.profile.ManagerCredentialGate
import com.swordfish.lemuroid.app.shared.profile.PlayroomActivityInput
import com.swordfish.lemuroid.app.shared.profile.PlayroomTitleLookup
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileManagerScreen
import com.swordfish.lemuroid.app.shared.profile.ProfileManagerScreenCore
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryState
import com.swordfish.lemuroid.app.shared.profile.ProfileRegistryStore
import com.swordfish.lemuroid.app.shared.screen.StatusKind
import com.swordfish.lemuroid.app.shared.screen.StatusLine
import com.swordfish.lemuroid.app.shared.settings.StorageFrameworkPickerLauncher
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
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
                    val presentVolumes = nativeVolumes.filter { it.present }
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
                            if (ps3Titles.isNotEmpty()) {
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
                            if (archivedPs3Titles.isNotEmpty()) {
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
@Composable
internal fun ProfileManagerDestination(
    profileHost: Wave3ProfileHost,
    games: List<Game> = emptyList(),
    managerVerified: Boolean,
    onVerifyManager: () -> Unit,
    onOpenPlayroom: () -> Unit,
    onReturnToShelf: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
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
    var selectedJuniorId by remember { mutableStateOf<String?>(null) }
    var newProfileKind by remember { mutableStateOf(ProfileKind.JUNIOR) }
    var cartridgeSearch by remember { mutableStateOf("") }
    var selectedConsoleFilter by remember { mutableStateOf<String?>(null) }
    var visibleCartridgeLimit by remember { mutableStateOf(8) }
    var confirmClearApprovals by remember { mutableStateOf<ManagedProfile?>(null) }
    var showAdvancedAdmin by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(allowlistStore, managerVerified) {
        allowlists = withContext(Dispatchers.IO) { allowlistStore.readAll() }
    }

    fun applyState(next: ProfileRegistryState) {
        scope.launch {
            persistFailed = !profileHost.persistAsync(next)
            stateRevision++
        }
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

    fun createProfileWithManagerBaseline(
        rawName: String,
        kind: ProfileKind,
    ) {
        if (busy) return
        val name = rawName.trim()
        if (name.isBlank()) {
            apply { core.create(ManagedProfile(UUID.randomUUID().toString(), "", kind)) }
            return
        }
        switchBlocked = null
        statusNotice = null
        // Always ensure a canonical Owner (Manager) profile exists before adding a Junior or Standard profile
        // so creating a player profile can never lock the device owner out of SafeSave or Storage Browser.
        val baseline = profileHost.ensureManagerBaseline(core.state)
        val tempCore =
            ProfileManagerScreenCore(
                Wave3JuniorPolicyConfig,
                ManagerCredentialGate { managerVerified },
                baseline,
            )
        val createdId = UUID.randomUUID().toString()
        tempCore.create(ManagedProfile(createdId, name, kind))
        if (tempCore.lastResultText != null) {
            switchBlocked = tempCore.lastResultText
            return
        }
        if (kind == ProfileKind.JUNIOR) {
            selectedJuniorId = createdId
            statusNotice =
                "Created JUNIOR profile \"$name\". Approve cartridges below, then tap Enter JUNIOR Playroom."
        } else {
            statusNotice = "Created profile \"$name\" while preserving Owner (Manager) access."
        }
        applyState(tempCore.state)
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
            var nextState: ProfileRegistryState? = null
            var refusal: String? = null
            val allowed =
                switchFence.whileIdle {
                    core.switch(profileId)
                    refusal = core.lastResultText
                    if (refusal == null) {
                        nextState = core.state
                    }
                }
            if (!allowed) {
                switchBlocked =
                    "Cannot switch profiles while a game is running or a save operation is in progress."
            } else if (refusal != null) {
                switchBlocked = refusal
                model = core.model()
            } else if (nextState != null) {
                persistFailed = !profileHost.persistAsync(requireNotNull(nextState))
                model = core.model()
                stateRevision++
                if (!persistFailed) {
                    if (openPlayroomOnSuccess) {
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
        juniorProfiles.firstOrNull { it.profileId == selectedJuniorId }
            ?: activeProfile?.takeIf { it.kind == ProfileKind.JUNIOR }
            ?: juniorProfiles.firstOrNull()
    val inJuniorSession = activeProfile?.kind == ProfileKind.JUNIOR

    val clearTarget = confirmClearApprovals
    if (clearTarget != null) {
        androidx.compose.material3.AlertDialog(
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

    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // SECTION 1: WHO'S PLAYING (PLAYER SELECTION)
            androidx.compose.material3.Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(18.dp),
                tonalElevation = 3.dp,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Who's playing",
                        style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                    )
                    val activeSummary =
                        when {
                            activeProfile == null -> "Active session: Owner (Manager · full access)"
                            activeProfile.kind == ProfileKind.JUNIOR ->
                                "Active session: ${activeProfile.displayName} (JUNIOR Playroom · restricted)"
                            activeProfile.kind == ProfileKind.MANAGER ->
                                "Active session: ${activeProfile.displayName} (Manager · full access)"
                            else -> "Active session: ${activeProfile.displayName} (Standard player)"
                        }
                    Text(
                        activeSummary,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                    )
                    if (inJuniorSession && !managerVerified) {
                        Text(
                            "JUNIOR mode is active. Verify Manager credentials to switch back to " +
                                "Owner or edit approvals.",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Upgrade safety recovery: if a pre-existing registry has NO Manager profile (e.g. only Junior),
                    // allow authenticated Manager recovery back to Owner without deleting any Junior profile.
                    if (currentState.profiles.isNotEmpty() && !hasManager) {
                        androidx.compose.material3.Card(
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Owner (Manager) profile missing",
                                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    "Restore the Owner (Manager) profile so you can switch out of JUNIOR mode and " +
                                        "manage SafeSave and Storage Browser. Existing profiles stay intact.",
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

                    if (activeProfiles.isEmpty()) {
                        Text(
                            "You are using the default Owner (Manager) profile. Create a JUNIOR profile below to " +
                                "set up a kid-safe Playroom with approved cartridges.",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        activeProfiles.forEach { profile ->
                            val isCurrent = profile.profileId == currentState.activeProfileId
                            val approvedCount = allowlists[profile.profileId]?.size ?: 0
                            androidx.compose.material3.Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    androidx.compose.foundation.layout.Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                profile.displayName,
                                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                            )
                                            val subtitle =
                                                buildString {
                                                    append(
                                                        when (profile.kind) {
                                                            ProfileKind.MANAGER -> "Owner · Manager"
                                                            ProfileKind.JUNIOR -> "JUNIOR · $approvedCount approved"
                                                            ProfileKind.STANDARD -> "Standard player"
                                                        },
                                                    )
                                                    if (isCurrent) append(" · Active now")
                                                }
                                            Text(
                                                subtitle,
                                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                        when {
                                            profile.kind == ProfileKind.JUNIOR -> {
                                                androidx.compose.material3.Button(
                                                    enabled = !busy,
                                                    onClick = {
                                                        if (isCurrent) {
                                                            onOpenPlayroom()
                                                        } else {
                                                            applySwitch(
                                                                profile.profileId,
                                                                openPlayroomOnSuccess = true,
                                                            )
                                                        }
                                                    },
                                                ) {
                                                    Text(if (isCurrent) "Open Playroom" else "Enter JUNIOR")
                                                }
                                            }
                                            !isCurrent -> {
                                                androidx.compose.material3.Button(
                                                    enabled = !busy,
                                                    onClick = {
                                                        if (inJuniorSession && !managerVerified) {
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
                                                        if (inJuniorSession && !managerVerified) {
                                                            "Verify to exit JUNIOR"
                                                        } else if (profile.kind == ProfileKind.MANAGER) {
                                                            "Return to Owner"
                                                        } else {
                                                            "Use profile"
                                                        },
                                                    )
                                                }
                                            }
                                            else -> {
                                                val primaryColor =
                                                    androidx.compose.material3.MaterialTheme.colorScheme.primary
                                                val currentStyle =
                                                    androidx.compose.material3.MaterialTheme.typography.labelMedium
                                                Text(
                                                    "Current",
                                                    style = currentStyle,
                                                    color = primaryColor,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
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

            // SECTION 2: PROFILE ADMINISTRATION & GUIDED JUNIOR SETUP
            androidx.compose.material3.Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                tonalElevation = 2.dp,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Profile administration & JUNIOR setup",
                        style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "1. Verify Manager  →  2. Create a JUNIOR profile  →  " +
                            "3. Approve cartridges  →  4. Enter JUNIOR Playroom",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    )

                    if (!managerVerified) {
                        androidx.compose.material3.Button(
                            onClick = onVerifyManager,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Verify manager credential")
                        }
                    }

                    // Guided Create Profile card (safe role selection + preserves Owner Manager!)
                    var createName by remember { mutableStateOf("") }
                    androidx.compose.material3.OutlinedTextField(
                        value = createName,
                        onValueChange = { createName = it.take(40) },
                        label = { Text("New player name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.FilterChip(
                            selected = newProfileKind == ProfileKind.JUNIOR,
                            onClick = { newProfileKind = ProfileKind.JUNIOR },
                            label = { Text("JUNIOR profile (Playroom)") },
                        )
                        androidx.compose.material3.FilterChip(
                            selected = newProfileKind == ProfileKind.STANDARD,
                            onClick = { newProfileKind = ProfileKind.STANDARD },
                            label = { Text("Standard player") },
                        )
                    }
                    androidx.compose.material3.Button(
                        enabled = !busy && createName.isNotBlank(),
                        onClick = {
                            val name = createName
                            createName = ""
                            createProfileWithManagerBaseline(name, newProfileKind)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (newProfileKind == ProfileKind.JUNIOR) {
                                "Create JUNIOR profile"
                            } else {
                                "Create Standard profile"
                            },
                        )
                    }
                }
            }

            // SECTION 3: SEARCHABLE, CONSOLE-FILTERABLE ARTWORK JUNIOR CARTRIDGE SELECTOR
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
                        if (juniorProfiles.size > 1) {
                            androidx.compose.foundation.layout.Row(
                                modifier =
                                    Modifier.horizontalScroll(
                                        androidx.compose.foundation.rememberScrollState(),
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                juniorProfiles.forEach { profile ->
                                    androidx.compose.material3.FilterChip(
                                        selected = profile.profileId == activeJunior.profileId,
                                        onClick = { selectedJuniorId = profile.profileId },
                                        label = { Text(profile.displayName) },
                                    )
                                }
                            }
                        }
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
                                "No cartridges are on your shelf yet. Add ROMs or PC games in CARTVAULT first, " +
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
                                                selectedConsoleFilter = if (selectedConsoleFilter == sys) null else sys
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
                                        (selectedConsoleFilter == null || game.systemId == selectedConsoleFilter) &&
                                            (
                                                query.isEmpty() ||
                                                    game.displayName().contains(query, ignoreCase = true) ||
                                                    game.title.contains(query, ignoreCase = true)
                                            )
                                    }.sortedBy { it.displayName().lowercase() }
                                }
                            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .padding(10.dp),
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
                                                Text(
                                                    consoleLabel,
                                                    style = consoleStyle,
                                                )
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
                                                        allowlists = allowlists + (activeJunior.profileId to updated)
                                                    }
                                                },
                                                label = { Text(if (isAllowed) "Approved" else "Approve") },
                                            )
                                        }
                                    }
                                }
                                if (filteredGames.size > visibleCartridgeLimit) {
                                    TextButton(
                                        onClick = { visibleCartridgeLimit += 12 },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Show more (${filteredGames.size - visibleCartridgeLimit} remaining)")
                                    }
                                }
                            }
                        }
                        androidx.compose.material3.Button(
                            enabled = !busy,
                            onClick = {
                                if (activeProfile?.profileId == activeJunior.profileId) {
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

            // SECTION 4: ADVANCED PROFILE MANAGEMENT (Rename / Archive / Unarchive / Junior toggle)
            if (currentState.profiles.isNotEmpty()) {
                TextButton(onClick = { showAdvancedAdmin = !showAdvancedAdmin }) {
                    Text(
                        if (showAdvancedAdmin) {
                            "Hide advanced profile controls ▲"
                        } else {
                            "Manage profiles (rename, archive, roles) ▼"
                        },
                    )
                }
                if (showAdvancedAdmin) {
                    ProfileManagerScreen(
                        model = model,
                        onCreateProfile = { name -> createProfileWithManagerBaseline(name, ProfileKind.STANDARD) },
                        onSwitchProfile = { profileId -> applySwitch(profileId) },
                        onRenameProfile = { profileId, newName -> apply { core.rename(profileId, newName) } },
                        onArchiveProfile = { profileId -> apply { core.archive(profileId) } },
                        onUnarchiveProfile = { profileId -> apply { core.unarchive(profileId) } },
                        onSetJunior = { profileId, junior -> apply { core.setJunior(profileId, junior) } },
                    )
                }
            }
        }
    }
}

/**
 * Stage 3C.03 / B3-05f host: JUNIOR Playroom for the registry's active profile.
 * Reads the Manager-controlled per-profile allowlist from [JuniorAllowlistStore]
 * (default-deny when empty) and keeps session-limit enforcement disabled per register.
 */
@Composable
internal fun JuniorPlayroomDestination(
    profileHost: Wave3ProfileHost,
    games: List<Game>,
    managerVerified: Boolean,
    onPlay: (Game) -> Unit,
    onOpenManagerSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeProfile = profileHost.activeProfile
    val activeKind = activeProfile?.kind ?: ProfileKind.STANDARD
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

    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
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
                            modifier = Modifier.width(128.dp),
                        )
                    }
                },
                onRequestManagerExit = onOpenManagerSettings,
            )
        }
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

/** B3-05h host: PC journey over the persisted progress repository. */
@Composable
internal fun PcJourneyDestination(
    cartridgeId: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember(context) { PcJourneyProgressStore.repository(context) }
    val provider =
        remember(context) {
            PcBundleListingProvider { id -> pcBundleListing(context, id) }
        }
    val core = remember(repository, provider) { PcJourneyScreenCore(repository, provider) }
    var revision by remember(core, cartridgeId) { mutableStateOf(0) }
    val model = remember(core, revision, cartridgeId) { core.model(cartridgeId) }

    androidx.compose.material3.Surface(
        modifier = modifier,
        color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(16.dp)) {
            PcJourneyScreen(
                model = model,
                onAdvance = {
                    if (core.advance(cartridgeId)) revision++
                },
            )
        }
    }
}

/**
 * The bundle listing for one managed PC cartridge: the bundle-relative paths
 * actually present in its PcCartridgeStore directory. An unknown cartridge
 * lists nothing, so recorded progress for it reports its files missing
 * instead of being silently reset (the B2-13 resume contract).
 */
private fun pcBundleListing(
    context: Context,
    cartridgeId: String,
): PcBundleListing {
    val entry =
        runCatching {
            PcCartridgeStore(context.filesDir).entries().firstOrNull { it.id.toString() == cartridgeId }
        }.getOrNull() ?: return PcBundleListing(emptySet())
    val directory = entry.content.parentFile ?: return PcBundleListing(emptySet())
    val paths =
        directory
            .walkTopDown()
            .filter { it.isFile }
            .map { it.relativeTo(directory).path.replace(File.separator, "/") }
            .toSet()
    return PcBundleListing(paths)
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
                com.swordfish.lemuroid.app.mobile.feature.product.SafeSaveScreen(
                    games = listOf(game),
                    binding = saveBinding,
                    preselectedGame = game,
                    onLaunchGame = onLaunchGame,
                    modifier = Modifier.weight(1f),
                )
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
