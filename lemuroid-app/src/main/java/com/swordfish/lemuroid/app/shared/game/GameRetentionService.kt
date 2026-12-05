package com.swordfish.lemuroid.app.shared.game

import android.app.Activity
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.swordfish.lemuroid.app.mobile.shared.NotificationsManager

/**
 * A user-visible, non-sticky service in the same private process as the native game.
 * The game Activity still owns pause, input release and saves. This is not a background emulator.
 */
abstract class GameRetentionService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val checkpoint = GameSessionCheckpoint(this).current()
        val target = intent?.getParcelableExtra<Intent>(EXTRA_TARGET)
        val session = intent?.getStringExtra(EXTRA_SESSION)
        if (target == null || checkpoint == null ||
            checkpoint.getProperty("session") != session ||
            checkpoint.getProperty("component") != target.component?.className
        ) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                NotificationsManager.GAME_RUNNING_NOTIFICATION_ID,
                NotificationsManager(applicationContext).gameRunningNotification(target),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        }.onFailure { stopSelf(startId) }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_TARGET = "retention.target"
        private const val EXTRA_SESSION = "retention.session"

        private fun serviceClass(process: String?): Class<out GameRetentionService>? =
            when (process?.substringAfterLast(':')) {
                "xbox" -> XboxRetentionService::class.java
                "xbox360" -> Xbox360RetentionService::class.java
                "ps2next" -> Armsx2RetentionService::class.java
                "wiiulab" -> CemuRetentionService::class.java
                "pc_runtime" -> PcRetentionService::class.java
                "pc_wine" -> WineRetentionService::class.java
                else -> null
            }

        internal fun retain(activity: Activity) {
            val record = GameSessionCheckpoint(activity).current() ?: return
            if (record.getProperty("component") != activity.javaClass.name || activity.isFinishing) return
            val session = record.getProperty("session") ?: return
            val service = serviceClass(record.getProperty("process")) ?: return
            // Start from a visible user-started Activity only, not from recovery or a background receiver.
            runCatching {
                ContextCompat.startForegroundService(
                    activity,
                    Intent(activity, service)
                        .putExtra(EXTRA_TARGET, Intent(activity.intent))
                        .putExtra(EXTRA_SESSION, session),
                )
            }
        }

        internal fun release(activity: Activity) {
            val record = GameSessionCheckpoint(activity).current() ?: return
            if (record.getProperty("component") != activity.javaClass.name) return
            val service = serviceClass(record.getProperty("process")) ?: return
            runCatching { activity.stopService(Intent(activity, service)) }
        }
    }
}

class XboxRetentionService : GameRetentionService()

class Xbox360RetentionService : GameRetentionService()

class Armsx2RetentionService : GameRetentionService()

class CemuRetentionService : GameRetentionService()

class PcRetentionService : GameRetentionService()

class WineRetentionService : GameRetentionService()
