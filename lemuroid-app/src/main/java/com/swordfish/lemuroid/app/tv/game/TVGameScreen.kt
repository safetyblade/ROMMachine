package com.swordfish.lemuroid.app.tv.game

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.swordfish.lemuroid.app.mobile.feature.game.manufacturedFrameAccent
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.rememberDisplaySettings
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.rememberGameplayAppearance
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel
import com.swordfish.lemuroid.app.shared.game.DisplaySettingsStore
import com.swordfish.lemuroid.app.shared.game.DualGlass
import com.swordfish.lemuroid.lib.library.SystemID

@Composable
fun TVGameScreen(viewModel: BaseGameScreenViewModel) {
    val localContext = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current

    val display = rememberDisplaySettings(viewModel.cartridgeId)
    val appearance = rememberGameplayAppearance()
    val outline = manufacturedFrameAccent(appearance.tokens, appearance.lighting, appearance.source.highContrast)
    val frame =
        when (display.effective.border(true)) {
            DisplaySettingsStore.Border.STANDARD -> Modifier.border(2.dp, outline)
            DisplaySettingsStore.Border.MINIMAL -> Modifier.border(1.dp, outline)
            DisplaySettingsStore.Border.OFF -> Modifier
        }

    AndroidView(
        modifier =
            Modifier.fillMaxSize().then(frame).onSizeChanged { size ->
                if (viewModel.systemId == SystemID.NDS || viewModel.systemId == SystemID.NINTENDO_3DS) {
                    viewModel.retroGameView.dualGlass.value =
                        DualGlass(
                            size.width > size.height, false, size.width.toFloat(), size.height.toFloat(), true,
                        )
                }
            },
        factory = {
            viewModel.createRetroView(localContext, lifecycle)
        },
    )

    val isLoading =
        viewModel.loadingState
            .collectAsState(true)
            .value

    if (isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
    }
}
