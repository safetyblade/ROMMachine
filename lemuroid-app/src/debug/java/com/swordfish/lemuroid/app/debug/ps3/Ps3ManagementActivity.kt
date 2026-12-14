package com.swordfish.lemuroid.app.debug.ps3

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.GameMenuTheme
import com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsPage

class Ps3ManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GameMenuTheme {
                Surface(Modifier.fillMaxSize()) {
                    LemuroidSettingsPage(Modifier.safeDrawingPadding()) {
                        Ps3Management(intent.getStringExtra("engine") ?: "armsx3")
                        androidx.compose.material3.TextButton(onClick = ::finish) {
                            androidx.compose.material3.Text("Done")
                        }
                    }
                }
            }
        }
    }
}
