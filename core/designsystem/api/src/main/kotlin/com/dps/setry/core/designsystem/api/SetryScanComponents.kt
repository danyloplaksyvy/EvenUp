package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

// Figma: ui v2 › 13 Scan receipt. Dark camera screen pieces.

/** Yellow corner brackets around the receipt, with an optional reading line across. */
@Composable
fun SetryScanViewfinder(modifier: Modifier = Modifier, showScanLine: Boolean = false) {
    val color = SetryTheme.colors.statusPro
    Canvas(modifier = modifier) {
        val stroke = 6.dp.toPx()
        val w = size.width
        val h = size.height
        val radius = minOf(28.dp.toPx(), minOf(w, h) / 6)
        // Arms stop well short of the middle so the four corners read as separate brackets.
        val arm = minOf(32.dp.toPx(), w / 2 - radius - 16.dp.toPx(), h / 2 - radius - 16.dp.toPx()).coerceAtLeast(0f)
        val style = Stroke(width = stroke, cap = StrokeCap.Round)
        val inset = stroke / 2
        // Each corner: a quarter arc plus two straight arms.
        listOf(
            Offset(inset, inset) to 180f,
            Offset(w - inset - 2 * radius, inset) to 270f,
            Offset(w - inset - 2 * radius, h - inset - 2 * radius) to 0f,
            Offset(inset, h - inset - 2 * radius) to 90f,
        ).forEach { (topLeft, start) ->
            drawArc(color, start, 90f, false, topLeft, Size(2 * radius, 2 * radius), style = style)
        }
        drawLine(color, Offset(inset + radius, inset), Offset(arm + radius, inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(inset, inset + radius), Offset(inset, arm + radius), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset - radius, inset), Offset(w - arm - radius, inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset, inset + radius), Offset(w - inset, arm + radius), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset - radius, h - inset), Offset(w - arm - radius, h - inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(w - inset, h - inset - radius), Offset(w - inset, h - arm - radius), stroke, StrokeCap.Round)
        drawLine(color, Offset(inset + radius, h - inset), Offset(arm + radius, h - inset), stroke, StrokeCap.Round)
        drawLine(color, Offset(inset, h - inset - radius), Offset(inset, h - arm - radius), stroke, StrokeCap.Round)
        if (showScanLine) {
            drawLine(color, Offset(0f, h * 0.55f), Offset(w, h * 0.55f), 4.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Round shutter: white ring around a white disc, 76 dp. */
@Composable
fun SetryShutterButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = SetryTheme.colors
    Box(
        modifier = modifier
            .size(76.dp)
            .clip(CircleShape)
            .border(BorderStroke(4.dp, if (enabled) c.textInverse else c.textDisabled), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(8.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(if (enabled) c.textInverse else c.textDisabled),
        )
    }
}
