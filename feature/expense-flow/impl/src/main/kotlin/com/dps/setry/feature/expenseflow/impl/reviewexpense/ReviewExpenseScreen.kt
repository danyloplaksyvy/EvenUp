package com.dps.setry.feature.expenseflow.impl.reviewexpense

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dps.setry.core.designsystem.api.SetryBottomActionBar
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryCard
import com.dps.setry.core.designsystem.api.SetryPinnedTopBarScaffold
import com.dps.setry.core.designsystem.api.SetryErrorState
import com.dps.setry.core.designsystem.api.SetryLoadingState
import com.dps.setry.core.designsystem.api.SetryParticipantAvatar
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryValidationMessage
import com.dps.setry.feature.expenseflow.impl.R

@Composable
fun ReviewExpenseScreen(
    uiState: ReviewExpenseUiState,
    onEvent: (ReviewExpenseUiEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    SetryPinnedTopBarScaffold(
        title = "Review expense",
        onNavigationClick = { onEvent(ReviewExpenseUiEvent.BackClick) },
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (!uiState.isLoading && !uiState.missingDraft) {
                SetryBottomActionBar(
                    primaryText = if (uiState.isSaving) "Saving..." else "Save expense",
                    onPrimaryClick = { onEvent(ReviewExpenseUiEvent.SaveClick) },
                    primaryEnabled = uiState.canSave && !uiState.isSaving,
                )
            }
        },
    ) { innerPadding ->
        when {
            uiState.isLoading -> SetryLoadingState(
                message = "Calculating settlement...",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
            uiState.missingDraft -> SetryErrorState(
                title = "Review unavailable",
                message = uiState.submitError ?: "Complete the previous steps before reviewing.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                retryText = "Go back",
                onRetryClick = { onEvent(ReviewExpenseUiEvent.BackClick) },
            )
            else -> ReviewExpenseContent(
                uiState = uiState,
                onEvent = onEvent,
                contentPadding = innerPadding,
            )
        }
    }
    CalculationDetailsSheet(uiState = uiState, onEvent = onEvent)
    if (uiState.pendingGuestConversions.isNotEmpty()) {
        val names = uiState.pendingGuestConversions.joinToString { it.displayName }
        AlertDialog(
            onDismissRequest = { onEvent(ReviewExpenseUiEvent.GuestConversionDismissed) },
            title = { Text(stringResource(R.string.review_guest_conversion_title)) },
            text = {
                Text(
                    pluralStringResource(
                        R.plurals.review_guest_conversion_message,
                        uiState.pendingGuestConversions.size,
                        names,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = { onEvent(ReviewExpenseUiEvent.GuestConversionConfirmed) }) {
                    Text(stringResource(R.string.review_guest_conversion_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(ReviewExpenseUiEvent.GuestConversionDismissed) }) {
                    Text(stringResource(R.string.review_guest_conversion_dismiss))
                }
            },
        )
    }
}

@Composable
private fun ReviewExpenseContent(
    uiState: ReviewExpenseUiState,
    onEvent: (ReviewExpenseUiEvent) -> Unit,
    contentPadding: PaddingValues,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = SetryTheme.spacing.space20)
            .padding(top = SetryTheme.spacing.space16, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space20),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ReviewHeader(uiState = uiState)
        if (uiState.originalDescription != null) {
            ReviewEditableSections(uiState = uiState, onEvent = onEvent)
        }
        SettlementSummary(uiState = uiState)
        PayerSummary(payerSummary = uiState.payerSummary)
        CalculationDetailsLauncher(uiState = uiState, onEvent = onEvent)
        uiState.validationError?.let { error ->
            SetryValidationMessage(message = error)
        }
        uiState.submitError?.let { error ->
            SaveErrorCard(
                message = error,
                onRetry = { onEvent(ReviewExpenseUiEvent.SaveRetryClick) },
                retryEnabled = uiState.canSave && !uiState.isSaving,
            )
        }
    }
}

@Composable
private fun ReviewEditableSections(
    uiState: ReviewExpenseUiState,
    onEvent: (ReviewExpenseUiEvent) -> Unit,
) {
    uiState.originalDescription?.let { description ->
        EditableReviewCard(
            title = "Original description",
            lines = listOf(description),
            onEdit = { onEvent(ReviewExpenseUiEvent.EditDescriptionClick) },
        )
    }
    EditableReviewCard(
        title = "Expense details",
        lines = listOf(uiState.dateLabel, uiState.currencyLabel, uiState.pricingModeLabel),
        notice = ReviewNoticeSection.Expense.takeIf { it in uiState.reviewNotices },
        onEdit = { onEvent(ReviewExpenseUiEvent.EditDetailsClick) },
    )
    EditableReviewCard(
        title = "Payer and participants",
        lines = listOf(uiState.paidByLabel, uiState.participantCountLabel),
        notice = ReviewNoticeSection.People.takeIf { it in uiState.reviewNotices },
        onEdit = {
            onEvent(
                if (uiState.originalDescription != null) ReviewExpenseUiEvent.EditDetailsClick
                else ReviewExpenseUiEvent.EditPeopleClick,
            )
        },
    )
    EditableReviewCard(
        title = "Items and prices",
        lines = listOf(uiState.itemsSummaryLabel),
        notice = ReviewNoticeSection.Items.takeIf { it in uiState.reviewNotices },
        onEdit = { onEvent(ReviewExpenseUiEvent.EditDetailsClick) },
    )
    EditableReviewCard(
        title = "Assignments",
        lines = listOf(uiState.assignmentsSummaryLabel),
        notice = ReviewNoticeSection.Split.takeIf { it in uiState.reviewNotices },
        onEdit = {
            onEvent(
                if (uiState.originalDescription != null || uiState.pricingModeLabel == "Overall total") {
                    ReviewExpenseUiEvent.EditDetailsClick
                }
                else ReviewExpenseUiEvent.EditAssignmentsClick,
            )
        },
    )
    EditableReviewCard(
        title = "Fees and discounts",
        lines = listOf(uiState.feesSummaryLabel),
        notice = ReviewNoticeSection.Fees.takeIf { it in uiState.reviewNotices },
        onEdit = {
            onEvent(
                if (uiState.originalDescription != null) ReviewExpenseUiEvent.EditDetailsClick
                else ReviewExpenseUiEvent.EditFeesClick,
            )
        },
    )
}

@Composable
private fun EditableReviewCard(
    title: String,
    lines: List<String>,
    notice: ReviewNoticeSection? = null,
    onEdit: () -> Unit,
) {
    SetryCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = SetryTheme.typography.cardTitle, color = SetryTheme.colors.textPrimary)
            TextButton(onClick = onEdit) { Text("Edit") }
        }
        lines.filter(String::isNotBlank).forEach { line ->
            Text(line, style = SetryTheme.typography.bodySmall, color = SetryTheme.colors.textSecondary)
        }
        if (notice != null) {
            Text(
                text = notice.userFacingMessage(),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.warning,
            )
        }
    }
}

