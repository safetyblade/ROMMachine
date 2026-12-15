package com.swordfish.lemuroid.app.utils.android

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import dagger.android.support.DaggerApplication

enum class CartdeckProcessRole {
    MAIN,
    GAMEPLAY,
    MAINTENANCE,
    MULTI_MODE_CONSOLE,
}

fun processRoleForName(
    processName: String?,
    packageName: String,
): CartdeckProcessRole {
    if (processName.isNullOrBlank() || processName == packageName) return CartdeckProcessRole.MAIN
    val suffix = processName.removePrefix(packageName)
    return when (suffix) {
        ":citra_maintenance", ":wii_maintenance" -> CartdeckProcessRole.MAINTENANCE
        ":vita", ":ps3" -> CartdeckProcessRole.MULTI_MODE_CONSOLE
        else -> CartdeckProcessRole.GAMEPLAY
    }
}

fun Context.processRole(): CartdeckProcessRole = processRoleForName(retrieveProcessName(this), packageName)

fun Context.isMainProcess(): Boolean {
    return processRole() == CartdeckProcessRole.MAIN
}

private fun retrieveProcessName(context: Context): String? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return DaggerApplication.getProcessName()
    }

    val currentPID = Process.myPid()
    val manager = context.getSystemService(DaggerApplication.ACTIVITY_SERVICE) as ActivityManager
    return manager.runningAppProcesses
        .firstOrNull { it.pid == currentPID }
        ?.processName
}

fun Context.getGLSLVersion(): Int {
    val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return if (activityManager.deviceConfigurationInfo.reqGlEsVersion >= 0x30000) {
        3
    } else {
        2
    }
}
