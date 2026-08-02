package com.dps.setry.core.designsystem.api

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

private val LocalSetryColors = staticCompositionLocalOf { SetryLightColorScheme }
private val LocalSetryTypography = staticCompositionLocalOf { SetryDefaultTypography }
private val LocalSetryShapes = staticCompositionLocalOf { SetryShapes() }
private val LocalSetrySpacing = staticCompositionLocalOf { SetrySpacing() }

@Composable
fun SetryTheme(
    colors: SetryColorScheme = SetryLightColorScheme,
    typography: SetryTypography = SetryDefaultTypography,
    shapes: SetryShapes = SetryShapes(),
    spacing: SetrySpacing = SetrySpacing(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalSetryColors provides colors,
        LocalSetryTypography provides typography,
        LocalSetryShapes provides shapes,
        LocalSetrySpacing provides spacing,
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
}

private fun SetryColorScheme.toMaterialColorScheme(): ColorScheme {
    return lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        secondary = textSecondary,
        onSecondary = onPrimary,
        background = background,
        onBackground = textPrimary,
        surface = surfaceElevated,
        onSurface = textPrimary,
        surfaceVariant = surface,
        onSurfaceVariant = textSecondary,
        outline = border,
        error = error,
        errorContainer = errorContainer,
        onError = onPrimary,
        onErrorContainer = error,
    )
}
