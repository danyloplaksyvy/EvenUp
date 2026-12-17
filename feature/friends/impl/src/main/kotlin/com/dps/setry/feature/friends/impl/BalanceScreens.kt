package com.dps.setry.feature.friends.impl

import com.dps.setry.core.designsystem.api.forUser
import java.util.Date
import java.text.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.dps.setry.core.designsystem.api.SetryAmountDisplay
import com.dps.setry.core.designsystem.api.SetryAmountTrailing
import com.dps.setry.core.designsystem.api.SetryBottomSheet
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCategory
import com.dps.setry.core.designsystem.api.SetryCategoryTile
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryCharacterArt
import com.dps.setry.core.designsystem.api.SetryCharacterAvatar
import com.dps.setry.core.designsystem.api.SetryChip
import com.dps.setry.core.designsystem.api.SetryEmptyState
import com.dps.setry.core.designsystem.api.SetryExpenseRow
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryIconImage
import com.dps.setry.core.designsystem.api.SetryIconSize
import com.dps.setry.core.designsystem.api.SetryListRow
import com.dps.setry.core.designsystem.api.SetryMoneyTone
import com.dps.setry.core.designsystem.api.SetryPersonRow
import com.dps.setry.core.designsystem.api.SetryPose
import com.dps.setry.core.designsystem.api.SetryRadio
import com.dps.setry.core.designsystem.api.SetryScene
import com.dps.setry.core.designsystem.api.SetrySectionHeader
import com.dps.setry.core.designsystem.api.SetryShareField
import com.dps.setry.core.designsystem.api.SetryStatus
import com.dps.setry.core.designsystem.api.SetryStatusPill
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.color
import com.dps.setry.domain.balance.api.BalanceDirection
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.BalanceFilter
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.PaymentAction
import com.dps.setry.domain.balance.api.PaymentDirection
import com.dps.setry.domain.balance.api.PaymentMethod
import com.dps.setry.domain.balance.api.PaymentStatus
import com.dps.setry.domain.balance.api.SettleAmountError
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

// Figma ui v2 › 19 Friends, 20 Friend you owe, 21 Settle up, 22 All square, 23 Friend owes you,
// 28 Friends first open.

internal fun formatMoney(minor: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = currencyDigits(currency)
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        runCatching { this.currency = Currency.getInstance(currency) }
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return format.format(BigDecimal.valueOf(minor, digits))
}

/** The friend's character, stable by account, with the matching tint behind it. */
@Composable
internal fun characterFor(userId: String): SetryCharacter = SetryCharacter.forUser(userId)

@Composable
internal fun FriendsListHeader(onInvite: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SetryTheme.spacing.space20, vertical = SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.friends_title),
            style = SetryTheme.typography.headingL,
            color = SetryTheme.colors.textPrimary,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        SetryIconButton(
            icon = SetryIcon.UserPlus,
            contentDescription = stringResource(R.string.balances_invite),
            onClick = onInvite,
            style = SetryIconButtonStyle.Primary,
        )
    }
}

@Composable
internal fun BalanceChips(filter: BalanceFilter, onFilter: (BalanceFilter) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = SetryTheme.spacing.space20, vertical = SetryTheme.spacing.space8),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
    ) {
        BalanceFilter.entries.forEach { option ->
            SetryChip(
                text = stringResource(option.label),
                selected = option == filter,
                onClick = { onFilter(option) },
            )
        }
    }
}

private val BalanceFilter.label: Int
    get() = when (this) {
        BalanceFilter.All -> R.string.balances_filter_all
        BalanceFilter.OweYou -> R.string.balances_filter_owe_you
        BalanceFilter.YouOwe -> R.string.balances_filter_you_owe
        BalanceFilter.Settled -> R.string.balances_filter_settled
    }

@Composable
internal fun FriendBalanceRow(row: FriendListRow, onClick: () -> Unit) {
    val profile = row.friend.profile
    val balance = row.balance
    SetryPersonRow(
        name = profile.displayName,
        character = characterFor(profile.userId.value),
        detail = balance?.lastExpenseTitle ?: "@${profile.username.value}",
        onClick = onClick,
        trailing = { BalanceTrailing(row.direction, balance) },
    )
}

