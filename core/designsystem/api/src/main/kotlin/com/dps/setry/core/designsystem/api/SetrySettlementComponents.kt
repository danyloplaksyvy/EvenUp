package com.dps.setry.core.designsystem.api

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun SetrySettlementRow(
    participantName: String,
    amountLabel: String,
    modifier: Modifier = Modifier,
    relationLabel: String = "owes",
    colorIndex: Int = 0,
    subdued: Boolean = false,
) {
    val primaryColor = if (subdued) SetryTheme.colors.textSecondary else SetryTheme.colors.textPrimary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = SetryTheme.spacing.space12),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SetryParticipantAvatar(
            name = participantName,
            colorIndex = colorIndex,
        )
        Text(
            text = participantName,
            modifier = Modifier.weight(1f),
            style = SetryTheme.typography.bodyStrong,
            color = primaryColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = relationLabel,
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
                textAlign = TextAlign.End,
            )
            Text(
                text = amountLabel,
                style = SetryTheme.typography.moneyValue,
                color = primaryColor,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
fun SetrySummaryCard(
    title: String,
    totalLabel: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    payerLabel: String? = null,
    payerName: String? = null,
    payerColorIndex: Int = 0,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    SetryCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        ) {
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = title,
                style = SetryTheme.typography.cardTitle,
                color = SetryTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = totalLabel,
                style = SetryTheme.typography.displayLargeTotal,
                color = SetryTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            if (payerLabel != null && payerName != null) {
                SetryPayerPill(
                    label = payerLabel,
                    name = payerName,
                    colorIndex = payerColorIndex,
                )
            }
        }
        content()
    }
}

@Composable
private fun SetryPayerPill(
    label: String,
    name: String,
    colorIndex: Int,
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
                horizontal = SetryTheme.spacing.space12,
                vertical = SetryTheme.spacing.space8,
            ),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
            SetryParticipantAvatar(
                name = name,
                colorIndex = colorIndex,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = name,
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textPrimary,
            )
        }
    }
}

@Composable
fun SetryExpandableDetailsCard(
    title: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    leadingLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SetryTheme.shapes.screenCard,
        color = SetryTheme.colors.surfaceElevated,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(1.dp, SetryTheme.colors.border),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onExpandedChange(!expanded) }
                    .padding(SetryTheme.spacing.space16),
                horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingLabel != null) {
                    Surface(
                        shape = SetryTheme.shapes.chip,
                        color = SetryTheme.colors.surface,
                    ) {
                        Text(
                            text = leadingLabel,
                            modifier = Modifier.padding(
                                horizontal = SetryTheme.spacing.space8,
                                vertical = SetryTheme.spacing.space4,
                            ),
                            style = SetryTheme.typography.caption,
                            color = SetryTheme.colors.textSecondary,
                        )
                    }
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = SetryTheme.typography.bodyStrong,
                    color = SetryTheme.colors.textPrimary,
                )
                Text(
                    text = if (expanded) "Hide" else "Show",
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column {
                    HorizontalDivider(color = SetryTheme.colors.divider)
                    Column(
                        modifier = Modifier.padding(SetryTheme.spacing.space16),
                        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
                        content = content,
                    )
                }
            }
        }
    }
}