private fun ReviewNoticeSection.userFacingMessage(): String = when (this) {
    ReviewNoticeSection.Expense -> "Review an uncertain expense detail."
    ReviewNoticeSection.People -> "Confirm the people and payer."
    ReviewNoticeSection.Items -> "Review an uncertain item detail."
    ReviewNoticeSection.Fees -> "Review a fee or discount."
    ReviewNoticeSection.Split -> "Confirm how this expense is split."
}

@Composable
private fun SaveErrorCard(
    message: String,
    onRetry: () -> Unit,
    retryEnabled: Boolean,
) {
    SetryCard {
        Text(
            text = "Save failed",
            style = SetryTheme.typography.sectionTitle,
            color = SetryTheme.colors.textPrimary,
        )
        SetryValidationMessage(message = message)
        SetryPrimaryButton(
            text = "Try saving again",
            onClick = onRetry,
            enabled = retryEnabled,
        )
    }
}

@Composable
private fun ReviewHeader(uiState: ReviewExpenseUiState) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        Text(
            text = uiState.merchantName,
            style = SetryTheme.typography.body,
            color = SetryTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = uiState.totalLabel,
            modifier = Modifier.semantics {
                contentDescription = uiState.totalContentDescription
            },
            style = SetryTheme.typography.displayLargeTotal,
            color = SetryTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SetryTheme.shapes.input,
            color = SetryTheme.colors.surface,
            contentColor = SetryTheme.colors.textPrimary,
            border = BorderStroke(1.dp, SetryTheme.colors.border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = uiState.paidByContentDescription
                    }
                    .padding(
                        horizontal = SetryTheme.spacing.space16,
                        vertical = SetryTheme.spacing.space12,
                    ),
                horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SetryParticipantAvatar(
                    name = uiState.payerName,
                    colorIndex = uiState.payerColorIndex,
                )
                Text(
                    text = "${uiState.paidByLabel} · ${uiState.participantCountLabel}",
                    modifier = Modifier.weight(1f),
                    style = SetryTheme.typography.bodyStrong,
                    color = SetryTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CalculationDetailsLauncher(
    uiState: ReviewExpenseUiState,
    onEvent: (ReviewExpenseUiEvent) -> Unit,
) {
    SetryCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onEvent(ReviewExpenseUiEvent.CalculationDetailsClick) }
                .semantics {
                    role = Role.Button
                    contentDescription = uiState.calculationDetailsContentDescription
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Calculate,
                    contentDescription = null,
                    tint = SetryTheme.colors.textPrimary,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
                ) {
                    Text(
                        text = "Calculation details",
                        style = SetryTheme.typography.bodyStrong,
                        color = SetryTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    uiState.balanceStatusLabel?.let { statusLabel ->
                        Row(
                            modifier = Modifier.semantics {
                                contentDescription = uiState.balanceStatusContentDescription ?: statusLabel
                            },
                            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space4),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = SetryTheme.colors.success,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = statusLabel,
                                style = SetryTheme.typography.caption,
                                color = SetryTheme.colors.success,
                            )
                        }
                    }
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = SetryTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun CalculationDetailsSheet(
    uiState: ReviewExpenseUiState,
    onEvent: (ReviewExpenseUiEvent) -> Unit,
) {
    SetryBottomSheet(
        visible = uiState.detailsSheetVisible,
        onDismissRequest = { onEvent(ReviewExpenseUiEvent.CalculationDetailsDismissed) },
        title = "Calculation details",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = SetryTheme.spacing.space24),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        ) {
            uiState.detailRows.forEach { detail ->
                ParticipantDetail(detail = detail)
            }
        }
    }
}

