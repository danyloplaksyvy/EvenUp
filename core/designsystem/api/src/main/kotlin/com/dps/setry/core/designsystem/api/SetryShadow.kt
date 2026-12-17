package com.dps.setry.core.designsystem.api

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow

/** Draws the Figma elevation layers (for example [SetryElevation.card]) behind [shape]. */
fun Modifier.setryShadow(layers: List<SetryShadowLayer>, shape: Shape): Modifier =
    layers.fold(this) { modifier, layer ->
        modifier.dropShadow(
            shape = shape,
            shadow = Shadow(
                radius = layer.blurRadius,
                color = layer.color,
                offset = layer.offset,
            ),
        )
    }
