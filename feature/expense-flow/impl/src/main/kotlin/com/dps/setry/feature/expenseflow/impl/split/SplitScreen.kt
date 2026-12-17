package com.dps.setry.feature.expenseflow.impl.split

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCheckbox
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryIconSize
import com.dps.setry.core.designsystem.api.SetryItemAssignRow
import com.dps.setry.core.designsystem.api.SetryListRow
import com.dps.setry.core.designsystem.api.SetryNavBar
import com.dps.setry.core.designsystem.api.SetryPayerCard
import com.dps.setry.core.designsystem.api.SetryPersonRow
import com.dps.setry.core.designsystem.api.SetryPersonTotal
import com.dps.setry.core.designsystem.api.SetrySegmentedControl
import com.dps.setry.core.designsystem.api.SetryShareField
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.data.expense.api.ExpenseDataFailureReason
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.feature.expenseflow.impl.R
import com.dps.setry.feature.expenseflow.impl.amount.AmountInput
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleParticipantUiState
import java.util.Locale

/** Figma: ui v2 › 11 Split equally, 12 Split percent, 14 Split by items. */
@Composable
fun SplitScreen(
    uiState: SplitUiState,
    onEvent: (SplitUiEvent) -> Unit,
    modifier: Modifier = Modifier,
    locale: Locale = Locale.getDefault(),
) {
    val c = SetryTheme.colors
    val spacing = SetryTheme.spacing
    val money = { minor: Long -> formatMinor(minor, uiState.currencyCode, locale) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding()
            .imePadding(),
    ) {
        SetryNavBar(
            title = stringResource(R.string.split_title, money(uiState.totalMinor)),
            navigationContentDescription = stringResource(R.string.split_back),
            onNavigate = { onEvent(SplitUiEvent.BackClick) },
        )
        if (uiState.missingDraft) {
            Text(
                text = stringResource(R.string.split_missing_draft),
                style = SetryTheme.typography.bodyL,
                color = c.textSecondary,
                modifier = Modifier.padding(spacing.space20),
            )
            return@Column
        }
        if (uiState.isLoading) return@Column

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.space16),
            contentPadding = PaddingValues(
                horizontal = spacing.space20,
                vertical = spacing.space8,
            ),
        ) {
            item(key = "payer") { PayerCard(uiState, onEvent) }
            item(key = "modes") {
                val modes = uiState.modes
                SetrySegmentedControl(
                    options = modes.map { stringResource(it.label) },
                    selectedIndex = modes.indexOf(uiState.mode).coerceAtLeast(0),
                    onSelect = { onEvent(SplitUiEvent.ModeSelected(modes[it])) },
                )
            }
            item(key = "list") {
                SetrySurfaceCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = spacing.space16)) {
                        if (uiState.mode == SplitMode.Items) {
                            uiState.lines.forEach { line -> ItemLine(uiState, line, money, onEvent) }
                        } else {
                            uiState.people.participants.forEach { person -> PersonLine(uiState, person, money, locale, onEvent) }
                            AddPeopleRow(onClick = { onEvent(SplitUiEvent.OpenSheet(SplitSheet.AddPeople)) })
                        }
                    }
                }
            }
            if (uiState.mode == SplitMode.Items) {
                item(key = "add-people") {
                    SetrySurfaceCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = spacing.space16)) {
                            AddPeopleRow(onClick = { onEvent(SplitUiEvent.OpenSheet(SplitSheet.AddPeople)) })
                        }
                    }
                }
            }
            if (uiState.showsFeeLine) {
                item(key = "fees") { FeeLine(uiState, money, onEvent) }
            }
        }
        Footer(uiState, money, onEvent)
    }

    SplitSheets(uiState, onEvent, money)
}

@Composable
private fun PayerCard(uiState: SplitUiState, onEvent: (SplitUiEvent) -> Unit) {
    val payer = uiState.people.participants.firstOrNull { it.id == uiState.people.payerId }
        ?: uiState.people.participants.firstOrNull()
    // With nobody added yet (signed out), the list below offers Add people instead.
    if (payer == null) return
    SetryPayerCard(
        label = stringResource(R.string.split_paid_by),
        name = payer.displayName(),
        character = payer.character(),
        actionLabel = stringResource(R.string.split_change),
        actionContentDescription = stringResource(R.string.split_change_payer),
        onAction = { onEvent(SplitUiEvent.OpenSheet(SplitSheet.Payer)) },
    )
}

