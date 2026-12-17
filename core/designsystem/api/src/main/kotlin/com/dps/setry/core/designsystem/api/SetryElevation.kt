package com.dps.setry.core.designsystem.api

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/** One drop-shadow layer from a Figma effect style. */
@Immutable
data class SetryShadowLayer(
    val color: Color,
    val offset: DpOffset,
    val blurRadius: Dp,
)

/** Elevation tokens from the Figma design system (Figma `SP/Elevation` styles), tinted with text-primary. */
@Immutable
data class SetryElevation(
    val card: List<SetryShadowLayer> = listOf(
        SetryShadowLayer(Color(0x0D0B2B20), DpOffset(0.dp, 2.dp), 8.dp),
    ),
    val float: List<SetryShadowLayer> = listOf(
        SetryShadowLayer(Color(0x140B2B20), DpOffset(0.dp, 4.dp), 12.dp),
        SetryShadowLayer(Color(0x1A0B2B20), DpOffset(0.dp, 12.dp), 32.dp),
    ),
    val sheet: List<SetryShadowLayer> = listOf(
        SetryShadowLayer(Color(0x1F0B2B20), DpOffset(0.dp, (-8).dp), 32.dp),
    ),
)