@Composable
private fun BalanceTrailing(direction: BalanceDirection, balance: FriendBalance?) {
    val headline = balance?.headline()
    when {
        direction == BalanceDirection.Settled || headline == null ->
            SetryStatusPill(stringResource(R.string.balances_settled), SetryStatus.Settled)
        direction == BalanceDirection.OwesYou ->
            SetryAmountTrailing(stringResource(R.string.balances_owes_you), headline, SetryMoneyTone.Owed)
        direction == BalanceDirection.YouOwe ->
            SetryAmountTrailing(stringResource(R.string.balances_you_owe), headline, SetryMoneyTone.Owe)
        else -> Text(
            text = stringResource(R.string.balances_mixed),
            style = SetryTheme.typography.bodyM,
            color = SetryTheme.colors.textSecondary,
        )
    }
}

/** The converted total when known ("about" when converted), else the single currency amount. */
@Composable
private fun FriendBalance.headline(): String? {
    val total = total
    if (total != null && total.amountMinor != 0L) return total.label()
    val single = balances.singleOrNull() ?: return null
    return formatMoney(kotlin.math.abs(single.amountMinor), single.currency)
}

@Composable
private fun ConvertedTotal.label(): String {
    val money = formatMoney(kotlin.math.abs(amountMinor), currency)
    return if (approximate) stringResource(R.string.balances_approximate, money) else money
}

@Composable
internal fun FriendsFirstOpen(onInvite: () -> Unit, onFindContacts: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth()) {
        SetryEmptyState(
            scene = SetryScene.InviteFriends,
            title = stringResource(R.string.balances_first_title),
            body = stringResource(R.string.balances_first_body),
            actionLabel = stringResource(R.string.balances_first_share),
            onAction = onInvite,
            actionIcon = SetryIcon.Link,
        )
        if (onFindContacts != null) {
            SetryButton(
                text = stringResource(R.string.balances_first_contacts),
                onClick = onFindContacts,
                style = SetryButtonStyle.Text,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Friend detail

@Composable
internal fun FriendDetailScreen(
    profile: FriendProfileUiState,
    balance: FriendBalanceDetailUiState,
    onBack: () -> Unit,
    onAddExpense: (startNew: Boolean) -> Unit,
    onSettleUp: (PaymentDirection) -> Unit,
    onPaymentAction: (String, PaymentAction) -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
    onRemind: () -> Unit = {},
    nowEpochMillis: Long = System.currentTimeMillis(),
) {
    val c = SetryTheme.colors
    val ledger = balance.ledger
    val friendId = ledger?.friend?.userId?.value ?: profile.friend?.profile?.userId?.value.orEmpty()
    val name = ledger?.friend?.displayName ?: profile.friend?.profile?.displayName.orEmpty()
    val character = characterFor(friendId)
    val tint = c.characterTints[character.ordinal % c.characterTints.size]
    var menuOpen by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var chooseExpense by remember { mutableStateOf(false) }
    val addExpense = { if (profile.hasExpenseDraft) chooseExpense = true else onAddExpense(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .verticalScroll(rememberScrollState()),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(tint)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SetryTheme.spacing.space20, vertical = SetryTheme.spacing.space8),
            ) {
                SetryIconButton(
                    icon = SetryIcon.ArrowLeft,
                    contentDescription = stringResource(R.string.balance_detail_back),
                    onClick = onBack,
                    style = SetryIconButtonStyle.Subtle,
                )
                Box(Modifier.weight(1f))
                Box {
                    SetryIconButton(
                        icon = SetryIcon.More,
                        contentDescription = stringResource(R.string.balance_detail_more),
                        onClick = { menuOpen = true },
                        style = SetryIconButtonStyle.Subtle,
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.friends_remove)) },
                            onClick = { menuOpen = false; confirmRemove = true },
                            enabled = !profile.busy,
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.friends_block), color = c.statusDanger) },
                            onClick = { menuOpen = false; confirmBlock = true },
                            enabled = !profile.busy,
                        )
                    }
                }
            }
            SetryCharacterArt(
                character = character,
                pose = SetryPose.Wave,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(top = SetryTheme.spacing.space48)
                    .fillMaxWidth(ART_WIDTH_FRACTION),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = SetryTheme.spacing.space20, vertical = SetryTheme.spacing.space24),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = name, style = SetryTheme.typography.headingM, color = c.textPrimary, textAlign = TextAlign.Center)
            BalanceHeadline(balance)
            DetailActions(balance, addExpense, onSettleUp)
            ReminderAction(balance, nowEpochMillis, onRemind)
            profile.error?.let { Text(stringResource(R.string.friends_profile_unavailable), style = SetryTheme.typography.captionRegular, color = c.statusDanger) }
            if (balance.failure != null && ledger == null) {
                Text(stringResource(R.string.balance_detail_unavailable), style = SetryTheme.typography.bodyM, color = c.textSecondary)
                SetryButton(stringResource(R.string.balance_detail_retry), onClick = onRetry, style = SetryButtonStyle.Secondary)
            }
            if (balance.sections.whatItsFor.isNotEmpty()) {
                LedgerSection(stringResource(R.string.balance_detail_what_for), balance.sections.whatItsFor, name, balance.busyPaymentId, onPaymentAction)
            }
            if (balance.sections.earlier.isNotEmpty()) {
                LedgerSection(stringResource(R.string.balance_detail_earlier), balance.sections.earlier, name, balance.busyPaymentId, onPaymentAction)
            }
        }
    }
    if (confirmRemove || confirmBlock) {
        val removing = confirmRemove
        AlertDialog(
            onDismissRequest = { confirmRemove = false; confirmBlock = false },
            title = { Text(stringResource(if (removing) R.string.friends_remove_confirm_title else R.string.friends_block_confirm_title)) },
            text = { Text(stringResource(if (removing) R.string.friends_remove_confirm_body else R.string.friends_block_confirm_body)) },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false; confirmBlock = false }) { Text(stringResource(R.string.friends_close)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    confirmBlock = false
                    if (removing) onRemove() else onBlock()
                }) { Text(stringResource(R.string.friends_confirm)) }
            },
        )
    }
    if (chooseExpense) {
        AlertDialog(
            onDismissRequest = { chooseExpense = false },
            title = { Text(stringResource(R.string.friends_expense_choice_title)) },
            text = { Text(stringResource(R.string.friends_expense_choice_body)) },
            dismissButton = { TextButton(onClick = { chooseExpense = false }) { Text(stringResource(R.string.friends_close)) } },
            confirmButton = {
                Row {
                    TextButton(onClick = { chooseExpense = false; onAddExpense(false) }) {
                        Text(stringResource(R.string.friends_add_current_expense))
                    }
                    TextButton(onClick = { chooseExpense = false; onAddExpense(true) }) {
                        Text(stringResource(R.string.friends_start_new_expense))
                    }
                }
            },
        )
    }
}