@Composable
private fun PersonLine(
    uiState: SplitUiState,
    person: ChoosePeopleParticipantUiState,
    money: (Long) -> String,
    locale: Locale,
    onEvent: (SplitUiEvent) -> Unit,
) {
    val name = person.displayName()
    val total = uiState.totalFor(person.id)
    when (uiState.mode) {
        SplitMode.Equally -> {
            val included = uiState.isIncluded(person.id)
            SetryPersonRow(
                name = name,
                character = person.character(),
                detail = if (included) money(total) else stringResource(R.string.split_not_included),
                onClick = { onEvent(SplitUiEvent.IncludedToggled(person.id)) },
                trailing = { SetryCheckbox(checked = included, onCheckedChange = null) },
            )
        }
        SplitMode.Amount -> SetryPersonRow(
            name = name,
            character = person.character(),
            trailing = {
                SetryShareField(
                    value = uiState.amountInputs[person.id].orEmpty(),
                    onValueChange = { onEvent(SplitUiEvent.AmountChanged(person.id, it)) },
                    accessibilityLabel = stringResource(R.string.split_amount_field, name),
                    prefix = AmountInput.symbol(uiState.currencyCode, locale),
                )
            },
        )
        SplitMode.Percent -> SetryPersonRow(
            name = name,
            character = person.character(),
            detail = money(total),
            trailing = {
                SetryShareField(
                    value = uiState.percentInputs[person.id].orEmpty(),
                    onValueChange = { onEvent(SplitUiEvent.PercentChanged(person.id, it)) },
                    accessibilityLabel = stringResource(R.string.split_percent_field, name),
                    suffix = "%",
                )
            },
        )
        SplitMode.Items -> Unit
    }
}

@Composable
private fun ItemLine(
    uiState: SplitUiState,
    line: SplitLine,
    money: (Long) -> String,
    onEvent: (SplitUiEvent) -> Unit,
) {
    val onLine = uiState.peopleOnLine(line.id)
    val assigned = uiState.people.participants.filter { it.id in onLine }
    val unfinished = uiState.result?.incompleteItemIds?.any { it.value == line.id } == true
    val name = if (line.quantity > 1) "${line.quantity} × ${line.name}" else line.name
    SetryItemAssignRow(
        name = name,
        price = money(line.priceMinor),
        assignees = assigned.map { it.character() },
        assignContentDescription = stringResource(R.string.split_assign_item, line.name),
        onAssign = { onEvent(SplitUiEvent.OpenSheet(SplitSheet.Item(line.id))) },
        detail = when {
            unfinished -> stringResource(R.string.split_item_unfinished)
            assigned.isEmpty() && uiState.saveBlocker == SaveBlocker.ItemsLeft -> stringResource(R.string.split_item_unassigned)
            else -> null
        },
    )
}

@Composable
private fun AddPeopleRow(onClick: () -> Unit) {
    SetryListRow(
        title = stringResource(R.string.split_add_people),
        onClick = onClick,
        leading = {
            SetryIconImage(
                SetryIcon.UserPlus,
                contentDescription = null,
                tint = SetryTheme.colors.actionPrimary,
                modifier = Modifier.size(SetryIconSize.M),
            )
        },
    )
}

@Composable
private fun FeeLine(uiState: SplitUiState, money: (Long) -> String, onEvent: (SplitUiEvent) -> Unit) {
    SetrySurfaceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = SetryTheme.spacing.space16)) {
            SetryListRow(
                title = stringResource(R.string.split_fees_title) + " · " + money(uiState.feeTotalMinor),
                detail = stringResource(uiState.feeMode.label),
                leading = { SetryIconImage(SetryIcon.Receipt, contentDescription = null, modifier = Modifier.size(SetryIconSize.M)) },
                trailing = {
                    SetryButton(
                        text = stringResource(R.string.split_change),
                        onClick = { onEvent(SplitUiEvent.OpenSheet(SplitSheet.Fees)) },
                        style = SetryButtonStyle.Text,
                        size = SetryButtonSize.M,
                    )
                },
            )
        }
    }
}

