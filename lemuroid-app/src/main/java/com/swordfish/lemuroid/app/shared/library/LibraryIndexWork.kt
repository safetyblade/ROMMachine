package com.swordfish.lemuroid.app.shared.library

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.NotificationsManager
import com.swordfish.lemuroid.app.shared.setup.SystemExclusionStore
import com.swordfish.lemuroid.app.shared.setup.SystemManagement
import com.swordfish.lemuroid.app.utils.android.createSyncForegroundInfo
import com.swordfish.lemuroid.lib.injection.AndroidWorkerInjection
import com.swordfish.lemuroid.lib.injection.WorkerKey
import com.swordfish.lemuroid.lib.library.LemuroidLibrary
import com.swordfish.lemuroid.lib.library.db.RetrogradeDatabase
import dagger.Binds
import dagger.android.AndroidInjector
import dagger.multibindings.IntoMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

class LibraryIndexWork(context: Context, workerParams: WorkerParameters) :
    CoroutineWorker(context, workerParams) {
    @Inject
    lateinit var lemuroidLibrary: LemuroidLibrary

    @Inject
    lateinit var retrogradeDb: RetrogradeDatabase

    override suspend fun doWork(): Result {
        AndroidWorkerInjection.inject(this)

        val notificationsManager = NotificationsManager(applicationContext)

        val foregroundInfo =
            createSyncForegroundInfo(
                NotificationsManager.LIBRARY_INDEXING_NOTIFICATION_ID,
                notificationsManager.libraryIndexingNotification(),
            )

        setForegroundAsync(foregroundInfo)

        var phase = "recovery"
        val runId = id.toString()
        val started = android.os.SystemClock.elapsedRealtime()
        var processed = 0
        var lastPublish = 0L

        fun publish(next: String) {
            phase = next
            lastPublish = android.os.SystemClock.elapsedRealtime()
            setProgressAsync(
                workDataOf(
                    "phase" to next,
                    "elapsedMillis" to (lastPublish - started),
                    "started" to started,
                    "lastProgress" to lastPublish,
                    "processed" to processed,
                    "runId" to runId,
                ),
            )
        }
        publish(phase)
        return try {
            val summary =
                withContext(Dispatchers.IO) {
                    refreshLock.withLock {
                        val journal = LibraryRefreshJournal(applicationContext)
                        val shelf = ShelfStore(applicationContext)
                        journal.reconcile(
                            retrogradeDb.gameDao().selectShelfGames().first(),
                            shelf,
                            retrogradeDb.retiredCartridgeDao().selectAll(),
                        )
                        if (inputData.getBoolean("recoverOnly", false)) {
                            return@withLock LemuroidLibrary.IndexSummary(0, 0, 0)
                        }
                        publish("journal_prepare")
                        retrogradeDb.repairManagedIdentities(applicationContext)
                        journal.prepare(
                            retrogradeDb.gameDao().selectShelfGames().first(),
                            retrogradeDb.retiredCartridgeDao().selectAll(),
                        )
                        val admission = SystemExclusionStore.open(applicationContext).load()
                        val report =
                            lemuroidLibrary.indexLibraryWithAdmission(
                                automaticImportAllowed = { system ->
                                    // Background indexing does not grant profile access or launch permission.
                                    SystemManagement.admitsAutomaticImport(admission, system, authorised = true)
                                },
                                onProgress = { count ->
                                    processed = count
                                    if (android.os.SystemClock.elapsedRealtime() - lastPublish >= 1_000L) {
                                        publish(phase)
                                    }
                                },
                            ) { if (phase != it) publish(it) }
                        publish("vita_catalogue")
                        com.swordfish.lemuroid.app.shared.game.vita.VitaInstalledCatalogue.reconcile(
                            applicationContext,
                            retrogradeDb,
                            SystemManagement.admitsAutomaticImport(admission, "vita", authorised = true),
                        )
                        publish("shelf_reconciliation")
                        journal.reconcile(
                            retrogradeDb.gameDao().selectShelfGames().first(),
                            shelf,
                            retrogradeDb.retiredCartridgeDao().selectAll(),
                        )
                        report
                    }
                }

            publish("core_scheduling")
            LibraryIndexScheduler.scheduleCoreUpdate(applicationContext)
            Result.success(
                workDataOf(
                    "added" to summary.added,
                    "removed" to summary.removed,
                    "skipped" to summary.skipped,
                    "discProblems" to summary.discProblems,
                    "unrecognizedSevenZip" to summary.unrecognizedSevenZip,
                    "deferredArchives" to summary.deferredArchives,
                    "excludedByPolicy" to summary.excludedByPolicy,
                ),
            )
        } catch (cancelled: CancellationException) {
            // Room may have committed just before cancellation. Replay the identity
            // journal from committed rows, never delete imported files or saves.
            withContext(NonCancellable + Dispatchers.IO) {
                refreshLock.withLock {
                    runCatching {
                        LibraryRefreshJournal(applicationContext).reconcile(
                            retrogradeDb.gameDao().selectShelfGames().first(),
                            ShelfStore(applicationContext),
                            retrogradeDb.retiredCartridgeDao().selectAll(),
                        )
                    }.onFailure { Timber.e(it, "Cancelled refresh requires journal recovery") }
                }
            }
            throw cancelled
        } catch (error: Exception) {
            Timber.e(error, "ROM folder refresh failed during %s; recovery journal retained if pending", phase)
            // Preserve the full exception in private debug logs, but return
            // only a sanitized category/message to the player.
            Result.failure(
                workDataOf(
                    "errorCode" to LibraryRefreshFailure.code(error, phase),
                    "report" to LibraryRefreshFailure.report(runId, phase, error),
                    "error" to LibraryRefreshFailure.userMessage(error, phase),
                ),
            )
        }
    }

    companion object {
        internal val refreshLock = Mutex()
    }

    @dagger.Module(subcomponents = [Subcomponent::class])
    abstract class Module {
        @Binds
        @IntoMap
        @WorkerKey(LibraryIndexWork::class)
        abstract fun bindMyWorkerFactory(builder: Subcomponent.Builder): AndroidInjector.Factory<out ListenableWorker>
    }

    @dagger.Subcomponent
    interface Subcomponent : AndroidInjector<LibraryIndexWork> {
        @dagger.Subcomponent.Builder
        abstract class Builder : AndroidInjector.Builder<LibraryIndexWork>()
    }
}
