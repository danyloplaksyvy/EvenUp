package com.dps.setry.core.designsystem.api

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Color tokens from the Figma SPLIT PAY design system (`docs/design/figma/tokens.md`).
 *
 * Property names mirror the Figma variables in camelCase. The properties under "Legacy roles"
 * keep pre-v2 screens compiling while they move to the v2 names; they resolve to v2 values.
 */
@Immutable
data class SetryColorScheme(
    // Background
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgSubtle: Color,
    val bgBrand: Color,
    val bgBrandSoft: Color,
    val bgInverse: Color,
    // Text
    val textPrimary: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val textInverse: Color,
    val textLink: Color,
    // Action
    val actionPrimary: Color,
    val actionPrimaryPressed: Color,
    val actionSecondary: Color,
    val actionDisabled: Color,
    // Border
    val borderSubtle: Color,
    val borderStrong: Color,
    val borderFocus: Color,
    // Status
    val statusOwed: Color,
    val statusOwedBg: Color,
    val statusOwe: Color,
    val statusOweBg: Color,
    val statusDanger: Color,
    val statusDangerBg: Color,
    val statusPro: Color,
    // Character tints
    val tintBlue: Color,
    val tintPink: Color,
    val tintRed: Color,
    val tintYellow: Color,
    val tintSky: Color,
    val tintOrange: Color,
    val tintGreen: Color,
    val tintPurple: Color,
    // Onboarding stages
    val stageYellow: Color,
    val stageBlue: Color,
    val stagePink: Color,
) {
    /** Character tints in a stable order, for avatar backgrounds picked by index. */
    val characterTints: List<Color>
        get() = listOf(tintGreen, tintBlue, tintPink, tintYellow, tintPurple, tintOrange, tintSky, tintRed)

    // Legacy roles (pre-v2 names).
    val background: Color get() = bgCanvas
    val surface: Color get() = bgSubtle
    val surfaceElevated: Color get() = bgSurface
    val primary: Color get() = actionPrimary
    val onPrimary: Color get() = textInverse
    val textTertiary: Color get() = textDisabled
    val border: Color get() = borderSubtle
    val divider: Color get() = borderSubtle
    val success: Color get() = statusOwed
    val successContainer: Color get() = statusOwedBg
    val error: Color get() = statusDanger
    val errorContainer: Color get() = statusDangerBg
    val warning: Color get() = statusOwe
    val warningContainer: Color get() = statusOweBg
}

val SetryLightColorScheme = SetryColorScheme(
    bgCanvas = Color(0xFFF5F8F6),
    bgSurface = Color(0xFFFFFFFF),
    bgSubtle = Color(0xFFECF1EE),
    bgBrand = Color(0xFF00AA66),
    bgBrandSoft = Color(0xFFE9F9F1),
    bgInverse = Color(0xFF0B2B20),
    textPrimary = Color(0xFF0B2B20),
    textSecondary = Color(0xFF5B6F66),
    textDisabled = Color(0xFF8FA39A),
    textInverse = Color(0xFFFFFFFF),
    textLink = Color(0xFF007A4A),
    actionPrimary = Color(0xFF007A4A),
    actionPrimaryPressed = Color(0xFF00613B),
    actionSecondary = Color(0xFFECF1EE),
    actionDisabled = Color(0xFFECF1EE),
    borderSubtle = Color(0xFFDCE5E0),
    borderStrong = Color(0xFFC3D0C9),
    borderFocus = Color(0xFF007A4A),
    statusOwed = Color(0xFF007A4A),
    statusOwedBg = Color(0xFFE9F9F1),
    statusOwe = Color(0xFFB54A00),
    statusOweBg = Color(0xFFFFF3E6),
    statusDanger = Color(0xFFC42B24),
    statusDangerBg = Color(0xFFFFEDEB),
    statusPro = Color(0xFFFFCB3D),
    tintBlue = Color(0xFFDCEBFF),
    tintPink = Color(0xFFFFE0EF),
    tintRed = Color(0xFFFFDAD7),
    tintYellow = Color(0xFFFFF1C2),
    tintSky = Color(0xFFBBD7FF),
    tintOrange = Color(0xFFFFE4CC),
    tintGreen = Color(0xFFD0F2E0),
    tintPurple = Color(0xFFE9E2FF),
    stageYellow = Color(0xFFFFCB3D),
    stageBlue = Color(0xFF1E9BFF),
    stagePink = Color(0xFFF26BB0),
)
