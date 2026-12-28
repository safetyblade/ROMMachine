package com.swordfish.lemuroid.app.mobile.feature.shelf

import androidx.compose.ui.graphics.Color

internal val detailLabels =
    linkedMapOf(
        "hardwareInlay" to "Hardware inlay",
        "brandSurround" to "Badge surround",
        "brandLettering" to "Brand lettering",
        "engravingInk" to "Engraving",
        "patternInk" to "Pattern",
        "screenTrim" to "Screen trim",
        "controlOutline" to "Control outlines",
        "cartDetailInk" to "Cartridge rim and spine",
    )

internal fun ShelfAppearance.authoredDetails(cart: Boolean): Map<String, Long> {
    val design = if (cart) cartridgeStyle?.removeSuffix("-cartridge") else handheldStyle?.removeSuffix("-handheld")
    return Studio06.details[design ?: patternId.removeSuffix("-pattern")].orEmpty()
}

internal fun ShelfAppearance.detailInk(key: String): Color? {
    if (highContrast)return null
    val cart = key == "cartDetailInk"
    val value = custom[padKeys[key] ?: key] ?: authoredDetails(cart)[key] ?: return null
    return Color(value.toInt())
}
