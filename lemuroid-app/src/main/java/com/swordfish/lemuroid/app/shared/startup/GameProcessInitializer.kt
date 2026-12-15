package com.swordfish.lemuroid.app.shared.startup

import android.content.Context
import androidx.startup.Initializer
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.app.utils.android.CartdeckProcessRole
import com.swordfish.lemuroid.app.utils.android.processRole
import timber.log.Timber

class GameProcessInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        val role = context.processRole()
        if (role == CartdeckProcessRole.GAMEPLAY) {
            Timber.i("Requested initialization of game process tasks")
            GameProcessLock.acquire(context.applicationContext)
        } else {
            Timber.i("Skipping eager gameplay lock for process role: %s", role)
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> {
        return listOf(DebugInitializer::class.java)
    }
}