@Composable
private fun Footer(uiState: SplitUiState, money: (Long) -> String, onEvent: (SplitUiEvent) -> Unit) {
    val c = SetryTheme.colors
    val spacing = SetryTheme.spacing
    val result = uiState.result
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.bgSurface)
            // The white footer runs under the system navigation bar, as in Figma.
            .navigationBarsPadding()
            .padding(horizontal = spacing.space20, vertical = spacing.space16),
        verticalArrangement = Arrangement.spacedBy(spacing.space12),
    ) {
        when (uiState.mode) {
            SplitMode.Equally -> {
                val included = uiState.people.participants.filter { uiState.isIncluded(it.id) }
                val shares = included.map { uiState.totalFor(it.id) }
                val each = shares.minOrNull()
                SummaryRow(
                    start = pluralStringResource(R.plurals.split_people_count, included.size, included.size),
                    end = each?.let {
                        if (shares.max() != it) stringResource(R.string.split_about_each, money(it))
                        else stringResource(R.string.split_each, money(it))
                    }.orEmpty(),
                    endColor = c.textSecondary,
                )
            }
            SplitMode.Amount -> {
                val left = result?.leftToAssign?.value ?: uiState.totalMinor
                SummaryRow(
                    start = stringResource(R.string.split_assigned_of, money(uiState.totalMinor - left), money(uiState.totalMinor)),
                    end = leftLabel(left, money),
                    endColor = if (left == 0L) c.statusOwed else c.statusDanger,
                )
            }
            SplitMode.Percent -> {
                val leftPoints = result?.leftBasisPoints ?: 10_000
                val left = result?.leftToAssign?.value ?: uiState.totalMinor
                SummaryRow(
                    start = stringResource(R.string.split_percent_assigned, formatBasisPoints(10_000 - leftPoints)),
                    end = leftLabel(left, money),
                    endColor = if (leftPoints == 0) c.statusOwed else c.statusDanger,
                )
            }
            SplitMode.Items -> {
                val withShare = uiState.people.participants.filter { uiState.totalFor(it.id) != 0L }
                if (withShare.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        withShare.forEach { person ->
                            val amount = money(uiState.totalFor(person.id))
                            SetryPersonTotal(
                                character = person.character(),
                                amount = amount,
                                accessibilityLabel = stringResource(R.string.split_person_total, person.displayName(), amount),
                            )
                        }
                    }
                }
                val unassigned = result?.unassignedItemIds?.size ?: 0
                if (unassigned > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.split_items_left, unassigned, unassigned),
                        style = SetryTheme.typography.bodyM,
                        color = c.textSecondary,
                    )
                }
            }
        }
        val blocker = uiState.saveBlocker?.let { stringResource(it.message) }
        val error = uiState.saveError?.let { stringResource(saveErrorMessage(it)) }
        (blocker ?: error)?.let { message ->
            Text(
                text = message,
                style = SetryTheme.typography.captionRegular,
                color = c.statusDanger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        SetryButton(
            text = stringResource(R.string.split_save),
            onClick = { onEvent(SplitUiEvent.SaveClick) },
            enabled = !uiState.isSaving,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SummaryRow(start: String, end: String, endColor: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = start,
            style = SetryTheme.typography.bodyLStrong,
            color = SetryTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(text = end, style = SetryTheme.typography.amountM, color = endColor)
    }
}

@Composable
private fun leftLabel(left: Long, money: (Long) -> String): String =
    if (left >= 0) stringResource(R.string.split_left, money(left)) else stringResource(R.string.split_over, money(-left))

@Composable
internal fun ChoosePeopleParticipantUiState.displayName(): String =
    if (source.isYou) stringResource(R.string.split_you) else name

internal val SplitMode.label: Int
    get() = when (this) {
        SplitMode.Equally -> R.string.split_mode_equally
        SplitMode.Amount -> R.string.split_mode_amount
        SplitMode.Percent -> R.string.split_mode_percent
        SplitMode.Items -> R.string.split_mode_items
    }

internal val FeeSplitMode.label: Int
    get() = when (this) {
        FeeSplitMode.ByItems -> R.string.split_fees_by_items
        FeeSplitMode.Equal -> R.string.split_fees_equal
        FeeSplitMode.Custom -> R.string.split_fees_custom
    }

private val SaveBlocker.message: Int
    get() = when (this) {
        SaveBlocker.NeedsAnotherPerson -> R.string.split_blocker_person
        SaveBlocker.NobodyIncluded -> R.string.split_blocker_nobody
        SaveBlocker.AmountsLeft -> R.string.split_blocker_amounts
        SaveBlocker.PercentLeft -> R.string.split_blocker_percent
        SaveBlocker.ItemsLeft -> R.string.split_blocker_items
        SaveBlocker.ItemsUnfinished -> R.string.split_blocker_items_unfinished
        SaveBlocker.FeesLeft -> R.string.split_blocker_fees
        SaveBlocker.Invalid -> R.string.split_blocker_invalid
    }

private fun saveErrorMessage(reason: String): Int = when (reason) {
    ExpenseDataFailureReason.Connection.name -> R.string.split_error_connection
    ExpenseDataFailureReason.Timeout.name -> R.string.split_error_timeout
    ExpenseDataFailureReason.Rejected.name -> R.string.split_error_rejected
    else -> R.string.split_error_unknown
}
