package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.swordfish.lemuroid.app.gemrating.GemAchievementLedger
import com.swordfish.lemuroid.app.gemrating.GemActivityStats
import com.swordfish.lemuroid.app.gemrating.GemLocalCorrections
import com.swordfish.lemuroid.app.gemrating.GemRatingLocalStore
import com.swordfish.lemuroid.app.gemrating.PlayerActivityService
import com.swordfish.lemuroid.app.mobile.feature.cartmod.VaultVisibility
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
import com.swordfish.lemuroid.app.shared.presentation.PresentationProfileLoad
import com.swordfish.lemuroid.app.shared.presentation.PresentationScope
import com.swordfish.lemuroid.app.shared.presentation.PresentationScopeKind
import com.swordfish.lemuroid.app.shared.presentation.SmartVisualSettingsCore
import com.swordfish.lemuroid.app.shared.presentation.SmartVisualSettingsScreen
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
import com.swordfish.lemuroid.app.shared.saves.BackupLibrary
import com.swordfish.lemuroid.app.shared.saves.BackupLibraryScreen
import com.swordfish.lemuroid.app.shared.saves.BeginRestoreResult
import com.swordfish.lemuroid.app.shared.saves.ImportHistoryScreen
import com.swordfish.lemuroid.app.shared.saves.RestoreConfirmation
import com.swordfish.lemuroid.app.shared.saves.RestoreExecutionResult
import com.swordfish.lemuroid.app.shared.saves.RestoreFlowEvent
import com.swordfish.lemuroid.app.shared.saves.RestoreFlowState
import com.swordfish.lemuroid.app.shared.saves.RestorePlannerScreen
import com.swordfish.lemuroid.app.shared.saves.SafeSaveHostAdapter
import com.swordfish.lemuroid.app.shared.saves.SafeSaveImportService
import com.swordfish.lemuroid.app.shared.saves.SafeSaveLibrarySource
import com.swordfish.lemuroid.app.shared.saves.SafeSavePresentation
import com.swordfish.lemuroid.app.shared.saves.SafeSaveRestoreExecutor
import com.swordfish.lemuroid.app.shared.saves.SafeSaveRestoreSession
import com.swordfish.lemuroid.app.shared.saves.SaveActor
import com.swordfish.lemuroid.app.shared.saves.SaveActorRole
import com.swordfish.lemuroid.app.shared.saves.SaveCandidate
import com.swordfish.lemuroid.app.shared.saves.SaveFormatRegistry
import com.swordfish.lemuroid.app.shared.screen.StatusKind
import com.swordfish.lemuroid.app.shared.screen.StatusLine
import com.swordfish.lemuroid.app.shared.settings.StorageFrameworkPickerLauncher
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.covers.CustomCoverManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.library.pc.PcCartridgeStore
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.lemuroid.lib.saves.CartridgeSaveBinding
import com.swordfish.lemuroid.lib.saves.safesave.RoomSafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveDatabase
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveIndex
import com.swordfish.lemuroid.lib.saves.safesave.SafeSaveStore
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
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

/** Profile id used for CARTVAULT ownership until the player creates a profile. */
private const val DEFAULT_PROFILE_ID = "default-profile"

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

/** B3-05d host: CARTVAULT Console Manager over the persisted [CartVaultManager]. */
@Composable
internal fun CartVaultConsolesDestination(
    profileHost: Wave3ProfileHost,
    onOpenStorageBrowser: () -> Unit,
    onSupport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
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
    val profileId = profileHost.activeProfile?.profileId ?: DEFAULT_PROFILE_ID
    var model by remember(core, profileId) { mutableStateOf(core.model(profileId)) }

    fun persistAndRefresh() {
        store.save(manager)
        model = core.model(profileId)
    }

    Column(modifier) {
        CartVaultConsoleScreen(
            model = model,
            onCreateConsole = { name ->
                val suffix = UUID.randomUUID().toString()
                core.createConsole(
                    profileId,
                    ConsoleIdentity("console-$suffix", "pid-$suffix", name.trim()),
                )
                persistAndRefresh()
            },
            onRenameConsole = { consoleId, newName ->
                core.renameConsole(profileId, consoleId, newName)
                persistAndRefresh()
            },
            onArchiveConsole = { consoleId ->
                core.archiveConsole(profileId, consoleId)
                persistAndRefresh()
            },
            onDismissFirstUseNote = {
                core.dismissFirstUseNote()
                model = core.model(profileId)
            },
            onSupport = onSupport,
        )
        TextButton(onClick = onOpenStorageBrowser) { Text("Browse CARTVAULT storage") }
    }
}

