package com.swordfish.lemuroid.app.shared.game

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** Observe only the bound gameplay Activity, not menus, settings, maintenance or the shelf. */
internal class GameSessionLifecycle : Application.ActivityLifecycleCallbacks {
    private fun isMaintenanceOnly(activity: Activity): Boolean {
        val intent = activity.intent ?: return false
        return intent.getBooleanExtra("cartdeck.vita.discover", false) ||
            intent.hasExtra("cartdeck.vita.operation") ||
            intent.getBooleanExtra("cartdeck.setup", false) ||
            intent.getBooleanExtra("cartdeck.package-only", false) ||
            intent.getBooleanExtra("cartdeck.package-recover", false)
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) {
        if (isMaintenanceOnly(activity)) return
        runCatching {
            val checkpoint = GameSessionCheckpoint(activity)
            checkpoint.lifecycle(activity.javaClass.name, true)
            GameRetentionService.retain(activity)
        }
    }

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) {
        if (isMaintenanceOnly(activity)) return
        runCatching { GameSessionCheckpoint(activity).lifecycle(activity.javaClass.name, false) }
    }

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (isMaintenanceOnly(activity)) return
        if (!activity.isChangingConfigurations) GameRetentionService.release(activity)
    }
}