@Composable
private fun BalanceHeadline(state: FriendBalanceDetailUiState) {
    val ledger = state.ledger ?: return
    val c = SetryTheme.colors
    val total = ledger.total
    val amounts = ledger.balances
    val (label, tone) = when (state.direction) {
        BalanceDirection.OwesYou -> stringResource(R.string.balance_detail_owes_you) to SetryMoneyTone.Owed
        BalanceDirection.YouOwe -> stringResource(R.string.balance_detail_you_owe) to SetryMoneyTone.Owe
        BalanceDirection.Settled -> {
            Text(stringResource(R.string.balance_detail_settled), style = SetryTheme.typography.bodyL, color = c.textSecondary)
            return
        }
        BalanceDirection.Mixed -> "" to SetryMoneyTone.Neutral
    }
    val headline = when {
        total != null -> total.label()
        else -> amounts.joinToString(" · ") { formatMoney(kotlin.math.abs(it.amountMinor), it.currency) }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        if (label.isNotEmpty()) Text(label, style = SetryTheme.typography.bodyL, color = c.textSecondary)
        Text(headline, style = SetryTheme.typography.headingL, color = tone.color())
    }
    // When several currencies make up the total, list them so nothing hides behind conversion.
    if (amounts.size > 1 || (total?.approximate == true && amounts.isNotEmpty())) {
        val owesYou = stringResource(R.string.balances_owes_you)
        val youOwe = stringResource(R.string.balances_you_owe)
        Text(
            text = stringResource(
                R.string.balance_detail_other_currencies,
                amounts.joinToString(" · ") { formatSigned(it, owesYou, youOwe) },
            ),
            style = SetryTheme.typography.bodyM,
            color = c.textSecondary,
        )
    }
}