@Composable
private fun ParticipantDetail(detail: ParticipantCalculationDetailUiState) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = detail.contentDescription
            },
        shape = SetryTheme.shapes.input,
        color = SetryTheme.colors.surface,
        contentColor = SetryTheme.colors.textPrimary,
        border = BorderStroke(1.dp, SetryTheme.colors.border),
    ) {
        Column(
            modifier = Modifier.padding(SetryTheme.spacing.space12),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SetryParticipantAvatar(
                    name = detail.participantName,
                    colorIndex = detail.participantColorIndex,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = detail.participantName,
                    modifier = Modifier.weight(1f),
                    style = SetryTheme.typography.bodyStrong,
                    color = SetryTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DetailLine(label = "Items", value = detail.itemSubtotalLabel)
            detail.baseShareLabel?.let { DetailLine(label = "Overall total", value = it) }
            DetailLine(label = "Fees", value = detail.feesLabel)
            detail.discountsLabel?.let { discountsLabel ->
                DetailLine(label = "Discounts", value = discountsLabel)
            }
            DetailLine(label = "Share", value = detail.totalShareLabel)
            DetailLine(label = "Paid", value = detail.amountPaidLabel)
            DetailLine(label = "Result", value = detail.resultLabel)
        }
    }
}

@Composable
private fun DetailLine(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = SetryTheme.typography.bodySmall,
            color = SetryTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = SetryTheme.typography.bodyStrong,
            color = SetryTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettlementSummary(uiState: ReviewExpenseUiState) {
    SetryCard {
        Text(
            text = "To settle up",
            style = SetryTheme.typography.caption,
            color = SetryTheme.colors.textSecondary,
        )
        if (uiState.settlementRows.isEmpty()) {
            Text(
                text = "No one needs to pay.",
                modifier = Modifier.fillMaxWidth(),
                style = SetryTheme.typography.body,
                color = SetryTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        } else {
            uiState.settlementRows.forEachIndexed { index, row ->
                SettlementRow(row = row)
                if (index < uiState.settlementRows.lastIndex) {
                    HorizontalDivider(color = SetryTheme.colors.divider)
                }
            }
        }
    }
}

@Composable
private fun SettlementRow(row: SettlementRowUiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = SetryTheme.spacing.space8)
            .semantics {
                contentDescription = row.contentDescription
            },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SetryParticipantAvatar(
                name = row.fromParticipantName,
                colorIndex = row.fromParticipantColorIndex,
                modifier = Modifier.size(36.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.fromParticipantName,
                    style = SetryTheme.typography.bodyStrong,
                    color = SetryTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = row.actionLabel,
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = row.amountLabel,
            style = SetryTheme.typography.bodyStrong,
            color = SetryTheme.colors.textPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PayerSummary(payerSummary: PayerSummaryUiState) {
    SetryCard(
        modifier = Modifier.semantics {
            contentDescription = payerSummary.contentDescription
        },
    ) {
        Text(
            text = "Payer summary",
            style = SetryTheme.typography.caption,
            color = SetryTheme.colors.textSecondary,
        )
        payerSummary.rows.forEach { row ->
            PayerSummaryRow(row = row)
        }
    }
}

@Composable
private fun PayerSummaryRow(row: PayerSummaryRowUiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = row.contentDescription
            },
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.label,
            modifier = Modifier.weight(1f),
            style = if (row.emphasized) SetryTheme.typography.bodyStrong else SetryTheme.typography.bodySmall,
            color = if (row.emphasized) SetryTheme.colors.textPrimary else SetryTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = row.valueLabel,
            style = if (row.emphasized) SetryTheme.typography.bodyStrong else SetryTheme.typography.bodySmall,
            color = SetryTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}
