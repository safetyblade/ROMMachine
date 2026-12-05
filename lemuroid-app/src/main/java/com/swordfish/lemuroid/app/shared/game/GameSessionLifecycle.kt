package com.swordfish.lemuroid.app.shared.game

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** Observe only the bound gameplay Activity, not menus, settings or the shelf. */
internal class GameSessionLifecycle : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(activity)
            checkpoint.lifecycle(activity.javaClass.name, true)
            GameRetentionService.retain(activity)
        }
    }

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) {
        runCatching { GameSessionCheckpoint(activity).lifecycle(activity.javaClass.name, false) }
    }

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (!activity.isChangingConfigurations) GameRetentionService.release(activity)
    }
}
