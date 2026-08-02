package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun SetryPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp),
        enabled = enabled,
        shape = SetryTheme.shapes.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = SetryTheme.colors.primary,
            contentColor = SetryTheme.colors.onPrimary,
            disabledContainerColor = SetryTheme.colors.surface,
            disabledContentColor = SetryTheme.colors.textTertiary,
        ),
        contentPadding = PaddingValues(
            horizontal = SetryTheme.spacing.space20,
            vertical = SetryTheme.spacing.space16,
        ),
    ) {
        Text(text = text, style = SetryTheme.typography.button)
    }
}

@Composable
fun SetrySecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp),
        enabled = enabled,
        shape = SetryTheme.shapes.button,
        border = ButtonDefaults.outlinedButtonBorder(enabled = enabled),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SetryTheme.colors.surfaceElevated,
            contentColor = SetryTheme.colors.textPrimary,
            disabledContainerColor = SetryTheme.colors.surface,
            disabledContentColor = SetryTheme.colors.textTertiary,
        ),
        contentPadding = PaddingValues(
            horizontal = SetryTheme.spacing.space20,
            vertical = SetryTheme.spacing.space16,
        ),
    ) {
        Text(text = text, style = SetryTheme.typography.button)
    }
}

@Composable
fun SetryTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
        enabled = enabled,
        shape = SetryTheme.shapes.button,
        colors = ButtonDefaults.textButtonColors(
            contentColor = SetryTheme.colors.textPrimary,
            disabledContentColor = SetryTheme.colors.textTertiary,
        ),
        contentPadding = PaddingValues(
            horizontal = SetryTheme.spacing.space16,
            vertical = SetryTheme.spacing.space12,
        ),
    ) {
        Text(text = text, style = SetryTheme.typography.button)
    }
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
