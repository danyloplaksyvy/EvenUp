package com.dps.setry.feature.groups.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.dps.setry.core.designsystem.api.SetryAmountDisplay
import com.dps.setry.core.designsystem.api.SetryAmountTrailing
import com.dps.setry.core.designsystem.api.SetryAvatarStack
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCategory
import com.dps.setry.core.designsystem.api.SetryCategoryTile
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCharacterAvatar
import com.dps.setry.core.designsystem.api.SetryCheckbox
import com.dps.setry.core.designsystem.api.SetryChip
import com.dps.setry.core.designsystem.api.SetryExpenseRow
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryIconSize
import com.dps.setry.core.designsystem.api.SetryListRow
import com.dps.setry.core.designsystem.api.SetryLoadingState
import com.dps.setry.core.designsystem.api.SetryMoneyTone
import com.dps.setry.core.designsystem.api.SetryPersonRow
import com.dps.setry.core.designsystem.api.SetryRadio
import com.dps.setry.core.designsystem.api.SetrySectionHeader
import com.dps.setry.core.designsystem.api.SetrySegmentedControl
import com.dps.setry.core.designsystem.api.SetryShareField
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.color
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.PaymentDirection
import com.dps.setry.domain.balance.api.PaymentMethod
import com.dps.setry.domain.balance.api.SettleAmountError
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupExpense
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.Involvement
import com.dps.setry.domain.group.api.MemberBalance
import com.dps.setry.domain.group.api.OtherDebt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// Figma ui v2 › 17 Group expenses, 18 Group balances.

internal class GroupDetailActions(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onTab: (GroupTab) -> Unit,
    val onSettleUp: () -> Unit,
    val onSettleWith: (MemberBalance) -> Unit,
    val onDismissMemberChoice: () -> Unit,
    val onDismissSettle: () -> Unit,
    val onSelectOption: (Int) -> Unit,
    val onEditAmount: () -> Unit,
    val onAmountChange: (String) -> Unit,
    val onMethod: (PaymentMethod) -> Unit,
    val onRecord: () -> Unit,
    val onUndoRecorded: () -> Unit,
    val onDismissRecorded: () -> Unit,
    val onAddPeople: () -> Unit,
    val onDismissAddPeople: () -> Unit,
    val onToggleCandidate: (UserId) -> Unit,
    val onAddSelected: () -> Unit,
    val onShareInvite: () -> Unit,
    val onLeave: () -> Unit,
    val onDismissLeaveFailure: () -> Unit,
    val onAddExpense: () -> Unit,
)

@Composable
internal fun GroupDetailScreen(state: GroupDetailUiState, actions: GroupDetailActions) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    val detail = state.detail
    var menuOpen by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = spacing.space20),
        verticalArrangement = Arrangement.spacedBy(spacing.space16),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = spacing.space8)) {
            SetryIconButton(
                icon = SetryIcon.ArrowLeft,
                contentDescription = stringResource(R.string.group_back),
                onClick = actions.onBack,
                style = SetryIconButtonStyle.Subtle,
            )
            Box(Modifier.weight(1f))
            if (detail != null) {
                SetryIconButton(
                    icon = SetryIcon.Plus,
                    contentDescription = stringResource(R.string.group_add_expense),
                    onClick = actions.onAddExpense,
                    style = SetryIconButtonStyle.Primary,
                )
                Box(Modifier.size(spacing.space8))
                Box {
                    SetryIconButton(
                        icon = SetryIcon.More,
                        contentDescription = stringResource(R.string.group_more),
                        onClick = { menuOpen = true },
                        style = SetryIconButtonStyle.Subtle,
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_add_people)) },
                            onClick = { menuOpen = false; actions.onAddPeople() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_leave), color = c.statusDanger) },
                            onClick = { menuOpen = false; confirmLeave = true },
                            enabled = !state.leaving,
                        )
                    }
                }
            }
        }
        when {
            detail == null && state.isLoading -> SetryLoadingState(stringResource(R.string.group_loading))
            detail == null -> {
                Text(
                    text = stringResource(state.failure?.message ?: R.string.groups_error_generic),
                    style = SetryTheme.typography.bodyL,
                    color = c.textSecondary,
                )
                SetryButton(stringResource(R.string.groups_retry), onClick = actions.onRetry, style = SetryButtonStyle.Secondary)
            }
            else -> GroupContent(state, detail, actions)
        }
        Box(Modifier.size(spacing.space24))
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.group_leave_title)) },
            text = {
                Text(stringResource(if (state.canLeave) R.string.group_leave_body else R.string.group_leave_blocked))
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.groups_close)) } },
            confirmButton = {
                if (state.canLeave) {
                    TextButton(onClick = { confirmLeave = false; actions.onLeave() }) {
                        Text(stringResource(R.string.group_leave_confirm), color = c.statusDanger)
                    }
                }
            },
        )
    }
    state.leaveFailure?.let { failure ->
        AlertDialog(
            onDismissRequest = actions.onDismissLeaveFailure,
            title = { Text(stringResource(R.string.group_leave_title)) },
            text = { Text(stringResource(failure.message)) },
            confirmButton = { TextButton(onClick = actions.onDismissLeaveFailure) { Text(stringResource(R.string.group_ok)) } },
        )
    }
    if (state.choosingMember) MemberChoiceSheet(state.yourBalances, actions)
    state.settle?.let { GroupSettleSheet(it, actions) }
    state.addPeople?.let { AddPeopleSheet(it, actions) }
}

