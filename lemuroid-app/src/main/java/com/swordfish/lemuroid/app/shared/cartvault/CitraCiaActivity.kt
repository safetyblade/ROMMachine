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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal object CitraCiaNative {
    external fun apply(
        root: String,
        packagePath: String,
        expected: Long,
    ): Boolean
}

class CitraCiaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            android.widget.TextView(this).apply { text = "Installing verified CIA content. Do not close CARTDECK." },
        )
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
                        val library =
                            checkNotNull(CitraCiaInstall.verifiedLibrary(applicationContext)) {
                                "Verified Citra maintenance installer is unavailable in this APK"
                            }
                        val source = requireNotNull(intent.data)
                        val expected = requireNotNull(intent.getStringExtra("cartdeck.cia-title"))
                        val evidence =
                            checkNotNull(
                                NintendoInstallEvidence.inspect(
                                    this@CitraCiaActivity,
                                    source,
                                    NintendoInstallEvidence.Format.CIA,
                                ),
                            )
                        require(evidence.id == expected)
                        System.load(library.absolutePath)
                        val receipt =
                            CitraCiaInstall.install(this@CitraCiaActivity, source, evidence) { root, input, title ->
                                CitraCiaNative.apply(root.absolutePath + "/", input.absolutePath, title)
                            }
                        "Verified CIA content installed: ${receipt.title}. Guest recognition remains unverified."
                    }
                }
            setResult(
                if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Intent().putExtra(
                    "cartdeck.storage-result",
                    result.getOrElse { it.message ?: "CIA installation refused" },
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
