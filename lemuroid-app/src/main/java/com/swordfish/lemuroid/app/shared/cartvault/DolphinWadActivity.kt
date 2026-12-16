package com.swordfish.lemuroid.app.shared.cartvault

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import com.swordfish.lemuroid.app.mobile.feature.product.LegacySafeSaveAccess
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.core.assetsmanager.DolphinAssetsProvisioner
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal object DolphinWadNative {
    external fun apply(
        user: String,
        sys: String,
        wad: String,
        title: Long,
        remove: Boolean,
    ): Boolean
}

/** Dedicated one-shot process; does not load or launch a guest. */
class DolphinWadActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(android.widget.TextView(this).apply { text = "Wii channel maintenance. Do not close CARTDECK." })
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            },
        )
        lifecycleScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        GameProcessLock.acquireExclusive(applicationContext)
                        LegacySafeSaveAccess.requireOwner(applicationContext)
                        val store = WiiChannelStore(applicationContext)
                        if (intent.getBooleanExtra("cartdeck.wad-recover", false)) {
                            store.recover()
                            return@runCatching "Wii channel recovery completed"
                        }
                        val core = File(applicationInfo.nativeLibraryDir, "libdolphin_modern_libretro_android.so")
                        require(core.isFile)
                        val system =
                            File(DirectoriesManager(this@DolphinWadActivity).getSystemDirectory(), "native/wii")
                        val sys =
                            File(
                                DolphinAssetsProvisioner.install(this@DolphinWadActivity, system, core),
                                "dolphin-emu/Sys",
                            )
                        require(sys.isDirectory)
                        System.load(core.absolutePath)
                        val native: (File, File, Long, Boolean) -> Boolean = { user, wad, title, remove ->
                            DolphinWadNative.apply(user.absolutePath, sys.absolutePath, wad.absolutePath, title, remove)
                        }
                        val source = intent.data
                        val title = requireNotNull(intent.getStringExtra("cartdeck.wad-title"))
                        if (source != null) {
                            val evidence =
                                checkNotNull(
                                    NintendoInstallEvidence.inspect(
                                        this@DolphinWadActivity,
                                        source,
                                        NintendoInstallEvidence.Format.WAD,
                                    ),
                                )
                            require(evidence.id == title)
                            store.import(this@DolphinWadActivity, source, evidence, native)
                        } else {
                            store.setInstalled(title, intent.getBooleanExtra("cartdeck.wad-restore", false), native)
                        }
                        "Native Wii channel operation completed. Guest recognition remains unverified."
                    }
                }
            setResult(
                if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Intent().putExtra(
                    "cartdeck.storage-result",
                    result.getOrElse { it.message ?: "Wii operation refused" },
                ),
            )
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }
}