@Composable
private fun GroupContent(state: GroupDetailUiState, detail: GroupDetail, actions: GroupDetailActions) {
    val spacing = SetryTheme.spacing
    Header(detail)
    StandingCard(state.standing, canSettle = state.yourBalances.isNotEmpty(), onSettleUp = actions.onSettleUp)
    state.recorded?.let { payment ->
        RecordedBanner(
            amount = formatMoney(payment.amountMinor, payment.currency),
            undoing = state.undoing,
            onUndo = actions.onUndoRecorded,
            onDone = actions.onDismissRecorded,
        )
    }
    SetrySegmentedControl(
        options = listOf(stringResource(R.string.group_tab_expenses), stringResource(R.string.group_tab_balances)),
        selectedIndex = state.tab.ordinal,
        onSelect = { actions.onTab(GroupTab.entries[it]) },
    )
    when (state.tab) {
        GroupTab.Expenses -> ExpensesTab(detail.expenses, actions.onAddExpense)
        GroupTab.Balances -> BalancesTab(state.yourBalances, detail.betweenOthers, actions.onSettleWith)
    }
    Box(Modifier.size(spacing.space8))
}

@Composable
private fun Header(detail: GroupDetail) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.space16)) {
        SetryCategoryTile(detail.kind.category)
        Column(Modifier.weight(1f)) {
            Text(
                text = detail.name,
                style = SetryTheme.typography.headingL,
                color = c.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            val spent = detail.spent.filter { it.amountMinor != 0L }
            val people = peopleCount(detail.members.size)
            Text(
                text = if (spent.isEmpty()) people else stringResource(R.string.group_spent, people, spent.joined()),
                style = SetryTheme.typography.bodyM,
                color = c.textSecondary,
            )
        }
        SetryAvatarStack(detail.members.filterNot { it.isYou }.map { characterFor(it.userId.value) })
    }
}

