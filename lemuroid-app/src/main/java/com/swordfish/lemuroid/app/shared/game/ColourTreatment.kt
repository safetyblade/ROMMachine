package com.swordfish.lemuroid.app.shared.game

/** Single-pass, mutually exclusive colour correction. OFF restores the previous image quality. */
enum class ColourTreatment(val mode: Int, val label: String) {
    OFF(-1, "Off"),
    BRIGHTER(9, "Brighter"),
    DIMMER(10, "Dimmer"),
    HIGH_CONTRAST(11, "High contrast"),
    SOFT_CONTRAST(12, "Soft contrast"),
    RICH_COLOUR(13, "Richer colour"),
    LOW_SATURATION(14, "Reduced saturation"),
    LIFT_SHADOWS(15, "Lift shadows (gamma)"),
    DARKEN_SHADOWS(16, "Darken shadows (gamma)"),
    RED_GREEN(17, "Red-green colour distinction"),
    BLUE_YELLOW(18, "Blue-yellow colour distinction"),
    GREYSCALE(19, "Greyscale"),
    ;

    companion object {
        fun fromSaved(value: String?): ColourTreatment = entries.firstOrNull { it.name == value } ?: OFF
    }
}
