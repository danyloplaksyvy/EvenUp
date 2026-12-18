package com.dps.setry.core.designsystem.api

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalSetryColors = staticCompositionLocalOf { SetryLightColorScheme }
private val LocalSetryTypography = staticCompositionLocalOf { SetryDefaultTypography }
private val LocalSetryShapes = staticCompositionLocalOf { SetryShapes() }
private val LocalSetrySpacing = staticCompositionLocalOf { SetrySpacing() }
private val LocalSetryElevation = staticCompositionLocalOf { SetryElevation() }

@Composable
fun SetryTheme(
    colors: SetryColorScheme = SetryLightColorScheme,
    typography: SetryTypography = SetryDefaultTypography,
    shapes: SetryShapes = SetryShapes(),
    spacing: SetrySpacing = SetrySpacing(),
    elevation: SetryElevation = SetryElevation(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalSetryColors provides colors,
        LocalSetryTypography provides typography,
        LocalSetryShapes provides shapes,
        LocalSetrySpacing provides spacing,
        LocalSetryElevation provides elevation,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(),
            typography = typography.toMaterialTypography(),
            content = content,
        )
    }
}

object SetryTheme {
    val colors: SetryColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalSetryColors.current

    val typography: SetryTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalSetryTypography.current

    val shapes: SetryShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalSetryShapes.current

    val spacing: SetrySpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalSetrySpacing.current

    val elevation: SetryElevation
        @Composable
        @ReadOnlyComposable
        get() = LocalSetryElevation.current
}

private fun SetryColorScheme.toMaterialColorScheme(): ColorScheme {
    val scheme = if (isDark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = actionPrimary,
        onPrimary = textInverse,
        primaryContainer = bgBrandSoft,
        onPrimaryContainer = actionPrimary,
        secondary = textSecondary,
        onSecondary = textInverse,
        secondaryContainer = actionSecondary,
        onSecondaryContainer = textPrimary,
        background = bgCanvas,
        onBackground = textPrimary,
        surface = bgSurface,
        onSurface = textPrimary,
        surfaceVariant = bgSubtle,
        onSurfaceVariant = textSecondary,
        surfaceContainer = bgSurface,
        surfaceContainerLow = bgCanvas,
        surfaceContainerHigh = bgSurface,
        inverseSurface = bgInverse,
        inverseOnSurface = textInverse,
        outline = borderStrong,
        outlineVariant = borderSubtle,
        error = statusDanger,
        errorContainer = statusDangerBg,
        onError = textInverse,
        onErrorContainer = statusDanger,
    )
}
