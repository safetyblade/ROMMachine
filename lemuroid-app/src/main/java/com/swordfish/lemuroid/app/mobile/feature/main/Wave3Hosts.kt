package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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

    var state: ProfileRegistryState = store.read() ?: ProfileRegistryState()
        private set

    val activeProfile: ManagedProfile? get() = state.active()

    /** Persists [next] through the registry store; false when the write failed. */
    fun persist(next: ProfileRegistryState): Boolean {
        state = next
        return runCatching { store.write(next) }.isSuccess
    }

    suspend fun persistAsync(next: ProfileRegistryState): Boolean {
        state = next
        return withContext(Dispatchers.IO) { runCatching { store.write(next) }.isSuccess }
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
    val core =
        remember(profileHost, managerVerified) {
            ProfileManagerScreenCore(
                Wave3JuniorPolicyConfig,
                ManagerCredentialGate { managerVerified },
                profileHost.state,
            )
        }
    var model by remember(core) { mutableStateOf(core.model()) }
    var persistFailed by remember(core) { mutableStateOf(false) }
    var switchBlocked by remember(core) { mutableStateOf<String?>(null) }
    var busy by remember(core) { mutableStateOf(false) }
    var allowlists by remember(allowlistStore) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    var selectedJuniorId by remember { mutableStateOf<String?>(null) }

    androidx.compose.runtime.LaunchedEffect(allowlistStore, managerVerified) {
        allowlists = withContext(Dispatchers.IO) { allowlistStore.readAll() }
    }

    fun apply(block: () -> Unit) {
        if (busy) return
        switchBlocked = null
        block()
        val next = core.state
        model = core.model()
        scope.launch {
            persistFailed = !profileHost.persistAsync(next)
        }
    }

    fun applySwitch(profileId: String) {
        if (busy) return
        busy = true
        switchBlocked = null
        scope.launch {
            var nextState: ProfileRegistryState? = null
            val allowed =
                switchFence.whileIdle {
                    core.switch(profileId)
                    nextState = core.state
                }
            if (!allowed || nextState == null) {
                switchBlocked =
                    "Cannot switch profiles while a game is running or a save operation is in progress."
            } else {
                persistFailed = !profileHost.persistAsync(requireNotNull(nextState))
                model = core.model()
            }
            busy = false
        }
    }

    val juniorProfiles = core.state.profiles.filter { it.kind == ProfileKind.JUNIOR && !it.archived }
    val activeJunior =
        juniorProfiles.firstOrNull { it.profileId == selectedJuniorId } ?: juniorProfiles.firstOrNull()

    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxSize(),
        color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (!managerVerified) {
                TextButton(onClick = onVerifyManager) { Text("Verify manager credential") }
            }
            if (persistFailed) {
                StatusLine("Profile changes could not be saved to storage.", StatusKind.ERROR)
            }
            switchBlocked?.let { reason ->
                StatusLine(reason, StatusKind.ERROR)
            }
            ProfileManagerScreen(
                model = model,
                onCreateProfile = { name ->
                    apply {
                        core.create(
                            ManagedProfile(UUID.randomUUID().toString(), name, ProfileKind.STANDARD),
                        )
                    }
                },
                onSwitchProfile = { profileId -> applySwitch(profileId) },
                onRenameProfile = { profileId, newName -> apply { core.rename(profileId, newName) } },
                onArchiveProfile = { profileId -> apply { core.archive(profileId) } },
                onUnarchiveProfile = { profileId -> apply { core.unarchive(profileId) } },
                onSetJunior = { profileId, junior -> apply { core.setJunior(profileId, junior) } },
            )
            if (managerVerified && activeJunior != null && games.isNotEmpty()) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Junior Playroom allowlist · ${activeJunior.displayName}",
                            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                        )
                        if (juniorProfiles.size > 1) {
                            juniorProfiles.forEach { profile ->
                                TextButton(onClick = { selectedJuniorId = profile.profileId }) {
                                    Text(
                                        if (profile.profileId == activeJunior.profileId) {
                                            "✓ ${profile.displayName}"
                                        } else {
                                            profile.displayName
                                        },
                                    )
                                }
                            }
                        }
                        val approved = allowlists[activeJunior.profileId].orEmpty()
                        Text(
                            "${approved.size} of ${games.size} cartridges approved. Unapproved titles stay hidden.",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        )
                        games.take(24).forEach { game ->
                            val isAllowed = game.cartridgeId in approved
                            TextButton(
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
                            ) {
                                Text(
                                    "${if (isAllowed) "✓ Approved" else "+ Approve"} · ${game.displayName()}",
                                )
                            }
                        }
                    }
                }
            }
            TextButton(onClick = onOpenPlayroom) { Text("Open Junior Playroom") }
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
                        games.firstOrNull { it.cartridgeId == cartridgeId }?.let(onPlay)
                    }
                },
                onOpenManagerSettings = onOpenManagerSettings,
                onDismissFirstUseNote = {
                    core.dismissFirstUseNote()
                    revision++
                },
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var grantsRevision by remember { mutableStateOf(0) }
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
