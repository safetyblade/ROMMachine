package com.swordfish.lemuroid.app.shared.game

import com.swordfish.lemuroid.lib.library.SystemID

/** One recorded disc timing failure, with the disc speed profile the title needs to run correctly. */
data class DiscTimingRegressionCase(
    val title: String,
    val system: SystemID,
    val symptom: String,
    val requiredProfile: DiscSpeedProfile,
    val sourceNote: String,
)

/**
 * DeckFit regression registry for disc timing. These cases pin the behaviour the disc
 * timing pack exists to protect: if a change makes fast loading the default, or lets it
 * apply without an explicit opt in, both cases fail their required profile.
 */
object DiscTimingDeckFitRegistry {
    const val EPISODE_12_SOURCE_NOTE: String = "The Emulation by CARTDECK Episode 12"

    val cases: List<DiscTimingRegressionCase> =
        listOf(
            DiscTimingRegressionCase(
                title = "Shin Megami Tensei: Digital Devil Saga",
                system = SystemID.PLAYSTATION_2,
                symptom = "Cutscene timing breaks under fast disc speed changes",
                requiredProfile = DiscSpeedProfile.ACCURATE_TIMING,
                sourceNote = EPISODE_12_SOURCE_NOTE,
            ),
            DiscTimingRegressionCase(
                title = "Shadow Man: 2econd Coming",
                system = SystemID.PLAYSTATION_2,
                symptom = "Texture corruption under fast disc speed changes",
                requiredProfile = DiscSpeedProfile.ACCURATE_TIMING,
                sourceNote = EPISODE_12_SOURCE_NOTE,
            ),
        )

    fun caseForTitle(title: String): DiscTimingRegressionCase? = cases.firstOrNull { it.title == title }

    fun casesForSystem(system: SystemID): List<DiscTimingRegressionCase> = cases.filter { it.system == system }
}
