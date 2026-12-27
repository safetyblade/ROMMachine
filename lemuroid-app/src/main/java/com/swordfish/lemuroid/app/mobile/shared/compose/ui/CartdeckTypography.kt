package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.mobile.feature.shelf.TypeArea
import com.swordfish.lemuroid.app.mobile.feature.shelf.WorkshopType

// Adobe Source Sans 3, unmodified static faces under SIL OFL 1.1.
internal val CartdeckFontFamily =
    FontFamily(
        Font(R.font.source_sans_3_regular, FontWeight.Normal),
        Font(R.font.source_sans_3_medium, FontWeight.Medium),
        Font(R.font.source_sans_3_semibold, FontWeight.SemiBold),
        Font(R.font.source_sans_3_bold, FontWeight.Bold),
        Font(R.font.source_sans_3_semibold_italic, FontWeight.SemiBold, FontStyle.Italic),
    )

internal val CartdeckTypography =
    Typography().let { base ->
        val headline = base.headlineLarge.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold)
        base.copy(
            displayLarge = base.displayLarge.copy(fontFamily = CartdeckFontFamily),
            displayMedium = base.displayMedium.copy(fontFamily = CartdeckFontFamily),
            displaySmall = base.displaySmall.copy(fontFamily = CartdeckFontFamily),
            headlineLarge = headline.copy(fontFamily = CartdeckFontFamily, fontSynthesis = FontSynthesis.None),
            headlineMedium = base.headlineMedium.copy(fontFamily = CartdeckFontFamily),
            headlineSmall =
                base.headlineSmall.copy(
                    fontFamily = CartdeckFontFamily,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            titleLarge =
                base.titleLarge.copy(
                    fontFamily = CartdeckFontFamily,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            titleMedium =
                base.titleMedium.copy(
                    fontFamily = CartdeckFontFamily,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            titleSmall = base.titleSmall.copy(fontFamily = CartdeckFontFamily),
            bodyLarge = base.bodyLarge.copy(fontFamily = CartdeckFontFamily, fontSize = 16.sp, lineHeight = 22.sp),
            bodyMedium = base.bodyMedium.copy(fontFamily = CartdeckFontFamily, fontSize = 14.sp, lineHeight = 20.sp),
            bodySmall = base.bodySmall.copy(fontFamily = CartdeckFontFamily, fontSize = 12.sp, lineHeight = 16.sp),
            labelLarge =
                base.labelLarge.copy(
                    fontFamily = CartdeckFontFamily,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
            labelMedium = base.labelMedium.copy(fontFamily = CartdeckFontFamily, fontSize = 13.sp, lineHeight = 18.sp),
            labelSmall = base.labelSmall.copy(fontFamily = CartdeckFontFamily, fontSize = 12.sp, lineHeight = 16.sp),
        )
    }

// Resolve each editable role from the original font, never from a style that
// already inherited another role. The same mapping drives drafts and saved designs.
internal class ProductType(private val settings: WorkshopType) {
    private val original = CartdeckTypography
    private val heading = settings[TypeArea.Headings]
    private val general = settings[TypeArea.Interface]
    val theme get() =
        original.copy(
            displayLarge = heading.style(original.displayLarge),
            displayMedium = heading.style(original.displayMedium),
            displaySmall = heading.style(original.displaySmall),
            headlineLarge = heading.style(original.headlineLarge),
            headlineMedium = heading.style(original.headlineMedium),
            headlineSmall = heading.style(original.headlineSmall),
            titleLarge = heading.style(original.titleLarge),
            titleMedium = heading.style(original.titleMedium),
            titleSmall = heading.style(original.titleSmall),
            bodyLarge = general.style(original.bodyLarge),
            bodyMedium = general.style(original.bodyMedium),
            bodySmall = general.style(original.bodySmall),
            labelLarge = general.style(original.labelLarge),
            labelMedium = general.style(original.labelMedium),
            labelSmall = general.style(original.labelSmall),
        )
    val section get() = settings[TypeArea.Sections].style(original.labelLarge)
    val nameplate get() = settings[TypeArea.Sections].style(original.titleMedium)
    val player get() = settings[TypeArea.Player].style(original.titleLarge)
    val profileControl get() = settings[TypeArea.Player].style(original.labelLarge)
    val badge get() = settings[TypeArea.Labels].style(original.labelSmall.copy(fontWeight = FontWeight.Bold))
    val spine get() = settings[TypeArea.Labels].style(original.labelLarge.copy(fontWeight = FontWeight.SemiBold))
    val face get() = settings[TypeArea.Labels].style(original.labelSmall.copy(fontWeight = FontWeight.SemiBold))

    companion object {
        fun product(
            theme: Typography,
            compact: Boolean,
        ): TextStyle = if (compact) theme.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp) else theme.titleLarge

        fun navigation(theme: Typography) = theme.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp)
    }
}
