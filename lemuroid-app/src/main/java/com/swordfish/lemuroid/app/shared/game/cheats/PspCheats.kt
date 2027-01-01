package com.swordfish.lemuroid.app.shared.game.cheats

import android.content.Context
import com.swordfish.lemuroid.app.mobile.feature.cartvault.PspDisc
import com.swordfish.lemuroid.app.shared.profile.ProfileKind
import com.swordfish.lemuroid.app.shared.profile.ProfileRuntimeResolver
import com.swordfish.lemuroid.lib.game.GameLoader
import com.swordfish.lemuroid.lib.saves.PspEdition
import com.swordfish.lemuroid.lib.storage.RomFiles
import java.io.File

internal class CheatSession(
    val cartridge: String,
    val player: String,
    val selection: CheatSelection,
    val boot: List<CheatEntry>,
    val enabled: Boolean,
    val blocked: Boolean,
)

internal object PspCheats {
    @Volatile var session: CheatSession? = null
        private set

    /** Runs before variables are submitted, in the same :game process as the menu. */
    fun prepare(
        context: Context,
        data: GameLoader.GameData,
    ): Boolean? {
        session = null
        val game = data.game
        val install = PspEdition.installation(context, game)
        val disc =
            if (install != null) {
                File(install, "psp-receipt").bufferedReader().use {
                    check(it.readLine() == "PSP-1")
                    checkNotNull(it.readLine())
                }
            } else {
                val file =
                    when (val media = data.gameFiles) {
                        is RomFiles.Standard -> media.files.first()
                        is RomFiles.Virtual -> File("/proc/self/fd/" + media.files.first().fd.fd)
                    }
                PspDisc.read(file).id
            }
        require(PspEdition.validCheatId(disc))
        val identity = ProfileRuntimeResolver.activeIdentity(context)
        val projection = CheatProjection(data.savesDirectory.canonicalFile, disc, install != null)
        val source = projection.installed()
        val bytes = source?.readDefinitions()?.removePrefix("\uFEFF")?.takeIf { it.isNotBlank() }
        val key = game.cartridgeId
        if (key.isBlank() || identity.kind == ProfileKind.JUNIOR) {
            projection.project(null)
            return null
        }
        val selection =
            CheatSelection(
                File(context.noBackupFilesDir.canonicalFile, "cheat-choices"),
                identity.profileId,
                key,
                disc,
                installed = bytes,
            )
        val saved = selection.read()
        val blocked =
            install != null &&
                (
                    File(install, "psp-disabled").exists() ||
                        (File(install, "psp-content/PSP/Cheats").isDirectory && !data.editionCheats)
                )
        val items = saved ?: bytes?.let { selection.adapter.parse(it, disc) }.orEmpty()
        val override = saved?.let { !blocked && it.any { entry -> entry.enabled } }
        projection.project(if (saved != null && !blocked) selection.adapter.render(disc, saved) else null)
        val enabled =
            override ?: (
                data.editionCheats ||
                    data.coreVariables.any {
                        it.key == "ppsspp_cheats" && it.value == "enabled"
                    }
            )
        session = CheatSession(key, identity.profileId, selection, items, enabled, blocked)
        return override
    }
}
