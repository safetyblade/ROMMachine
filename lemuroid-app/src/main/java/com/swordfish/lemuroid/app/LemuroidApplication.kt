package com.swordfish.lemuroid.app

import android.annotation.SuppressLint
import android.content.Context
import androidx.startup.AppInitializer
import androidx.work.ListenableWorker
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.google.android.material.color.DynamicColors
import com.swordfish.lemuroid.app.shared.covers.CoverUtils
import com.swordfish.lemuroid.app.shared.startup.DebugInitializer
import com.swordfish.lemuroid.app.shared.startup.GameProcessInitializer
import com.swordfish.lemuroid.app.shared.startup.MainProcessInitializer
import com.swordfish.lemuroid.app.utils.android.CartdeckProcessRole
import com.swordfish.lemuroid.app.utils.android.processRole
import com.swordfish.lemuroid.ext.feature.context.ContextHandler
import com.swordfish.lemuroid.lib.injection.HasWorkerInjector
import dagger.android.AndroidInjector
import dagger.android.DispatchingAndroidInjector
import dagger.android.support.DaggerApplication
import javax.inject.Inject

class LemuroidApplication : DaggerApplication(), HasWorkerInjector, ImageLoaderFactory {
    @Inject
    lateinit var workerInjector: DispatchingAndroidInjector<ListenableWorker>

    @SuppressLint("CheckResult")
    override fun onCreate() {
        super.onCreate()

        val role = processRole()
        val initializeComponent =
            when (role) {
                CartdeckProcessRole.MAIN -> MainProcessInitializer::class.java
                CartdeckProcessRole.GAMEPLAY -> GameProcessInitializer::class.java
                CartdeckProcessRole.MAINTENANCE,
                CartdeckProcessRole.MULTI_MODE_CONSOLE,
                -> DebugInitializer::class.java
            }

        AppInitializer.getInstance(this).initializeComponent(initializeComponent)
        if (role == CartdeckProcessRole.GAMEPLAY || role == CartdeckProcessRole.MULTI_MODE_CONSOLE) {
            registerActivityLifecycleCallbacks(com.swordfish.lemuroid.app.shared.game.GameSessionLifecycle())
        }

        if (role == CartdeckProcessRole.MAIN) {
            com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler.recoverPendingRefresh(this)
        }

        registerActivityLifecycleCallbacks(com.swordfish.lemuroid.app.shared.input.AdaptiveControllers)
        DynamicColors.applyToActivitiesIfAvailable(this)
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Keep the original gameplay WebView profile. SDL and Xenia are separate Android
        // processes and may still be shutting down when the next cartridge is opened.
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            val process = android.app.Application.getProcessName()
            if (process == base.packageName + ":xbox" || process == base.packageName + ":xbox360") {
                android.webkit.WebView.setDataDirectorySuffix(process.substringAfterLast(':'))
            }
        }
        ContextHandler.attachBaseContext(base)
    }

    override fun applicationInjector(): AndroidInjector<out DaggerApplication> {
        return DaggerLemuroidApplicationComponent.builder().create(this)
    }

    override fun workerInjector(): AndroidInjector<ListenableWorker> = workerInjector

    override fun newImageLoader(): ImageLoader {
        return CoverUtils.buildImageLoader(applicationContext)
    }
}
