package com.dps.setry.core.designsystem.api

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing tokens from the Figma design system: 4, 8, 16, 20, 24, 32, 40, 48.
 * `space12` is not a Figma token; it remains for pre-v2 screens until they move to v2 layouts.
 */
@Immutable
data class SetrySpacing(
    val space4: Dp = 4.dp,
    val space8: Dp = 8.dp,
    val space12: Dp = 12.dp,
    val space16: Dp = 16.dp,
    val space20: Dp = 20.dp,
    val space24: Dp = 24.dp,
    val space32: Dp = 32.dp,
    val space40: Dp = 40.dp,
    val space48: Dp = 48.dp,
)
