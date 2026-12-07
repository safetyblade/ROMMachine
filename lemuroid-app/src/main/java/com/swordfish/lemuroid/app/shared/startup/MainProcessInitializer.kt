package com.swordfish.lemuroid.app.shared.startup

import android.content.Context
import androidx.startup.Initializer
import androidx.work.WorkManagerInitializer
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.app.shared.savesync.SaveSyncWork
import com.swordfish.lemuroid.app.shared.storage.cache.CacheCleanerWork
import timber.log.Timber

class MainProcessInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        Timber.i("Requested initialization of main process tasks")
        val appContext = context.applicationContext
        val schedule = {
            java.util.concurrent.Executors.newSingleThreadExecutor().execute {
                runCatching {
                    SaveSyncWork.enqueueAutoWork(appContext, 0)
                    CacheCleanerWork.enqueueCleanCacheLRU(appContext)
                    LibraryIndexScheduler.scheduleCoreUpdate(appContext)
                }.onFailure { Timber.w(it, "Deferred main process initialization failed") }
            }
        }
        val mainLooper = android.os.Looper.getMainLooper()
        if (mainLooper != null && android.os.Looper.myLooper() == mainLooper) {
            android.os.Looper.myQueue().addIdleHandler {
                schedule()
                false
            }
        } else {
            schedule()
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> {
        return listOf(WorkManagerInitializer::class.java, DebugInitializer::class.java)
    }
}