@Composable
private fun StandingCard(standing: GroupStanding?, canSettle: Boolean, onSettleUp: () -> Unit) {
    val c = SetryTheme.colors
    val spacing = SetryTheme.spacing
    val (label, amount, tone) = when (standing) {
        is GroupStanding.GetBack -> Triple(R.string.group_you_get_back, standing.total.label(), SetryMoneyTone.Owed)
        is GroupStanding.YouOwe -> Triple(R.string.group_you_owe, standing.total.label(), SetryMoneyTone.Owe)
        is GroupStanding.Unconverted -> Triple(R.string.group_balances_mixed, standing.balances.joined(), SetryMoneyTone.Neutral)
        GroupStanding.AllSquare, null -> Triple(R.string.group_all_square, null, SetryMoneyTone.Neutral)
    }
    val background = when (tone) {
        SetryMoneyTone.Owed -> c.statusOwedBg
        SetryMoneyTone.Owe -> c.statusOweBg
        SetryMoneyTone.Neutral -> c.bgSubtle
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background, SetryTheme.shapes.large)
            .padding(horizontal = spacing.space16, vertical = spacing.space20),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(stringResource(label), style = SetryTheme.typography.bodyL, color = c.textPrimary)
            if (amount != null) Text(amount, style = SetryTheme.typography.headingL, color = tone.color())
        }
        if (canSettle) {
            SetryButton(stringResource(R.string.group_settle_up), onClick = onSettleUp, size = SetryButtonSize.M)
        }
    }
}

@Composable
private fun RecordedBanner(amount: String, undoing: Boolean, onUndo: () -> Unit, onDone: () -> Unit) {
    SetrySurfaceCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(horizontal = SetryTheme.spacing.space16, vertical = SetryTheme.spacing.space8)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.group_payment_recorded, amount),
                style = SetryTheme.typography.bodyM,
                color = SetryTheme.colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            SetryButton(stringResource(R.string.group_undo), onClick = onUndo, style = SetryButtonStyle.Text, size = SetryButtonSize.M, enabled = !undoing)
            SetryButton(stringResource(R.string.group_ok), onClick = onDone, style = SetryButtonStyle.Text, size = SetryButtonSize.M)
        }
    }
}

// Expenses ----------------------------------------------------------------------------------------

@Composable
private fun ExpensesTab(expenses: List<GroupExpense>, onAddExpense: () -> Unit) {
    if (expenses.isEmpty()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.group_no_expenses),
                style = SetryTheme.typography.bodyM,
                color = SetryTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            SetryButton(stringResource(R.string.group_add_expense), onClick = onAddExpense, style = SetryButtonStyle.Text, leadingIcon = SetryIcon.Plus)
        }
        return
    }
    val zone = ZoneId.systemDefault()
    expenses.groupBy { it.day(zone) }.forEach { (day, items) ->
        Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
            SetrySectionHeader(dayLabel(day, zone))
            SetrySurfaceCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = SetryTheme.spacing.space16)) {
                    items.forEach { ExpenseRow(it) }
                }
            }
        }
    }
}

private fun GroupExpense.day(zone: ZoneId): LocalDate =
    date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: Instant.ofEpochMilli(occurredAtEpochMillis).atZone(zone).toLocalDate()

@Composable
private fun dayLabel(day: LocalDate, zone: ZoneId): String {
    val today = LocalDate.now(zone)
    return when (day) {
        today -> stringResource(R.string.group_today)
        today.minusDays(1) -> stringResource(R.string.group_yesterday)
        else -> DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()).format(day)
    }
}

