package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Radius tokens from the Figma design system: sm 12, md 16, lg 24, xl 32, full. */
@Immutable
data class SetryRadius(
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
)

@Immutable
data class SetryShapes(
    val radius: SetryRadius = SetryRadius(),
    val small: Shape = RoundedCornerShape(radius.sm),
    val medium: Shape = RoundedCornerShape(radius.md),
    val large: Shape = RoundedCornerShape(radius.lg),
    val extraLarge: Shape = RoundedCornerShape(radius.xl),
    val full: Shape = CircleShape,
    // Roles.
    val screenCard: Shape = RoundedCornerShape(radius.lg),
    val input: Shape = RoundedCornerShape(radius.md),
    val button: Shape = CircleShape,
    val bottomSheet: Shape = RoundedCornerShape(topStart = radius.xl, topEnd = radius.xl),
    val avatar: Shape = CircleShape,
    val chip: Shape = CircleShape,
)
