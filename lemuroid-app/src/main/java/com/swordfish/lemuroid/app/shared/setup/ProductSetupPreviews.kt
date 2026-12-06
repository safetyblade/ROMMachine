package com.swordfish.lemuroid.app.shared.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.swordfish.lemuroid.app.mobile.feature.shelf.CartdeckCuratedDesigns
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfAppearance
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme

/** Representative, explicitly synthetic evidence for previews and host-side screen tests. */
internal object ProductSetupFixtures {
    fun report(now: Long = System.currentTimeMillis()): DeviceFitReport {
        val snapshot =
            DeviceCapabilitySnapshot(
                androidApi = 35,
                architectures = setOf("arm64-v8a"),
                glesVersion = 0x00030002,
                vulkanVersion = 0x00401000,
                processorCount = 8,
                totalMemoryBytes = 8L * 1024 * 1024 * 1024,
            )

        fun fit(
            systemId: String,
            engineId: String,
            ready: Boolean,
        ) = SystemFit(
            systemId = systemId,
            level = FitLevel.RECOMMENDED,
            eligibleEngineIds = listOf(engineId),
            totalEngines = 1,
            reasons = emptyList(),
            readiness = listOf(EngineReadinessEvidence(engineId, "Preview fixture", emptyList(), null, ready)),
        )
        return DeviceFitReport(
            snapshot,
            listOf(
                fit("gb", "gb-fixture", true),
                fit("gba", "gba-fixture", true),
                fit("ps2", "ps2-fixture", true),
                fit("wii", "wii-fixture", false),
            ),
            observedAtMillis = now,
        )
    }
}

@Composable
internal fun ProductSetupWelcomeFixture(
    report: DeviceFitReport,
    onRecommended: () -> Unit = {},
    onCustom: () -> Unit = {},
    onSkip: () -> Unit = {},
    onReassess: () -> Unit = {},
    appearance: ShelfAppearance = CartdeckCuratedDesigns.defaultAppearance(),
) {
    CartridgeLibraryTheme(appearance = appearance) {
        UnifiedSetupPanel(
            draft = SetupDraft(),
            error = null,
            onContinue = {},
            onCancel = onSkip,
            welcome = true,
            onRecommended = onRecommended,
            onCustom = onCustom,
            recommendedAvailable = report.isFresh(System.currentTimeMillis()),
            welcomeContent = { DeviceFitWelcomeContent(report, onReassess) },
            stepContent = {},
        )
    }
}

@Preview(name = "Setup — capability ready", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun SetupReadyPreview() {
    ProductSetupWelcomeFixture(ProductSetupFixtures.report())
}

@Preview(name = "Setup — landscape", widthDp = 640, heightDp = 360, showBackground = true)
@Composable
private fun SetupLandscapePreview() {
    ProductSetupWelcomeFixture(ProductSetupFixtures.report())
}

@Preview(name = "Setup — assessment unavailable", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun SetupUnavailablePreview() {
    ProductSetupWelcomeFixture(ProductSetupFixtures.report().copy(observedAtMillis = null))
}

@Preview(name = "DeviceFit — advisory details", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun DeviceFitPreview() {
    CartridgeLibraryTheme {
        DeviceFitProductSurface(
            report = ProductSetupFixtures.report(),
            choices = emptyMap(),
            onReassess = {},
            onOpenFirmware = {},
            onShare = {},
            onManualChoice = { _, _ -> },
        )
    }
}
