package com.swordfish.lemuroid.app.shared.main

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.swordfish.lemuroid.app.shared.game.BaseGameActivity
import com.swordfish.lemuroid.app.shared.game.GameSessionCheckpoint
import com.swordfish.lemuroid.app.shared.game.NativeSessionJournal
import com.swordfish.lemuroid.app.shared.game.PS2RecoveryActivity
import com.swordfish.lemuroid.app.shared.game.SessionExitEvidence
import com.swordfish.lemuroid.app.shared.game.ps2next.Armsx2BiosRecovery
import com.swordfish.lemuroid.app.shared.gamecrash.GameCrashActivity
import com.swordfish.lemuroid.app.shared.savesync.SaveSyncWork
import com.swordfish.lemuroid.app.shared.storage.cache.CacheCleanerWork
import com.swordfish.lemuroid.app.shared.support.SupportReportStore
import com.swordfish.lemuroid.ext.feature.review.ReviewManager
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class GameLaunchTaskHandler(
    private val reviewManager: ReviewManager,
    private val retrogradeDb: RetrogradeDatabase,
) {
    fun handleGameStart(context: Context) {
        cancelBackgroundWork(context)
    }

    suspend fun handleGameFinish(
        enableRatingFlow: Boolean,
        activity: Activity,
        resultCode: Int,
        data: Intent?,
    ) {
        rescheduleBackgroundWork(activity.applicationContext)
        if (data?.getBooleanExtra(PS2RecoveryActivity.RECOVERY_DISPLAYED, false) == true) return
        val (nativeCrash, report, alreadyRecovered) =
            withContext(Dispatchers.IO) {
                val context = activity.applicationContext
                val checkpoint = GameSessionCheckpoint(context)
                val record = checkpoint.read()
                val explicitFailure =
                    resultCode == BaseGameActivity.RESULT_ERROR ||
                        resultCode == BaseGameActivity.RESULT_UNEXPECTED_ERROR
                val disposition = record?.let { checkpoint.disposition(it, explicitFailure) }
                val unresolvedPs3 =
                    resultCode == Activity.RESULT_CANCELED && record != null &&
                        SessionExitEvidence.unresolvedPs3Return(
                            disposition ?: SessionExitEvidence.Disposition.UNRESOLVED,
                            record.getProperty("system"),
                            record.getProperty("stage"),
                            record.getProperty("pid")?.toIntOrNull() ?: 0,
                            record.getProperty("shutdownIntent"),
                            record.getProperty("visibility") == "BACKGROUND",
                            checkpoint.isLive(record),
                        )
                val crash =
                    if (record != null && resultCode != Activity.RESULT_OK &&
                        (explicitFailure || disposition == SessionExitEvidence.Disposition.FAILURE || unresolvedPs3)
                    ) {
                        runCatching {
                            NativeSessionJournal.consumeCrash(
                                context,
                                expectedPid = record.getProperty("pid")?.toIntOrNull(),
                                notBefore = record.getProperty("started")?.toLongOrNull(),
                                expectedSession = record.getProperty("session"),
                                consume = false,
                            )
                        }.getOrNull()
                    } else {
                        null
                    }
                val captured =
                    record?.takeUnless { resultCode == Activity.RESULT_OK }?.let {
                        runCatching {
                            checkpoint.failure(
                                it,
                                listOfNotNull(data?.getStringExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR), crash)
                                    .joinToString("\n").ifBlank { null },
                                restart = false,
                                confirmedFailure = explicitFailure,
                                allowUnresolvedReturn = resultCode == Activity.RESULT_CANCELED,
                            )
                        }.getOrNull()
                    }
                val store = SupportReportStore(context)
                val existing =
                    captured?.let { value ->
                        runCatching { store.list().any { it.id == value.id } }.getOrDefault(false)
                    }
                val persisted = captured != null && (existing == true || runCatching { store.save(captured) }.isSuccess)
                if (record != null &&
                    (
                        persisted || resultCode == Activity.RESULT_OK ||
                            disposition == SessionExitEvidence.Disposition.INTERRUPTION
                    )
                ) {
                    if (persisted && crash != null) {
                        runCatching {
                            NativeSessionJournal.consumeCrash(
                                context,
                                expectedPid = record.getProperty("pid")?.toIntOrNull(),
                                notBefore = record.getProperty("started")?.toLongOrNull(),
                                expectedSession = record.getProperty("session"),
                            )
                        }
                    }
                    runCatching { checkpoint.clear(record.getProperty("session")) }
                }
                Triple(crash.takeUnless { unresolvedPs3 }, captured?.takeUnless { existing == true }, existing == true)
            }
        if (alreadyRecovered) return
        if (report != null) {
            val game =
                data?.getSerializableExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME) as? Game
                    ?: retrogradeDb.gameDao().selectShelfGames().first().firstOrNull {
                        it.cartridgeId == report["cartridgeId"]
                    }
            GameCrashActivity.launchReport(activity, report, Armsx2BiosRecovery.fromResult(activity, data), game)
            return
        }
        if (resultCode == Activity.RESULT_CANCELED && nativeCrash != null) {
            handleUnsuccessfulGameFinish(
                activity,
                "The game stopped unexpectedly.",
                nativeCrash,
            )
            return
        }
        when (resultCode) {
            Activity.RESULT_OK -> handleSuccessfulGameFinish(activity, enableRatingFlow, data)
            BaseGameActivity.RESULT_ERROR ->
                handleUnsuccessfulGameFinish(
                    activity,
                    "The game could not start or stopped unexpectedly.",
                    data?.getStringExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR) ?: nativeCrash,
                    Armsx2BiosRecovery.fromResult(activity, data),
                )
            BaseGameActivity.RESULT_UNEXPECTED_ERROR ->
                handleUnsuccessfulGameFinish(
                    activity,
                    "The game stopped unexpectedly.",
                    data?.getStringExtra(BaseGameActivity.PLAY_GAME_RESULT_ERROR),
                )
        }
    }

    suspend fun recoverInterruptedGame(activity: Activity) {
        if (
            PS2RecoveryActivity.restoreInterruptedLaunch(activity) { id ->
                retrogradeDb.gameDao().selectShelfGames().first().firstOrNull { it.cartridgeId == id }
            }
        ) {
            return
        }
        val report =
            withContext(Dispatchers.IO) {
                val context = activity.applicationContext
                val checkpoint = GameSessionCheckpoint(context)
                runCatching { SupportReportStore(context).list() }
                val record =
                    checkpoint.pending().firstOrNull { candidate ->
                        if (checkpoint.isLive(candidate)) return@firstOrNull false
                        when (checkpoint.disposition(candidate, false)) {
                            SessionExitEvidence.Disposition.INTERRUPTION -> {
                                checkpoint.clear(candidate.getProperty("session"))
                                false
                            }
                            SessionExitEvidence.Disposition.UNRESOLVED -> false
                            SessionExitEvidence.Disposition.FAILURE -> true
                        }
                    } ?: return@withContext null
                runCatching {
                    val tail =
                        NativeSessionJournal.consumeCrash(
                            context,
                            expectedPid = record.getProperty("pid")?.toIntOrNull(),
                            notBefore = record.getProperty("started")?.toLongOrNull(),
                            expectedSession = record.getProperty("session"),
                            consume = false,
                        )
                    val captured =
                        checkpoint.failure(record, tail, restart = true, confirmedFailure = false)
                            ?: return@runCatching null
                    val store = SupportReportStore(context)
                    val existing = store.list().any { it.id == captured.id }
                    if (!existing) store.save(captured)
                    if (tail != null) {
                        runCatching {
                            NativeSessionJournal.consumeCrash(
                                context,
                                expectedPid = record.getProperty("pid")?.toIntOrNull(),
                                notBefore = record.getProperty("started")?.toLongOrNull(),
                                expectedSession = record.getProperty("session"),
                            )
                        }
                    }
                    checkpoint.clear(record.getProperty("session"))
                    captured.takeUnless { existing }
                }.getOrNull()
            } ?: return
        if (!activity.isFinishing && !activity.isDestroyed) {
            val game =
                retrogradeDb.gameDao().selectShelfGames().first().firstOrNull {
                    it.cartridgeId == report["cartridgeId"]
                }
            GameCrashActivity.launchReport(activity, report, cartridge = game)
        }
    }

    private fun cancelBackgroundWork(context: Context) {
        SaveSyncWork.cancelAutoWork(context)
        SaveSyncWork.cancelManualWork(context)
        CacheCleanerWork.cancelCleanCacheLRU(context)
    }

    private fun rescheduleBackgroundWork(context: Context) {
        // Let's slightly delay the sync. Maybe the user wants to play another game.
        SaveSyncWork.enqueueAutoWork(context, 5)
        CacheCleanerWork.enqueueCleanCacheLRU(context)
    }

    private fun handleUnsuccessfulGameFinish(
        activity: Activity,
        message: String,
        messageDetail: String?,
        biosRecovery: Intent? = null,
    ) {
        GameCrashActivity.launch(activity, message, messageDetail, biosRecovery)
    }

    private suspend fun handleSuccessfulGameFinish(
        activity: Activity,
        enableRatingFlow: Boolean,
        data: Intent?,
    ) {
        val duration =
            data?.extras?.getLong(BaseGameActivity.PLAY_GAME_RESULT_SESSION_DURATION)
                ?: 0L
        val game = data?.extras?.getSerializable(BaseGameActivity.PLAY_GAME_RESULT_GAME) as? Game ?: return

        updateGamePlayedTimestamp(game)
        if (enableRatingFlow) {
            displayReviewRequest(activity, duration)
        }
    }

    private suspend fun displayReviewRequest(
        activity: Activity,
        durationMillis: Long,
    ) {
        delay(500)
        reviewManager.launchReviewFlow(activity, durationMillis)
    }

    private suspend fun updateGamePlayedTimestamp(game: Game) {
        retrogradeDb.gameDao().update(game.copy(lastPlayedAt = System.currentTimeMillis()))
    }
}
