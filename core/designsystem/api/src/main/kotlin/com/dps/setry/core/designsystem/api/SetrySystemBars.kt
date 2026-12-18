package com.dps.setry.core.designsystem.api

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Switches the status bar to light icons while this composable is shown, for screens whose
 * top is a dark or brand surface (Home's green header). Restores the theme's icons on exit.
 */
@Composable
fun SetryLightStatusBarIcons() {
    val view = LocalView.current
    // On exit the icons go back to what the theme needs: dark icons only on the light theme.
    val themeWantsDarkIcons = !SetryTheme.colors.isDark
    if (view.isInEditMode) return
    DisposableEffect(view, themeWantsDarkIcons) {
        val window = view.context.findActivity()?.window ?: return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = false
        onDispose { controller.isAppearanceLightStatusBars = themeWantsDarkIcons }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
