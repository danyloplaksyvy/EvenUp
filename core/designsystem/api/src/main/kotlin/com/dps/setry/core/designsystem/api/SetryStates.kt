package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

enum class SetryValidationSeverity {
    Error,
    Warning,
    Success,
}

@Composable
fun SetryValidationMessage(
    message: String,
    modifier: Modifier = Modifier,
    severity: SetryValidationSeverity = SetryValidationSeverity.Error,
) {
    val colors = SetryTheme.colors
    val containerColor: Color
    val contentColor: Color

    when (severity) {
        SetryValidationSeverity.Error -> {
            containerColor = colors.errorContainer
            contentColor = colors.error
        }
        SetryValidationSeverity.Warning -> {
            containerColor = colors.warningContainer
            contentColor = colors.warning
        }
        SetryValidationSeverity.Success -> {
            containerColor = colors.successContainer
            contentColor = colors.success
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SetryTheme.shapes.input,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.18f)),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(SetryTheme.spacing.space12),
            style = SetryTheme.typography.bodySmall,
        )
    }
}

@Composable
fun SetryLoadingState(
    message: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(SetryTheme.spacing.space24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
    ) {
        CircularProgressIndicator(color = SetryTheme.colors.primary)
        Text(
            text = message,
            style = SetryTheme.typography.body,
            color = SetryTheme.colors.textSecondary,
        )
    }
}

@Composable
fun SetryErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    retryText: String? = null,
    onRetryClick: (() -> Unit)? = null,
) {
    SetryStateContent(
        title = title,
        message = message,
        modifier = modifier,
        accentColor = SetryTheme.colors.error,
        icon = Icons.Filled.ErrorOutline,
        actionText = retryText,
        onActionClick = onRetryClick,
    )
}

@Composable
fun SetrySuccessState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    SetryStateContent(
        title = title,
        message = message,
        modifier = modifier,
        accentColor = SetryTheme.colors.success,
        icon = Icons.Filled.CheckCircle,
        actionText = actionText,
        onActionClick = onActionClick,
    )
}

@Composable
private fun SetryStateContent(
    title: String,
    message: String,
    accentColor: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(SetryTheme.spacing.space24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        Surface(
            shape = SetryTheme.shapes.avatar,
            color = accentColor.copy(alpha = 0.12f),
            contentColor = accentColor,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier
                    .padding(12.dp)
                    .size(28.dp),
            )
        }
        Text(
            text = title,
            style = SetryTheme.typography.sectionTitle,
            color = SetryTheme.colors.textPrimary,
        )
        Text(
            text = message,
            style = SetryTheme.typography.body,
            color = SetryTheme.colors.textSecondary,
        )
        if (actionText != null && onActionClick != null) {
            Row(modifier = Modifier.fillMaxWidth()) {
                SetrySecondaryButton(text = actionText, onClick = onActionClick)
            }
        }
    }
}
