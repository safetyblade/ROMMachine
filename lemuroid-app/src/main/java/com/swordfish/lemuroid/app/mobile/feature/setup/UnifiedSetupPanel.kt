package com.swordfish.lemuroid.app.mobile.feature.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.devicefit.DeviceFitAssessmentStore
import com.swordfish.lemuroid.app.shared.devicefit.DeviceFitHardwareCollector
import com.swordfish.lemuroid.app.shared.devicefit.SetupEntry
import com.swordfish.lemuroid.app.shared.devicefit.UnifiedSetupDraft
import com.swordfish.lemuroid.app.shared.devicefit.UnifiedSetupStore
import com.swordfish.lemuroid.app.shared.devicefit.UnifiedStage

/**
 * DF-03 unified setup shell: Welcome -> Profiles -> DeviceFit -> System Selection ->
 * BIOS/Firmware -> Visual -> Controller -> Game Sources -> Review -> Shelf.
 * The draft auto-saves per step and resumes where it stopped. Review lists the
 * changed keys before anything applies; Cancel discards only uncommitted choices.
 * Canonical stage work (profile picker, BIOS picker, SAF source picker, display
 * and controller settings) stays in its existing screens — this panel records
 * the stage outcome into the draft, exactly like the per-cartridge Quick Setup.
 */
@Composable
fun UnifiedSetupPanel(
    modifier: Modifier = Modifier,
    authorised: Boolean,
    currentRevision: String,
    committed: Map<String, String> = emptyMap(),
    onFinished: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { UnifiedSetupStore(context) }
    var draft by remember {
        mutableStateOf(
            store.loadDraft()
                ?: if (store.isCompleted) {
                    UnifiedSetupDraft.rerun(SetupEntry.CUSTOM, committed, currentRevision)
                } else {
                    UnifiedSetupDraft.firstInstall(SetupEntry.CUSTOM, currentRevision)
                },
        )
    }
    var error by remember { mutableStateOf<String?>(null) }

    fun persist(next: UnifiedSetupDraft) {
        draft = next
        store.saveDraft(next)
    }
    val stage = draft.currentStage
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("CARTDECK Setup", style = MaterialTheme.typography.titleLarge)
        Text(
            "Step ${UnifiedStage.journey.indexOf(stage) + 1} of ${UnifiedStage.journey.size}: " +
                stage.name.replace('_', ' '),
            style = MaterialTheme.typography.titleSmall,
        )
        when (stage) {
            UnifiedStage.WELCOME -> {
                Text("Choose how to set up CARTDECK. Every optional stage can be skipped and resumed later.")
                Button(
                    onClick = { persist(draft.copy(entry = SetupEntry.RECOMMENDED).complete(stage)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Recommended setup") }
                OutlinedButton(
                    onClick = { persist(draft.copy(entry = SetupEntry.CUSTOM).complete(stage)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Custom guided setup") }
                OutlinedButton(
                    onClick = {
                        store.skip(System.currentTimeMillis())
                        onFinished()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Skip setup and play") }
            }
            UnifiedStage.DEVICE_FIT -> {
                val assessments = remember { DeviceFitAssessmentStore(context).load() }
                Text(
                    if (assessments.isEmpty()) {
                        "No assessment yet — run DeviceFit from CARTVAULT, or skip this stage."
                    } else {
                        "${assessments.size} systems assessed. Suitability is advisory and never blocks a game."
                    },
                )
                OutlinedButton(
                    onClick = {
                        val fresh = DeviceFitHardwareCollector.assess(context, "engine-v1", "settings-v1")
                        DeviceFitAssessmentStore(context).save(fresh)
                        persist(draft.complete(stage, mapOf("DEVICE_FIT.done" to "yes")))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Run DeviceFit now") }
            }
            UnifiedStage.REVIEW -> {
                val changed = draft.changedKeys()
                Text(
                    if (changed.isEmpty()) {
                        "No changes to apply. Your existing setup is kept as it is."
                    } else {
                        "Changed settings:\n" + changed.sorted().joinToString("\n")
                    },
                )
                Button(
                    onClick = { persist(draft.complete(stage)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Confirm review") }
            }
            UnifiedStage.SHELF -> {
                Text("Setup is ready to apply. Applying never resets profiles, ROMs, saves or identities.")
                Button(
                    onClick = {
                        val applied = draft.apply(currentRevision, authorised, System.currentTimeMillis())
                        if (applied == null) {
                            error = "Setup could not be applied: it needs your authorisation and current settings."
                        } else {
                            store.finish(applied.first)
                            onFinished()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Apply and go to Shelf") }
            }
            else -> {
                Text(
                    when (stage) {
                        UnifiedStage.PROFILES ->
                            "Use the existing profile picker to choose or create a player. " +
                                "Junior profiles cannot enter unrestricted setup."
                        UnifiedStage.SYSTEM_SELECTION ->
                            "Choose which systems are visible and auto-imported in System Management — " +
                                "the same switches live there permanently."
                        UnifiedStage.BIOS_FIRMWARE ->
                            "Use the existing BIOS screen for firmware. Missing BIOS is shown by " +
                                "DeviceFit as a readiness item, never downloaded automatically."
                        UnifiedStage.VISUAL_PREFERENCES ->
                            "Use Display settings for Original / Enhanced / Recommended presets. " +
                                "Existing custom visuals are never overwritten."
                        UnifiedStage.CONTROLLER_PREFERENCES ->
                            "Use Input Devices and Quick Setup for controllers. " +
                                "Existing custom mappings are preserved."
                        UnifiedStage.GAME_SOURCES ->
                            "Use the existing folder picker to grant a ROM source. " +
                                "No broad scan runs without your consent."
                        else -> ""
                    },
                )
            }
        }
        if (stage != UnifiedStage.WELCOME && stage != UnifiedStage.SHELF) {
            Button(
                onClick = { persist(draft.complete(stage)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Continue") }
        }
        if (stage.skippable) {
            OutlinedButton(
                onClick = { persist(draft.skip(stage)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Skip this stage") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(
            onClick = {
                // Cancel discards only the uncommitted draft; committed settings survive.
                draft = UnifiedSetupDraft.rerun(draft.entry, draft.cancel(), currentRevision)
                store.saveDraft(draft)
                onFinished()
            },
        ) { Text("Cancel setup") }
    }
}