/**
 * B3-05e host: Profile Manager over the shared registry. The credential gate
 * reads the activity's verified state, which is set only through
 * [DeviceParentCredentialVerifier]'s device-credential prompt (MainActivity
 * owns the verifier and the verify action); a fresh process starts
 * unverified, matching ProfileSessionCoordinator's locked-start rule.
 */
@Composable
internal fun ProfileManagerDestination(
    profileHost: Wave3ProfileHost,
    managerVerified: Boolean,
    onVerifyManager: () -> Unit,
    onOpenPlayroom: () -> Unit,
    modifier: Modifier = Modifier,
) {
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

    fun apply(block: () -> Unit) {
        block()
        persistFailed = !profileHost.persist(core.state)
        model = core.model()
    }

    Column(modifier) {
        if (!managerVerified) {
            TextButton(onClick = onVerifyManager) { Text("Verify manager credential") }
        }
        if (persistFailed) {
            StatusLine("Profile changes could not be saved to storage.", StatusKind.ERROR)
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
            onSwitchProfile = { profileId -> apply { core.switch(profileId) } },
            onRenameProfile = { profileId, newName -> apply { core.rename(profileId, newName) } },
            onArchiveProfile = { profileId -> apply { core.archive(profileId) } },
            onUnarchiveProfile = { profileId -> apply { core.unarchive(profileId) } },
            onSetJunior = { profileId, junior -> apply { core.setJunior(profileId, junior) } },
        )
        TextButton(onClick = onOpenPlayroom) { Text("Open Junior Playroom") }
    }
}