@Composable
private fun ExpenseRow(expense: GroupExpense) {
    val total = formatMoney(expense.totalMinor, expense.currency)
    val detail = if (expense.paidByYou) {
        stringResource(R.string.group_you_paid, total)
    } else {
        stringResource(R.string.group_they_paid, firstName(expense.paidByName), total)
    }
    val share = formatMoney(abs(expense.involvementMinor), expense.currency)
    SetryExpenseRow(
        title = expense.title,
        category = SetryCategory.Other,
        detail = detail,
        trailing = {
            when (expense.involvement) {
                Involvement.Lent -> SetryAmountTrailing(stringResource(R.string.group_you_lent), share, SetryMoneyTone.Owed)
                Involvement.Borrowed -> SetryAmountTrailing(stringResource(R.string.group_you_owe_short), share, SetryMoneyTone.Owe)
                Involvement.NotInvolved -> Text(
                    text = stringResource(R.string.group_not_involved),
                    style = SetryTheme.typography.bodyM,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        },
    )
}

@Composable
private fun firstName(name: String?): String =
    name?.substringBefore(' ')?.takeIf { it.isNotBlank() } ?: stringResource(R.string.group_former_member)

// Balances ----------------------------------------------------------------------------------------

@Composable
private fun BalancesTab(yours: List<MemberBalance>, others: List<OtherDebt>, onSettleWith: (MemberBalance) -> Unit) {
    val spacing = SetryTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.space8)) {
        SetrySectionHeader(stringResource(R.string.group_your_balances))
        if (yours.isEmpty()) {
            Text(stringResource(R.string.group_your_balances_none), style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textSecondary)
        } else {
            SetrySurfaceCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = spacing.space16)) {
                    yours.forEach { member -> MemberBalanceRow(member, onClick = { onSettleWith(member) }) }
                }
            }
        }
    }
    if (others.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.space8)) {
            SetrySectionHeader(stringResource(R.string.group_between_others))
            SetrySurfaceCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = spacing.space16)) {
                    others.forEach { debt ->
                        SetryPersonRow(
                            name = stringResource(R.string.group_owes, firstName(debt.debtorName), firstName(debt.creditorName)),
                            character = characterFor(debt.debtorUserId.value),
                            trailing = {
                                Text(
                                    text = formatMoney(debt.amountMinor, debt.currency),
                                    style = SetryTheme.typography.amountM,
                                    color = SetryTheme.colors.textSecondary,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberBalanceRow(member: MemberBalance, onClick: () -> Unit) {
    val sign = member.total?.amountMinor ?: member.balances.singleOrNull()?.amountMinor ?: 0L
    val amount = member.total?.label() ?: member.balances.joined()
    SetryPersonRow(
        name = member.displayName ?: stringResource(R.string.group_former_member),
        character = characterFor(member.userId.value),
        onClick = onClick,
        trailing = {
            when {
                sign > 0 -> SetryAmountTrailing(stringResource(R.string.group_owes_you), amount, SetryMoneyTone.Owed)
                sign < 0 -> SetryAmountTrailing(stringResource(R.string.group_you_owe_short), amount, SetryMoneyTone.Owe)
                else -> Text(stringResource(R.string.groups_mixed), style = SetryTheme.typography.bodyM, color = SetryTheme.colors.textSecondary)
            }
        },
    )
}

// Sheets ------------------------------------------------------------------------------------------

@Composable
private fun MemberChoiceSheet(members: List<MemberBalance>, actions: GroupDetailActions) {
    SetryBottomSheet(
        visible = true,
        onDismissRequest = actions.onDismissMemberChoice,
        title = stringResource(R.string.group_settle_with),
    ) {
        members.forEach { member -> MemberBalanceRow(member, onClick = { actions.onSettleWith(member) }) }
    }
}

@Composable
private fun GroupSettleSheet(state: GroupSettleState, actions: GroupDetailActions) {
    val option = state.option
    val youPay = option.direction == PaymentDirection.YouPaid
    val name = firstName(state.member.displayName)
    val amountMinor = state.amountText.toMinor(option.currency)
    val amountLabel = formatMoney(amountMinor, option.currency)
    val c = SetryTheme.colors
    SetryBottomSheet(
        visible = true,
        onDismissRequest = actions.onDismissSettle,
        title = stringResource(if (youPay) R.string.group_settle_title else R.string.group_settle_title_mark_paid, name),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val you = SetryCharacter.Clover
            val them = characterFor(state.member.userId.value)
            SetryCharacterAvatar(if (youPay) you else them)
            SetryIconImage(SetryIcon.ArrowOut, contentDescription = null, modifier = Modifier.size(SetryIconSize.M), tint = c.textSecondary)
            SetryCharacterAvatar(if (youPay) them else you)
        }
        SetryAmountDisplay(text = amountLabel, accessibilityLabel = amountLabel)
        Text(
            text = if (amountMinor == option.maxMinor) {
                stringResource(R.string.group_settle_full)
            } else {
                stringResource(R.string.group_settle_part, formatMoney(option.maxMinor, option.currency))
            },
            style = SetryTheme.typography.bodyM,
            color = c.textSecondary,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        if (state.options.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
                state.options.forEachIndexed { index, item ->
                    SetryChip(text = item.currency, selected = index == state.selected, onClick = { actions.onSelectOption(index) })
                }
            }
        }
        if (state.editingAmount) {
            SetryShareField(
                value = state.amountText,
                onValueChange = actions.onAmountChange,
                accessibilityLabel = stringResource(R.string.group_settle_amount),
                prefix = option.currency + " ",
                error = state.amountError != null,
            )
        } else {
            SetryButton(
                text = stringResource(R.string.group_settle_edit_amount),
                onClick = actions.onEditAmount,
                style = SetryButtonStyle.Text,
                size = SetryButtonSize.M,
            )
        }
        state.amountError?.let { error ->
            Text(
                text = stringResource(if (error == SettleAmountError.NotPositive) R.string.group_settle_error_positive else R.string.group_settle_error_too_much),
                style = SetryTheme.typography.captionRegular,
                color = c.statusDanger,
            )
        }
        Text(
            text = stringResource(if (youPay) R.string.group_settle_how_you_paid else R.string.group_settle_how_they_paid),
            style = SetryTheme.typography.bodyLStrong,
            color = c.textPrimary,
        )
        MethodOption(SetryIcon.Cash, R.string.group_settle_cash, R.string.group_settle_cash_detail, state.method == PaymentMethod.Cash) {
            actions.onMethod(PaymentMethod.Cash)
        }
        MethodOption(SetryIcon.Bank, R.string.group_settle_bank, R.string.group_settle_bank_detail, state.method == PaymentMethod.BankTransfer) {
            actions.onMethod(PaymentMethod.BankTransfer)
        }
        Text(stringResource(R.string.group_settle_note), style = SetryTheme.typography.captionRegular, color = c.textSecondary)
        state.failure?.let { failure ->
            Text(
                text = stringResource(if (failure == BalanceFailure.Offline) R.string.groups_error_offline else R.string.group_settle_error_failed),
                style = SetryTheme.typography.captionRegular,
                color = c.statusDanger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        SetryButton(
            text = stringResource(R.string.group_settle_record, amountLabel),
            onClick = actions.onRecord,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MethodOption(icon: SetryIcon, title: Int, detail: Int, selected: Boolean, onClick: () -> Unit) {
    SetrySurfaceCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, selected = selected) {
        Box(Modifier.padding(horizontal = SetryTheme.spacing.space16)) {
            SetryListRow(
                title = stringResource(title),
                detail = stringResource(detail),
                leading = { SetryIconImage(icon, contentDescription = null, modifier = Modifier.size(SetryIconSize.M)) },
                trailing = { SetryRadio(selected = selected, onClick = null) },
            )
        }
    }
}

@Composable
private fun AddPeopleSheet(state: AddPeopleState, actions: GroupDetailActions) {
    SetryBottomSheet(
        visible = true,
        onDismissRequest = actions.onDismissAddPeople,
        title = stringResource(R.string.group_add_people),
    ) {
        if (state.candidates.isEmpty()) {
            Text(
                text = stringResource(R.string.group_add_people_none),
                style = SetryTheme.typography.bodyM,
                color = SetryTheme.colors.textSecondary,
            )
        }
        state.candidates.forEach { friend ->
            val id = friend.profile.userId
            SetryPersonRow(
                name = friend.profile.displayName,
                character = characterFor(id.value),
                onClick = { actions.onToggleCandidate(id) },
                trailing = { SetryCheckbox(checked = id in state.selected, onCheckedChange = null) },
            )
        }
        state.failure?.let {
            Text(stringResource(it.message), style = SetryTheme.typography.captionRegular, color = SetryTheme.colors.statusDanger)
        }
        SetryButton(
            text = stringResource(R.string.groups_share_invite),
            onClick = actions.onShareInvite,
            style = SetryButtonStyle.Text,
            leadingIcon = SetryIcon.Link,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.candidates.isNotEmpty()) {
            SetryButton(
                text = stringResource(R.string.group_add_selected),
                onClick = actions.onAddSelected,
                enabled = !state.busy && state.selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
