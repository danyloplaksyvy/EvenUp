package com.dps.setry.feature.expenseflow.impl.newexpense

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dps.setry.core.designsystem.api.SetryTheme

@Composable
internal fun NewExpenseHero(
    uiState: NewExpenseUiState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
    ) {
        Text(
            text = uiState.title,
            style = SetryTheme.typography.screenTitle,
            color = SetryTheme.colors.textPrimary,
        )
        Text(
            text = uiState.helperText,
            style = SetryTheme.typography.body,
            color = SetryTheme.colors.textSecondary,
        )
    }
}

@Composable
internal fun NewExpenseActionCard(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = SetryTheme.shapes.screenCard,
        color = SetryTheme.colors.surfaceElevated,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(1.dp, SetryTheme.colors.border),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(SetryTheme.spacing.space16),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        color = SetryTheme.colors.surface,
                        shape = SetryTheme.shapes.avatar,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SetryTheme.colors.textPrimary,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
            ) {
                Text(
                    text = title,
                    style = SetryTheme.typography.bodyStrong,
                    color = SetryTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = SetryTheme.colors.textSecondary,
            )
        }
    }
}

internal val ScanReceiptIcon: ImageVector = Icons.AutoMirrored.Filled.ReceiptLong

internal val EnterManuallyIcon: ImageVector = Icons.Filled.EditNote
