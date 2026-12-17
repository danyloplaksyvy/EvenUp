package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.core.designsystem.api.forUser
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCheckbox
import com.dps.setry.core.designsystem.api.SetryChip
import com.dps.setry.core.designsystem.api.SetryShareField
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryIconSize
import com.dps.setry.core.designsystem.api.SetryListRow
import com.dps.setry.core.designsystem.api.SetryPersonRow
import com.dps.setry.core.designsystem.api.SetryRadio
import com.dps.setry.core.designsystem.api.SetrySearchField
import com.dps.setry.core.designsystem.api.SetrySectionHeader
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.domain.expense.api.FeeSplitMode
import com.dps.setry.feature.expenseflow.impl.R
import com.dps.setry.feature.expenseflow.impl.amount.AmountInput
import com.dps.setry.feature.expenseflow.impl.choosepeople.ChoosePeopleUiEvent
import com.dps.setry.feature.expenseflow.impl.choosepeople.SocialPersonSuggestionUiState

@Composable
internal fun SplitSheets(
    uiState: SplitUiState,
    onEvent: (SplitUiEvent) -> Unit,
    money: (Long) -> String,
) {
    val dismiss = { onEvent(SplitUiEvent.SheetDismissed) }
    when (val sheet = uiState.sheet) {
        SplitSheet.Payer -> SetryBottomSheet(
            visible = true,
            onDismissRequest = dismiss,
            title = stringResource(R.string.split_payer_sheet_title),
        ) {
            uiState.people.participants.forEach { person ->
                SetryPersonRow(
                    name = person.displayName(),
                    character = person.character(),
                    onClick = { onEvent(SplitUiEvent.PayerSelected(person.id)) },
                    trailing = { SetryRadio(selected = person.id == uiState.people.payerId, onClick = null) },
                )
            }
        }
        SplitSheet.Fees -> FeesSheet(uiState, onEvent, money, dismiss)
        is SplitSheet.Item -> {
            val line = uiState.lines.firstOrNull { it.id == sheet.lineId } ?: return
            ItemSheet(uiState, line, onEvent, money, dismiss)
        }
        SplitSheet.AddPeople -> AddPeopleSheet(uiState, onEvent, dismiss)
        null -> Unit
    }

    if (uiState.pendingGuestConversions.isNotEmpty()) {
        SetryBottomSheet(
            visible = true,
            onDismissRequest = { onEvent(SplitUiEvent.GuestConversionDismissed) },
            title = stringResource(R.string.split_guest_title),
        ) {
            Text(
                text = stringResource(
                    R.string.split_guest_body,
                    uiState.pendingGuestConversions.joinToString { it.name },
                ),
                style = SetryTheme.typography.bodyL,
                color = SetryTheme.colors.textSecondary,
            )
            SetryButton(
                text = stringResource(R.string.split_guest_confirm),
                onClick = { onEvent(SplitUiEvent.GuestConversionConfirmed) },
                modifier = Modifier.fillMaxWidth(),
            )
            SetryButton(
                text = stringResource(R.string.split_guest_cancel),
                onClick = { onEvent(SplitUiEvent.GuestConversionDismissed) },
                style = SetryButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Friends search, recent names and a new guest name, on top of the shared people rules. */
@Composable
private fun AddPeopleSheet(uiState: SplitUiState, onEvent: (SplitUiEvent) -> Unit, dismiss: () -> Unit) {
    val people = uiState.people
    val send = { event: ChoosePeopleUiEvent -> onEvent(SplitUiEvent.People(event)) }
    val query = people.participantNameInput.trim()
    SetryBottomSheet(
        visible = true,
        onDismissRequest = dismiss,
        title = stringResource(R.string.split_add_people),
    ) {
        SetrySearchField(
            value = people.participantNameInput,
            onValueChange = { send(ChoosePeopleUiEvent.ParticipantNameInputChanged(it)) },
            placeholder = stringResource(R.string.split_people_search),
            clearContentDescription = stringResource(R.string.split_people_clear),
            isSearching = people.isRemoteSearching,
            onSearch = { if (query.isNotEmpty()) send(ChoosePeopleUiEvent.AddParticipantClick) },
        )
        people.fieldErrors.values.firstOrNull()?.let { error ->
            Text(text = error, style = SetryTheme.typography.captionRegular, color = SetryTheme.colors.statusDanger)
        }
        people.socialMessage?.let { message ->
            Text(text = message, style = SetryTheme.typography.captionRegular, color = SetryTheme.colors.textSecondary)
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            if (people.typedAddLabel != null) {
                SetryListRow(
                    title = stringResource(R.string.split_people_add_name, query),
                    detail = stringResource(R.string.split_people_guest),
                    onClick = { send(ChoosePeopleUiEvent.AddParticipantClick) },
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
            people.selfSuggestion?.let { self ->
                SetryPersonRow(
                    name = stringResource(R.string.split_you),
                    character = SetryCharacter.Clover,
                    detail = self.name,
                    onClick = { send(ChoosePeopleUiEvent.AddSelfClick(self.userId)) },
                )
            }
            people.remoteSuggestion?.let { remote ->
                SetrySectionHeader(stringResource(R.string.split_people_on_setry))
                SuggestionRow(remote, onAdd = {
                    send(
                        if (remote.isFriend) {
                            ChoosePeopleUiEvent.AddFriendClick(remote.userId)
                        } else {
                            ChoosePeopleUiEvent.AddRegisteredGuestClick(remote.userId)
                        },
                    )
                })
            }
            val friends = (people.recentFriendSuggestions + people.otherFriendSuggestions).distinctBy { it.userId }
            if (friends.isNotEmpty()) {
                SetrySectionHeader(stringResource(R.string.split_people_friends))
                friends.forEach { friend ->
                    SuggestionRow(friend, onAdd = { send(ChoosePeopleUiEvent.AddFriendClick(friend.userId)) })
                }
            }
            if (people.savedSuggestions.isNotEmpty()) {
                SetrySectionHeader(stringResource(R.string.split_people_recent))
                people.savedSuggestions.forEach { saved ->
                    SetryPersonRow(
                        name = saved.name,
                        character = SetryCharacter.forKey(saved.name),
                        onClick = { send(ChoosePeopleUiEvent.AddSavedParticipantClick(saved.name)) },
                    )
                }
            }
            if (people.participants.isNotEmpty()) {
                SetrySectionHeader(stringResource(R.string.split_people_in_expense))
                people.participants.forEach { person ->
                    val name = person.displayName()
                    SetryPersonRow(
                        name = name,
                        character = person.character(),
                        trailing = {
                            Row(horizontalArrangement = Arrangement.End) {
                                SetryIconButton(
                                    icon = SetryIcon.X,
                                    contentDescription = stringResource(R.string.split_people_remove, name),
                                    onClick = { send(ChoosePeopleUiEvent.RemoveParticipantClick(person.id)) },
                                    style = SetryIconButtonStyle.Plain,
                                )
                            }
                        },
                    )
                }
            }
        }
        SetryButton(text = stringResource(R.string.split_done), onClick = dismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SuggestionRow(person: SocialPersonSuggestionUiState, onAdd: () -> Unit) {
    SetryPersonRow(
        name = person.name,
        character = SetryCharacter.forUser(person.userId),
        detail = person.username.takeIf { it.isNotBlank() }?.let { "@$it" },
        onClick = onAdd,
    )
}

/** One line's split: equally, by units (for "2 × Lemonade"), by amount, or by percent. */
@Composable
private fun ItemSheet(
    uiState: SplitUiState,
    line: SplitLine,
    onEvent: (SplitUiEvent) -> Unit,
    money: (Long) -> String,
    dismiss: () -> Unit,
) {
    val input = uiState.lineInput(line.id)
    val modes = LineMode.entries.filter { it != LineMode.Units || line.quantity > 1 }
    SetryBottomSheet(
        visible = true,
        onDismissRequest = dismiss,
        title = "${line.name} · ${money(line.priceMinor)}",
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        ) {
            modes.forEach { mode ->
                SetryChip(
                    text = stringResource(mode.label),
                    selected = input.mode == mode,
                    onClick = { onEvent(SplitUiEvent.LineModeSelected(line.id, mode)) },
                )
            }
        }
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            uiState.people.participants.forEach { person ->
                val name = person.displayName()
                SetryPersonRow(
                    name = name,
                    character = person.character(),
                    onClick = if (input.mode == LineMode.Shared) {
                        { onEvent(SplitUiEvent.ItemAssigneeToggled(line.id, person.id)) }
                    } else {
                        null
                    },
                    trailing = {
                        when (input.mode) {
                            LineMode.Shared -> SetryCheckbox(checked = person.id in input.shared, onCheckedChange = null)
                            LineMode.Units -> SetryShareField(
                                value = input.units[person.id].orEmpty(),
                                onValueChange = { onEvent(SplitUiEvent.LineUnitsChanged(line.id, person.id, it)) },
                                accessibilityLabel = stringResource(R.string.split_units_field, name),
                            )
                            LineMode.Amount -> SetryShareField(
                                value = input.amounts[person.id].orEmpty(),
                                onValueChange = { onEvent(SplitUiEvent.LineAmountChanged(line.id, person.id, it)) },
                                accessibilityLabel = stringResource(R.string.split_amount_field, name),
                                prefix = AmountInput.symbol(uiState.currencyCode, java.util.Locale.getDefault()),
                            )
                            LineMode.Percent -> SetryShareField(
                                value = input.percents[person.id].orEmpty(),
                                onValueChange = { onEvent(SplitUiEvent.LinePercentChanged(line.id, person.id, it)) },
                                accessibilityLabel = stringResource(R.string.split_percent_field, name),
                                suffix = "%",
                            )
                        }
                    },
                )
            }
        }
        lineProgress(uiState, line, input, money)?.let { progress ->
            Text(text = progress, style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textSecondary)
        }
        SetryButton(text = stringResource(R.string.split_done), onClick = dismiss, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun lineProgress(uiState: SplitUiState, line: SplitLine, input: LineSplitInput, money: (Long) -> String): String? =
    when (input.mode) {
        LineMode.Shared -> null
        LineMode.Units -> {
            val assigned = input.units.values.sumOf { it.toIntOrNull() ?: 0 }
            stringResource(R.string.split_units_left, assigned, line.quantity)
        }
        LineMode.Amount -> {
            val left = line.priceMinor - input.amounts.values.sumOf { AmountInput.toMinor(it, uiState.fractionDigits) }
            if (left >= 0) stringResource(R.string.split_left, money(left)) else stringResource(R.string.split_over, money(-left))
        }
        LineMode.Percent -> {
            val points = input.percents.values.sumOf { SplitPresenter.percentToBasisPoints(it) ?: 0 }
            stringResource(R.string.split_percent_assigned, formatBasisPoints(points))
        }
    }

/** Tax, tip, service and discounts: by what each person ordered, equally, or custom per fee. */
@Composable
private fun FeesSheet(
    uiState: SplitUiState,
    onEvent: (SplitUiEvent) -> Unit,
    money: (Long) -> String,
    dismiss: () -> Unit,
) {
    SetryBottomSheet(
        visible = true,
        onDismissRequest = dismiss,
        title = stringResource(R.string.split_fees_title),
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            FeeSplitMode.entries.forEach { mode ->
                SetryListRow(
                    title = stringResource(mode.label),
                    onClick = { onEvent(SplitUiEvent.FeeModeSelected(mode)) },
                    leading = { SetryRadio(selected = mode == uiState.feeMode, onClick = null) },
                )
            }
            if (uiState.feeMode == FeeSplitMode.Custom) {
                uiState.fees.forEach { fee ->
                    val inputs = uiState.feeInputs[fee.id].orEmpty()
                    val absolute = kotlin.math.abs(fee.amountMinor)
                    val left = absolute - inputs.values.sumOf { AmountInput.toMinor(it, uiState.fractionDigits) }
                    SetrySectionHeader("${fee.label} · ${money(fee.amountMinor)}")
                    uiState.people.participants.forEach { person ->
                        val name = person.displayName()
                        SetryPersonRow(
                            name = name,
                            character = person.character(),
                            trailing = {
                                SetryShareField(
                                    value = inputs[person.id].orEmpty(),
                                    onValueChange = { onEvent(SplitUiEvent.FeeAmountChanged(fee.id, person.id, it)) },
                                    accessibilityLabel = stringResource(R.string.split_fee_field, fee.label, name),
                                    prefix = AmountInput.symbol(uiState.currencyCode, java.util.Locale.getDefault()),
                                )
                            },
                        )
                    }
                    Text(
                        text = if (left >= 0) stringResource(R.string.split_left, money(left)) else stringResource(R.string.split_over, money(-left)),
                        style = SetryTheme.typography.bodyM,
                        color = if (left == 0L) SetryTheme.colors.statusOwed else SetryTheme.colors.statusDanger,
                    )
                }
            }
        }
        SetryButton(text = stringResource(R.string.split_done), onClick = dismiss, modifier = Modifier.fillMaxWidth())
    }
}

private val LineMode.label: Int
    get() = when (this) {
        LineMode.Shared -> R.string.split_line_shared
        LineMode.Units -> R.string.split_line_units
        LineMode.Amount -> R.string.split_line_amount
        LineMode.Percent -> R.string.split_line_percent
    }
