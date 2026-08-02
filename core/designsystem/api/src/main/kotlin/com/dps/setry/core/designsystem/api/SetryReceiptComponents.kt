package com.dps.setry.core.designsystem.api

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Immutable
data class SetryReceiptAssignee(
    val name: String,
    val colorIndex: Int = 0,
    val detail: String? = null,
)

enum class SetryReceiptItemState {
    Unassigned,
    Partial,
    Assigned,
    Shared,
}

@Composable
fun SetryReceiptItemRow(
    itemName: String,
    totalLabel: String,
    modifier: Modifier = Modifier,
    quantityLabel: String? = null,
    unitPriceLabel: String? = null,
    state: SetryReceiptItemState = SetryReceiptItemState.Unassigned,
    assignees: List<SetryReceiptAssignee> = emptyList(),
    onClick: (() -> Unit)? = null,
) {
    val stateMessage = when (state) {
        SetryReceiptItemState.Unassigned -> "Unassigned"
        SetryReceiptItemState.Partial -> "Partially assigned"
        SetryReceiptItemState.Assigned -> null
        SetryReceiptItemState.Shared -> "Shared"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = SetryTheme.spacing.space12),
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            verticalAlignment = Alignment.Top,
        ) {
            if (quantityLabel != null) {
                Text(
                    text = quantityLabel,
                    style = SetryTheme.typography.receiptItemMeta,
                    color = SetryTheme.colors.textSecondary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = itemName,
                    style = SetryTheme.typography.receiptItemName,
                    color = SetryTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (unitPriceLabel != null) {
                    Text(
                        text = unitPriceLabel,
                        style = SetryTheme.typography.receiptItemMeta,
                        color = SetryTheme.colors.textSecondary,
                    )
                }
            }
            Text(
                text = totalLabel,
                style = SetryTheme.typography.moneyValue,
                color = SetryTheme.colors.textPrimary,
            )
        }

        if (assignees.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
                verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            ) {
                assignees.forEach { assignee ->
                    SetryAssignmentChip(assignee = assignee)
                }
            }
        } else if (stateMessage != null) {
            SetryReceiptStatePill(
                text = stateMessage,
                state = state,
            )
        }
    }
}

@Composable
private fun SetryAssignmentChip(
    assignee: SetryReceiptAssignee,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = SetryTheme.shapes.chip,
        color = SetryTheme.colors.surfaceElevated,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(1.dp, SetryTheme.colors.border),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SetryTheme.spacing.space8,
                vertical = SetryTheme.spacing.space4,
            ),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetryParticipantAvatar(
                name = assignee.name,
                colorIndex = assignee.colorIndex,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = assignee.detail ?: assignee.name,
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SetryReceiptStatePill(
    text: String,
    state: SetryReceiptItemState,
    modifier: Modifier = Modifier,
) {
    val colors = SetryTheme.colors
    val contentColor = when (state) {
        SetryReceiptItemState.Partial -> colors.warning
        SetryReceiptItemState.Unassigned -> colors.textSecondary
        SetryReceiptItemState.Assigned,
        SetryReceiptItemState.Shared,
        -> colors.textSecondary
    }
    val containerColor = when (state) {
        SetryReceiptItemState.Partial -> colors.warningContainer
        SetryReceiptItemState.Unassigned -> colors.surface
        SetryReceiptItemState.Assigned,
        SetryReceiptItemState.Shared,
        -> colors.surface
    }

    Surface(
        modifier = modifier,
        shape = SetryTheme.shapes.chip,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.18f)),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(
                horizontal = SetryTheme.spacing.space8,
                vertical = SetryTheme.spacing.space4,
            ),
            style = SetryTheme.typography.caption,
        )
    }
}

@Composable
fun SetryReceiptItemsCard(
    title: String,
    items: List<@Composable () -> Unit>,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    SetryCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4)) {
            Text(
                text = title,
                style = SetryTheme.typography.cardTitle,
                color = SetryTheme.colors.textPrimary,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        }
        items.forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(color = SetryTheme.colors.divider)
            }
            item()
        }
    }
}
