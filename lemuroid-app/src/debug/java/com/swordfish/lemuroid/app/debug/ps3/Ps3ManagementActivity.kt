package com.swordfish.lemuroid.app.debug.ps3

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.mobile.feature.console.ConsoleManagementSection
import com.swordfish.lemuroid.app.mobile.feature.product.CartdeckSafeSaveTheme
import com.swordfish.lemuroid.app.mobile.feature.settings.ps3.Ps3Management
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme

class Ps3ManagementActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialEngine = intent.getStringExtra("engine") ?: "armsx3"
        val initialSection =
            if (intent.getBooleanExtra("openSetup", false)) {
                ConsoleManagementSection.SETUP
            } else {
                ConsoleManagementSection.OVERVIEW
            }
        setContent {
            CartridgeLibraryTheme(ShelfStore.readSavedAppearance(this)) {
                CartdeckSafeSaveTheme {
                    Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Ps3Management(
                                initialEngine = initialEngine,
                                initialSection = initialSection,
                                onOpenShelf = ::finish,
                            )
                            OutlinedButton(
                                onClick = ::finish,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Done")
                            }
                        }
                    }
                }
            }
        }
    }
}