/**
 * B3-05f host: JUNIOR Playroom for the registry's active profile. Candidates
 * are the host library's cartridges and activity is the B2-07 summary — the
 * PREP-08 policy inside [JuniorPlayroom] decides what a Junior profile may
 * see; a non-Junior active profile gets the surface's own unavailable state.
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
    val playroom =
        remember(managerVerified) {
            JuniorPlayroom(Wave3JuniorPolicyConfig) { managerVerified }
        }
    val titles = remember(games) { games.associate { it.cartridgeId to it.title } }
    val core =
        remember(playroom, titles) {
            JuniorPlayroomScreenCore(playroom, PlayroomTitleLookup { titles[it] })
        }
    val summary = remember(games) { PlayerActivityService(context).load(games) }
    var revision by remember(core) { mutableStateOf(0) }
    val activeKind = profileHost.activeProfile?.kind ?: ProfileKind.STANDARD
    val model =
        remember(core, revision, activeKind, games, summary) {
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

    Column(modifier) {
        JuniorPlayroomScreen(
            model = model,
            onPlay = { cartridgeId -> games.firstOrNull { it.cartridgeId == cartridgeId }?.let(onPlay) },
            onOpenManagerSettings = onOpenManagerSettings,
            onDismissFirstUseNote = {
                core.dismissFirstUseNote()
                revision++
            },
        )
    }
}

/** B3-05b host: SmartVisual settings over [GamePresentationProfileStore]. */
@Composable
internal fun SmartVisualDestination(
    onSupport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember(context) { GamePresentationProfileStore.open(context) }
    val load = remember(store) { store.load() }
    val core =
        remember(store, load) {
            when (load) {
                is PresentationProfileLoad.Loaded -> SmartVisualSettingsCore(load.profiles, recovered = false)
                is PresentationProfileLoad.Recovered -> SmartVisualSettingsCore(load.profiles, recovered = true)
            }
        }
    var scopeKind by remember { mutableStateOf(PresentationScopeKind.GLOBAL) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember(core) { mutableStateOf(0) }
    val scope = PresentationScope(scopeKind)
    val model = remember(core, revision, scope) { core.model(scope) }

    Column(modifier) {
        SmartVisualSettingsScreen(
            model = model,
            error = error,
            onScopeSelected = { scopeKind = it },
            onChoicesChanged = { choices ->
                core.update(scope, choices)
                revision++
            },
            onSave = {
                error = if (core.save(store::save)) null else "Choices could not be saved."
            },
            onResetToDefaults = {
                core.resetToDefaults()
                error = if (core.save(store::save)) null else "Choices could not be saved."
                revision++
            },
            onSupport = onSupport,
        )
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

    Column(modifier) {
        PcJourneyScreen(
            model = model,
            onAdvance = {
                if (core.advance(cartridgeId)) revision++
            },
        )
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

/**
 * B3-10 production SafeSave host: the composition the B3-03 screens were
 * waiting for. Owns the Room-backed [SafeSaveIndex], the snapshot store, the
 * library adapter and the restore executor over them, plus the import-service
 * factory. No engine save adapter is registered — ENG-02 owns the native
 * commit — so [restoreExecutor] parks every restore truthfully at that seam
 * after its host steps, exactly as B3-03 designed.
 */
internal class Wave3SafeSaveHost(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val database = SafeSaveDatabase.create(appContext)
    val index: SafeSaveIndex = RoomSafeSaveIndex(database.safeSaveDao())
    val store = SafeSaveStore(index, File(appContext.filesDir, "safesave/snapshots"))
    val librarySource: SafeSaveLibrarySource = SafeSaveHostAdapter(index)
    val restoreExecutor = SafeSaveRestoreExecutor(store, index)
    private val directories = DirectoriesManager(appContext)

    /**
     * The import service over this host's index and store. The registry and
     * the two lambdas are per-console host facts — what the destination
     * console's current save hashes to, and how a staged candidate is written
     * for it — so the import UI supplies them when it starts a run; until one
     * does, no import run can start, and nothing here invents them.
     */
    fun importService(
        registry: SaveFormatRegistry,
        existingSaveSha256: () -> String?,
        stageWrite: (SaveCandidate) -> String,
    ): SafeSaveImportService = SafeSaveImportService(index, store, registry, existingSaveSha256, stageWrite)

    /** The actor a save operation runs as: the active profile, its kind mapped to the save role. */
    fun actorFor(profile: ManagedProfile?): SaveActor =
        if (profile == null) {
            SaveActor(DEFAULT_PROFILE_ID, SaveActorRole.STANDARD)
        } else {
            SaveActor(
                profile.profileId,
                when (profile.kind) {
                    ProfileKind.MANAGER -> SaveActorRole.MANAGER
                    ProfileKind.STANDARD -> SaveActorRole.STANDARD
                    ProfileKind.JUNIOR -> SaveActorRole.JUNIOR
                },
            )
        }

    /**
     * The live save root the restore executor's safety capture reads, resolved
     * the way GameLoader resolves it without a profile runtime: the modern
     * PPSSPP engine's saves live under the saves directory's engines folder,
     * every other engine directly under it. With the baseline profile runtime
     * active, saves live in that runtime's own storage, which this host
     * cannot see yet; a capture that finds no savedata group under the root
     * fails truthfully and overwrites nothing.
     */
    fun modernSaveRoot(engineId: String): File {
        val saves = directories.getSavesDirectory()
        return if (engineId == CoreID.PPSSPP_MODERN.coreName) {
            File(saves, "engines/${CoreID.PPSSPP_MODERN.coreName}")
        } else {
            saves
        }
    }
}

/** Pages of the SafeSave library destination. */
private enum class SafeSaveLibraryPage {
    LIBRARY,
    PLANNER,
    HISTORY,
}

/**
 * B3-03/B3-10 host: the SafeSave backup library, restore planner and import
 * history over [Wave3SafeSaveHost]. Selecting a backup begins a restore
 * through the executor — ownership guard first, plan second — and the
 * planner page renders the executor's [RestoreConfirmation] (the incoming
 * save's identity and the target profile) above the planner screen, before
 * its Confirm action. Confirming runs the host steps under the game-process
 * idle lock, so the executor's quiescence assertion is the lock's own
 * guarantee, and parks at the ENG-02 native-commit seam; the library is
 * reloaded afterwards because the safety step registers a real PRE_RESTORE
 * backup. Rollback from the import history is a restore of the import's
 * safety backup through the same executor — never a separate path.
 */
@Composable
internal fun SafeSaveLibraryDestination(
    profileHost: Wave3ProfileHost,
    onBack: () -> Unit,
    onSupport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = remember(context) { Wave3SafeSaveHost(context) }
    var library by remember(host) { mutableStateOf<BackupLibrary?>(null) }
    var loadFailed by remember(host) { mutableStateOf(false) }
    var page by remember(host) { mutableStateOf(SafeSaveLibraryPage.LIBRARY) }
    var session by remember(host) { mutableStateOf<SafeSaveRestoreSession?>(null) }
    var flowState by remember(host) { mutableStateOf<RestoreFlowState>(RestoreFlowState.Idle) }
    var busy by remember(host) { mutableStateOf(false) }
    var notice by remember(host) { mutableStateOf<String?>(null) }
    var noticeKind by remember(host) { mutableStateOf(StatusKind.WARNING) }
    var revision by remember(host) { mutableStateOf(0) }

    LaunchedEffect(host, revision) {
        val loaded =
            withContext(Dispatchers.IO) {
                runCatching { host.librarySource.load() }
            }
        loaded.fold(
            onSuccess = {
                library = it
                loadFailed = false
            },
            onFailure = { loadFailed = true },
        )
    }

    fun beginRestore(backupId: String) {
        val current = library ?: return
        if (busy) return
        busy = true
        notice = null
        scope.launch {
            val actor = host.actorFor(profileHost.activeProfile)
            val result =
                withContext(Dispatchers.IO) {
                    host.restoreExecutor.begin(current, backupId, actor, actor.profileId)
                }
            busy = false
            when (result) {
                is BeginRestoreResult.Started -> {
                    session = result.session
                    flowState = result.session.flow.state
                }
                is BeginRestoreResult.Refused -> {
                    session = null
                    flowState = result.flow.state
                }
            }
            page = SafeSaveLibraryPage.PLANNER
        }
    }

    fun confirmRestore() {
        val current = session ?: return
        if (busy) return
        busy = true
        notice = null
        scope.launch {
            var execution: RestoreExecutionResult? = null
            val ran =
                GameProcessLock.withIdleAccess(context.applicationContext) {
                    execution =
                        withContext(Dispatchers.IO) {
                            host.restoreExecutor.execute(
                                current,
                                host.modernSaveRoot(current.snapshot.engineId),
                                engineQuiesced = true,
                            )
                        }
                }
            busy = false
            if (!ran) {
                notice = "Close the running game first — a restore cannot start while a game is active."
                noticeKind = StatusKind.ERROR
            } else {
                when (val result = execution) {
                    is RestoreExecutionResult.ParkedAtNativeCommit -> {
                        notice = result.missingCapability
                        noticeKind = StatusKind.WARNING
                    }
                    is RestoreExecutionResult.HostStepFailed -> {
                        notice =
                            "Restore stopped at ${SafeSavePresentation.stepLabel(result.step)}: ${result.reason}"
                        noticeKind = StatusKind.ERROR
                    }
                    else -> Unit
                }
            }
            flowState = current.flow.state
            revision++
        }
    }

    fun cancelRestore() {
        session?.flow?.dispatch(RestoreFlowEvent.Cancel)
        session = null
        flowState = RestoreFlowState.Idle
        notice = null
        page = SafeSaveLibraryPage.LIBRARY
        revision++
    }

    Column(modifier) {
        notice?.let { StatusLine(it, noticeKind) }
        when (page) {
            SafeSaveLibraryPage.LIBRARY -> {
                val current = library
                when {
                    current != null -> {
                        BackupLibraryScreen(
                            library = current,
                            onSelectBackup = { backup -> beginRestore(backup.backupId) },
                            onBack = onBack,
                        )
                        TextButton(onClick = { page = SafeSaveLibraryPage.HISTORY }) {
                            Text("Import history")
                        }
                    }
                    loadFailed -> StatusLine("The backup library could not be read.", StatusKind.ERROR)
                    else -> Text("Loading backup library…")
                }
            }
            SafeSaveLibraryPage.PLANNER -> {
                val active = session
                if (active != null && flowState is RestoreFlowState.BackupChosen) {
                    RestoreConfirmationPanel(active.confirmation)
                }
                RestorePlannerScreen(
                    flowState = flowState,
                    onConfirmPlan = { confirmRestore() },
                    onCancel = { cancelRestore() },
                    onSupportRequested = onSupport,
                )
            }
            SafeSaveLibraryPage.HISTORY -> {
                val current = library
                if (current != null) {
                    ImportHistoryScreen(
                        history = current.importHistory(),
                        onRollbackRequested = { entry ->
                            entry.record.safetyBackupId?.let { backupId -> beginRestore(backupId) }
                        },
                        onBack = { page = SafeSaveLibraryPage.LIBRARY },
                    )
                } else {
                    Text("Loading backup library…")
                }
            }
        }
    }
}

/**
 * The B3-10 restore confirmation, rendered before the planner's Confirm
 * action: the incoming save's identity and the target profile. An unrecorded
 * aggregate hash reads "not recorded" — never invented.
 */
@Composable
private fun RestoreConfirmationPanel(confirmation: RestoreConfirmation) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        Text("Incoming save", style = MaterialTheme.typography.titleMedium)
        Text(
            "Backup ${confirmation.backupId} · ${SafeSavePresentation.originLabel(confirmation.origin)} · " +
                SafeSavePresentation.formatSize(confirmation.sizeBytes),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Cartridge ${confirmation.cartridgeId} · captured " +
                SafeSavePresentation.formatTimestamp(confirmation.capturedAt),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "SHA-256 ${confirmation.sha256 ?: "not recorded"}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "Target profile ${confirmation.targetProfileId}",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
