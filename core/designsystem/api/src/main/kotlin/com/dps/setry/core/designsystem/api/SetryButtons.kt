package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Full-width page action. Delegates to the v2 [SetryButton] (Primary, L). */
@Composable
fun SetryPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SetryButton(
        text = text,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        style = SetryButtonStyle.Primary,
        enabled = enabled,
    )
}

/** Full-width secondary action. Delegates to the v2 [SetryButton] (Secondary, L). */
@Composable
fun SetrySecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SetryButton(
        text = text,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        style = SetryButtonStyle.Secondary,
        enabled = enabled,
    )
}

/** Low-emphasis action. Delegates to the v2 [SetryButton] (Text, M). */
@Composable
fun SetryTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SetryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        style = SetryButtonStyle.Text,
        size = SetryButtonSize.M,
        enabled = enabled,
    )
}

@Composable
fun SetryIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(44.dp)
            .semantics { this.contentDescription = contentDescription },
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = SetryTheme.colors.textPrimary,
            disabledContentColor = SetryTheme.colors.textTertiary,
        ),
        content = content,
    )
}