private fun formatSigned(amount: CurrencyAmount, owesYou: String, youOwe: String): String {
    val money = formatMoney(kotlin.math.abs(amount.amountMinor), amount.currency)
    return if (amount.amountMinor > 0) "$owesYou $money" else "$youOwe $money"
}

@Composable
private fun DetailActions(
    state: FriendBalanceDetailUiState,
    onAddExpense: () -> Unit,
    onSettleUp: (PaymentDirection) -> Unit,
) {
    val balances = state.ledger?.balances.orEmpty()
    val youOweSome = balances.any { it.amountMinor < 0 }
    val theyOweSome = balances.any { it.amountMinor > 0 }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        when {
            youOweSome -> SetryButton(
                text = stringResource(R.string.balance_detail_settle_up),
                onClick = { onSettleUp(PaymentDirection.YouPaid) },
                modifier = Modifier.weight(1f),
            )
            theyOweSome -> SetryButton(
                text = stringResource(R.string.balance_detail_mark_paid),
                onClick = { onSettleUp(PaymentDirection.TheyPaid) },
                modifier = Modifier.weight(1f),
            )
        }
        SetryButton(
            text = stringResource(R.string.balance_detail_add_expense),
            onClick = onAddExpense,
            style = if (youOweSome || theyOweSome) SetryButtonStyle.Secondary else SetryButtonStyle.Primary,
            modifier = Modifier.weight(1f),
        )
    }
    // Both directions at once (different currencies): offer the other one too.
    if (youOweSome && theyOweSome) {
        SetryButton(
            text = stringResource(R.string.balance_detail_mark_paid),
            onClick = { onSettleUp(PaymentDirection.TheyPaid) },
            style = SetryButtonStyle.Text,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * "Send a reminder" (push only, never automatic): shown when the friend owes you; after one is
 * sent, says when the next may go.
 */
@Composable
private fun ReminderAction(state: FriendBalanceDetailUiState, nowEpochMillis: Long, onRemind: () -> Unit) {
    val ledger = state.ledger ?: return
    if (!ledger.friendOwesYou) return
    val c = SetryTheme.colors
    val next = ledger.nextReminderAtEpochMillis
    when {
        state.canRemind(nowEpochMillis) -> SetryButton(
            text = stringResource(R.string.balance_detail_remind),
            onClick = onRemind,
            style = SetryButtonStyle.Text,
            enabled = !state.reminderBusy,
            leadingIcon = SetryIcon.Bell,
            modifier = Modifier.fillMaxWidth(),
        )
        next != null -> Text(
            text = stringResource(
                if (state.reminderSent) R.string.balance_detail_reminded_now else R.string.balance_detail_reminded,
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(next)),
            ),
            style = SetryTheme.typography.captionRegular,
            color = c.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
    state.reminderFailure?.takeIf { it != BalanceFailure.RateLimited }?.let {
        Text(
            stringResource(if (it == BalanceFailure.Offline) R.string.balance_detail_remind_offline else R.string.balance_detail_remind_failed),
            style = SetryTheme.typography.captionRegular,
            color = c.statusDanger,
        )
    }
}

@Composable
private fun LedgerSection(
    title: String,
    entries: List<LedgerEntry>,
    friendName: String,
    busyPaymentId: String?,
    onPaymentAction: (String, PaymentAction) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
        SetrySectionHeader(title)
        SetrySurfaceCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = SetryTheme.spacing.space16)) {
                entries.forEach { entry ->
                    when (entry) {
                        is LedgerEntry.Expense -> ExpenseEntry(entry)
                        is LedgerEntry.Payment -> PaymentEntry(entry, friendName, entry.id == busyPaymentId, onPaymentAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpenseEntry(entry: LedgerEntry.Expense) {
    val money = formatMoney(kotlin.math.abs(entry.amountMinor), entry.currency)
    SetryExpenseRow(
        title = entry.title,
        category = SetryCategory.Other,
        detail = entry.date?.let(::formatDate) ?: formatDate(entry.occurredAtEpochMillis),
        trailing = {
            if (entry.amountMinor >= 0) {
                SetryAmountTrailing(stringResource(R.string.balance_detail_you_lent), money, SetryMoneyTone.Owed)
            } else {
                SetryAmountTrailing(stringResource(R.string.balances_you_owe), money, SetryMoneyTone.Owe)
            }
        },
    )
}

@Composable
private fun PaymentEntry(
    entry: LedgerEntry.Payment,
    friendName: String,
    busy: Boolean,
    onPaymentAction: (String, PaymentAction) -> Unit,
) {
    val money = formatMoney(entry.amountMinor, entry.currency)
    val title = if (entry.direction == PaymentDirection.YouPaid) {
        stringResource(R.string.balance_detail_you_settled, money)
    } else {
        stringResource(R.string.balance_detail_they_settled, friendName.substringBefore(' '), money)
    }
    val method = stringResource(if (entry.method == PaymentMethod.Cash) R.string.balance_detail_cash else R.string.balance_detail_bank)
    val status = when (entry.status) {
        PaymentStatus.Undone -> stringResource(R.string.balance_detail_undone)
        PaymentStatus.NotReceived -> stringResource(R.string.balance_detail_not_received)
        PaymentStatus.Recorded -> if (entry.recordedByYou) stringResource(R.string.balance_detail_waiting, friendName.substringBefore(' ')) else null
        PaymentStatus.Confirmed -> null
    }
    Column {
        SetryListRow(
            title = title,
            detail = listOfNotNull(formatDate(entry.occurredAtEpochMillis), method, status).joinToString(" · "),
            leading = {
                Box(
                    modifier = Modifier
                        .background(SetryTheme.colors.bgSubtle, SetryTheme.shapes.small)
                        .padding(SetryTheme.spacing.space12),
                ) {
                    SetryIconImage(SetryIcon.Check, contentDescription = null, modifier = Modifier.size(SetryIconSize.M), tint = SetryTheme.colors.textSecondary)
                }
            },
        )
        // A payment the friend recorded and that is still open can be confirmed or, if you were
        // meant to receive it, marked "Not received".
        if (entry.status == PaymentStatus.Recorded && !entry.recordedByYou) {
            Row(horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
                SetryButton(
                    text = stringResource(R.string.balance_detail_confirm),
                    onClick = { onPaymentAction(entry.id, PaymentAction.Confirm) },
                    size = SetryButtonSize.M,
                    enabled = !busy,
                )
                if (entry.direction == PaymentDirection.TheyPaid) {
                    SetryButton(
                        text = stringResource(R.string.balance_detail_reject),
                        onClick = { onPaymentAction(entry.id, PaymentAction.NotReceived) },
                        size = SetryButtonSize.M,
                        style = SetryButtonStyle.Secondary,
                        enabled = !busy,
                    )
                }
            }
        }
    }
}

private fun formatDate(epochMillis: Long): String =
    DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()).format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

private fun formatDate(isoDate: String): String =
    runCatching { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()).format(java.time.LocalDate.parse(isoDate)) }.getOrDefault(isoDate)

private const val ART_WIDTH_FRACTION = 0.5f

// ---------------------------------------------------------------------------------------------
// Settle up and All square

@Composable
internal fun SettleUpSheet(
    state: SettleUpSheetState,
    friendName: String,
    friendId: String,
    onSelectOption: (Int) -> Unit,
    onEditAmount: () -> Unit,
    onAmountChange: (String) -> Unit,
    onMethod: (PaymentMethod) -> Unit,
    onRecord: () -> Unit,
    onDismiss: () -> Unit,
) {
    val option = state.option
    val youPay = option.direction == PaymentDirection.YouPaid
    val firstName = friendName.substringBefore(' ')
    val amountMinor = state.amountText.toMinor(option.currency)
    val amountLabel = formatMoney(amountMinor, option.currency)
    SetryBottomSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = stringResource(if (youPay) R.string.settle_title else R.string.settle_title_mark_paid, firstName),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val you = SetryCharacter.Clover
            val them = characterFor(friendId)
            SetryCharacterAvatar(if (youPay) you else them)
            SetryIconImage(SetryIcon.ArrowOut, contentDescription = null, modifier = Modifier.size(SetryIconSize.M), tint = SetryTheme.colors.textSecondary)
            SetryCharacterAvatar(if (youPay) them else you)
        }
        SetryAmountDisplay(text = amountLabel, accessibilityLabel = amountLabel)
        Text(
            text = if (amountMinor == option.maxMinor) {
                stringResource(R.string.settle_full_balance)
            } else {
                stringResource(R.string.settle_part_balance, formatMoney(option.maxMinor, option.currency))
            },
            style = SetryTheme.typography.bodyM,
            color = SetryTheme.colors.textSecondary,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        if (state.options.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
                state.options.forEachIndexed { index, item ->
                    SetryChip(text = item.currency, selected = index == state.selected, onClick = { onSelectOption(index) })
                }
            }
        }
        if (state.editingAmount) {
            SetryShareField(
                value = state.amountText,
                onValueChange = onAmountChange,
                accessibilityLabel = stringResource(R.string.settle_amount_field),
                prefix = option.currency + " ",
                error = state.amountError != null,
            )
        } else {
            SetryButton(
                text = stringResource(R.string.settle_edit_amount),
                onClick = onEditAmount,
                style = SetryButtonStyle.Text,
                size = SetryButtonSize.M,
            )
        }
        state.amountError?.let { error ->
            Text(
                text = stringResource(if (error == SettleAmountError.NotPositive) R.string.settle_error_positive else R.string.settle_error_too_much),
                style = SetryTheme.typography.captionRegular,
                color = SetryTheme.colors.statusDanger,
            )
        }
        Text(
            text = stringResource(if (youPay) R.string.settle_how_you_paid else R.string.settle_how_they_paid),
            style = SetryTheme.typography.bodyLStrong,
            color = SetryTheme.colors.textPrimary,
        )
        MethodOption(SetryIcon.Cash, R.string.settle_cash, R.string.settle_cash_detail, state.method == PaymentMethod.Cash) {
            onMethod(PaymentMethod.Cash)
        }
        MethodOption(SetryIcon.Bank, R.string.settle_bank, R.string.settle_bank_detail, state.method == PaymentMethod.BankTransfer) {
            onMethod(PaymentMethod.BankTransfer)
        }
        Text(
            text = stringResource(R.string.settle_note),
            style = SetryTheme.typography.captionRegular,
            color = SetryTheme.colors.textSecondary,
        )
        state.failure?.let { failure ->
            Text(
                text = stringResource(if (failure == BalanceFailure.Offline) R.string.settle_error_offline else R.string.settle_error_failed),
                style = SetryTheme.typography.captionRegular,
                color = SetryTheme.colors.statusDanger,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        SetryButton(
            text = stringResource(R.string.settle_record, amountLabel),
            onClick = onRecord,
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
internal fun AllSquareScreen(
    state: AllSquareState,
    friendName: String,
    friendId: String,
    onDone: () -> Unit,
    onUndo: () -> Unit,
) {
    val c = SetryTheme.colors
    val payment = state.payment
    val firstName = friendName.substringBefore(' ')
    val money = formatMoney(payment.amountMinor, payment.currency)
    val method = stringResource(if (payment.method == PaymentMethod.Cash) R.string.square_method_cash else R.string.square_method_bank)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.stageYellow),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = SetryTheme.spacing.space20),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Bottom,
        ) {
            SetryCharacterArt(characterFor(friendId), SetryPose.Cheer, modifier = Modifier.weight(1f))
            SetryCharacterArt(SetryCharacter.Clover, SetryPose.Cheer, modifier = Modifier.weight(1f))
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.bgSurface, SetryTheme.shapes.bottomSheet)
                .navigationBarsPadding()
                .padding(SetryTheme.spacing.space24),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
        ) {
            Text(
                text = if (state.remainingMinor == 0L) stringResource(R.string.square_title, firstName) else stringResource(R.string.square_partial_title),
                style = SetryTheme.typography.displayTitle,
                color = c.textPrimary,
                modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
            )
            val body = if (payment.direction == PaymentDirection.YouPaid) {
                stringResource(R.string.square_body_you_paid, money, method, firstName)
            } else {
                stringResource(R.string.square_body_they_paid, money, method, firstName)
            }
            val left = if (state.remainingMinor > 0) " " + stringResource(R.string.square_left, formatMoney(state.remainingMinor, payment.currency)) else ""
            Text(text = body + left, style = SetryTheme.typography.bodyL, color = c.textSecondary)
            state.failure?.let {
                Text(stringResource(R.string.square_undo_failed), style = SetryTheme.typography.captionRegular, color = c.statusDanger)
            }
            SetryButton(stringResource(R.string.square_done), onClick = onDone, modifier = Modifier.fillMaxWidth())
            SetryButton(
                text = stringResource(R.string.square_undo),
                onClick = onUndo,
                style = SetryButtonStyle.Text,
                enabled = !state.undoing,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
