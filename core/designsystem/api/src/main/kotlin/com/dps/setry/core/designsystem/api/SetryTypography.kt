package com.dps.setry.core.designsystem.api

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Rubik (display) from the bundled variable font, one instance per weight the design uses.
 * Fonts are from Google Fonts under the SIL Open Font License (`assets/licenses/`).
 */
@OptIn(ExperimentalTextApi::class)
val RubikFontFamily: FontFamily = FontFamily(
    listOf(FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(
            resId = R.font.rubik_variable,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
        )
    },
)

/** Lato (body): Regular and Bold, the two weights the design uses. */
val LatoFontFamily: FontFamily = FontFamily(
    Font(R.font.lato_regular, FontWeight.Normal),
    Font(R.font.lato_bold, FontWeight.Bold),
)

/** Font families from the Figma design system: Rubik for display, Lato for body. */
@Immutable
data class SetryFonts(
    val display: FontFamily = RubikFontFamily,
    val body: FontFamily = LatoFontFamily,
)

/**
 * Text styles from the Figma design system (Figma `SP` text styles, `docs/design/figma/tokens.md`).
 *
 * The properties under "Legacy roles" keep pre-v2 screens compiling while they move to the v2
 * names; they resolve to v2 styles.
 */
@Immutable
data class SetryTypography(
    val displayAmount: TextStyle,
    val displayTitle: TextStyle,
    val headingL: TextStyle,
    val headingM: TextStyle,
    val headingS: TextStyle,
    val amountM: TextStyle,
    val bodyL: TextStyle,
    val bodyLStrong: TextStyle,
    val bodyM: TextStyle,
    val bodyMStrong: TextStyle,
    val captionRegular: TextStyle,
    val captionStrong: TextStyle,
    val labelButton: TextStyle,
    val labelButtonS: TextStyle,
    val labelTab: TextStyle,
) {
    // Legacy roles (pre-v2 names).
    val displayLargeTotal: TextStyle get() = displayTitle
    val screenTitle: TextStyle get() = headingL
    val sectionTitle: TextStyle get() = headingS
    val cardTitle: TextStyle get() = bodyMStrong
    val body: TextStyle get() = bodyL
    val bodyStrong: TextStyle get() = bodyLStrong
    val bodySmall: TextStyle get() = bodyM
    val caption: TextStyle get() = captionRegular
    val button: TextStyle get() = labelButton
    val moneyValue: TextStyle get() = headingM
    val receiptItemName: TextStyle get() = bodyMStrong
    val receiptItemMeta: TextStyle get() = captionRegular
}

fun setryTypography(fonts: SetryFonts = SetryFonts()): SetryTypography {
    fun style(
        family: FontFamily,
        weight: FontWeight,
        size: Int,
        lineHeight: Int,
        letterSpacing: TextUnit = 0.sp,
    ) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        letterSpacing = letterSpacing,
    )

    val display = fonts.display
    val body = fonts.body
    return SetryTypography(
        displayAmount = style(display, FontWeight.SemiBold, 64, 68, (-2).sp),
        displayTitle = style(display, FontWeight.Bold, 40, 44, (-1.5).sp),
        headingL = style(display, FontWeight.Bold, 32, 38, (-1).sp),
        headingM = style(display, FontWeight.SemiBold, 24, 30, (-0.5).sp),
        headingS = style(display, FontWeight.SemiBold, 20, 26, (-0.5).sp),
        amountM = style(display, FontWeight.Medium, 17, 24),
        bodyL = style(body, FontWeight.Normal, 17, 24),
        bodyLStrong = style(body, FontWeight.Bold, 17, 24),
        bodyM = style(body, FontWeight.Normal, 15, 22),
        bodyMStrong = style(body, FontWeight.Bold, 15, 22),
        captionRegular = style(body, FontWeight.Normal, 13, 18),
        captionStrong = style(body, FontWeight.Bold, 13, 18),
        labelButton = style(display, FontWeight.Medium, 17, 24),
        labelButtonS = style(display, FontWeight.Medium, 15, 20),
        labelTab = style(body, FontWeight.Bold, 12, 16),
    )
}

val SetryDefaultTypography = setryTypography()

internal fun SetryTypography.toMaterialTypography(): Typography {
    return Typography(
        displayLarge = displayAmount,
        displayMedium = displayTitle,
        headlineLarge = headingL,
        headlineMedium = headingM,
        headlineSmall = headingS,
        titleLarge = headingS,
        titleMedium = bodyLStrong,
        titleSmall = bodyMStrong,
        bodyLarge = bodyL,
        bodyMedium = bodyM,
        bodySmall = captionRegular,
        labelLarge = labelButton,
        labelMedium = labelButtonS,
        labelSmall = labelTab,
    )
}
