package com.dps.setry.feature.activity.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.dps.setry.core.designsystem.api.SetryActivityRow
import com.dps.setry.core.designsystem.api.SetryAvatarSize
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryCharacter
import com.dps.setry.core.designsystem.api.SetryChip
import com.dps.setry.core.designsystem.api.SetryIcon
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.core.designsystem.api.SetryIconButtonStyle
import com.dps.setry.core.designsystem.api.SetryLoadingState
import com.dps.setry.core.designsystem.api.SetryMoneyTone
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetrySurfaceCard
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryTopBar
import com.dps.setry.domain.activity.api.ActivityEvent
import com.dps.setry.domain.activity.api.ActivityEventType
import com.dps.setry.domain.activity.api.ActivityExpenseRole
import com.dps.setry.domain.activity.api.ActivityFilter
import com.dps.setry.domain.activity.api.ActivityPayment
import com.dps.setry.domain.activity.api.ActivityPaymentStatus
import com.dps.setry.domain.activity.api.ActivityQuickFilter
import com.dps.setry.domain.activity.api.ActivityTarget
import com.dps.setry.domain.expense.api.SavedExpense
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Date

@Composable
internal fun ActivityScreen(
    state: ActivityUiState,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onEvent: (ActivityEvent) -> Unit,
    onSignIn: () -> Unit,
    onSetUp: () -> Unit,
    onPaymentAction: (ActivityEvent, Boolean) -> Unit = { _, _ -> },
    onQuick: (ActivityQuickFilter) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onApplyFilter: (ActivityFilter) -> Unit = {},
    countFor: (ActivityFilter) -> Int = { 0 },
) {
    var filterOpen by rememberSaveable { mutableStateOf(false) }
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bgCanvas)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.space20, vertical = spacing.space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.space12),
        ) {
            Text(
                text = stringResource(R.string.activity_title),
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
                style = SetryTheme.typography.headingL,
                color = c.textPrimary,
            )
            if (state.access == ActivityAccess.READY) {
                SetryIconButton(
                    icon = SetryIcon.Sliders,
                    contentDescription = stringResource(
                        if (state.filter.isEmpty) R.string.activity_filter else R.string.activity_filter_on,
                    ),
                    onClick = { filterOpen = true },
                    style = if (state.filter.isEmpty) SetryIconButtonStyle.Subtle else SetryIconButtonStyle.Primary,
                )
            }
        }
        ActivityFilterSheet(
            visible = filterOpen,
            initial = state.filter,
            people = state.people,
            countFor = countFor,
            onApply = {
                onApplyFilter(it)
                filterOpen = false
            },
            onDismiss = { filterOpen = false },
        )
        when (state.access) {
            ActivityAccess.RESOLVING -> SetryLoadingState(stringResource(R.string.activity_loading))
            ActivityAccess.SIGNED_OUT -> ActivityGate(
                stringResource(R.string.activity_signed_out),
                stringResource(R.string.activity_sign_in),
                onSignIn,
            )
            ActivityAccess.ACTIVATION_REQUIRED -> ActivityGate(
                stringResource(R.string.activity_activation_required),
                stringResource(R.string.activity_set_up),
                onSetUp,
            )
            ActivityAccess.UNAVAILABLE -> ActivityGate(
                stringResource(R.string.activity_unavailable),
                stringResource(R.string.activity_retry),
                onRefresh,
            )
            ActivityAccess.READY -> {
                QuickFilters(state.quick, onQuick)
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    ActivityTimeline(state, onLoadMore, onEvent, onPaymentAction, onClearFilters)
                }
            }
        }
    }
}

@Composable
private fun QuickFilters(selected: ActivityQuickFilter, onQuick: (ActivityQuickFilter) -> Unit) {
    val spacing = SetryTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.space20, vertical = spacing.space4),
        horizontalArrangement = Arrangement.spacedBy(spacing.space8),
    ) {
        ActivityQuickFilter.entries.forEach { chip ->
            SetryChip(
                text = stringResource(chip.label),
                selected = chip == selected,
                onClick = { onQuick(chip) },
            )
        }
    }
}

private val ActivityQuickFilter.label: Int
    get() = when (this) {
        ActivityQuickFilter.ALL -> R.string.activity_chip_all
        ActivityQuickFilter.YOU_PAID -> R.string.activity_chip_you_paid
        ActivityQuickFilter.YOU_OWE -> R.string.activity_chip_you_owe
        ActivityQuickFilter.SETTLED -> R.string.activity_chip_settled
    }

@Composable
private fun ActivityTimeline(
    state: ActivityUiState,
    onLoadMore: () -> Unit,
    onEvent: (ActivityEvent) -> Unit,
    onPaymentAction: (ActivityEvent, Boolean) -> Unit,
    onClearFilters: () -> Unit,
) {
    val spacing = SetryTheme.spacing
    val c = SetryTheme.colors
    val zone = remember { ZoneId.systemDefault() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = spacing.space20, end = spacing.space20, bottom = spacing.space24),
        verticalArrangement = Arrangement.spacedBy(spacing.space8),
    ) {
        if (state.offline || state.error != null || state.paymentActionFailed) item {
            Text(
                text = stringResource(
                    when {
                        state.offline -> R.string.activity_offline
                        state.paymentActionFailed -> R.string.activity_payment_action_failed
                        else -> R.string.activity_refresh_failed
                    },
                ),
                style = SetryTheme.typography.caption,
                color = c.textSecondary,
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.space8),
            )
        }
        when {
            state.feed.events.isEmpty() -> item { ActivityGate(stringResource(R.string.activity_empty), null, null) }
            state.visible.isEmpty() -> item {
                ActivityGate(
                    stringResource(R.string.activity_no_matches),
                    stringResource(R.string.activity_clear_filters),
                    onClearFilters,
                )
            }
            else -> state.visible
                .groupBy { Instant.ofEpochMilli(it.occurredAtEpochMillis).atZone(zone).toLocalDate() }
                .forEach { (day, events) ->
                    item(key = "day-$day") {
                        Text(
                            text = dayLabel(day, zone),
                            style = SetryTheme.typography.bodySmall,
                            color = c.textSecondary,
                            modifier = Modifier
                                .padding(top = spacing.space12, bottom = spacing.space4)
                                .semantics { heading() },
                        )
                    }
                    item(key = "card-$day") {
                        SetrySurfaceCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = spacing.space16, vertical = spacing.space4)) {
                                events.forEach { event ->
                                    ActivityNote(
                                        event = event,
                                        byYou = event.actor?.userId != null && event.actor?.userId == state.viewer,
                                        onEvent = onEvent,
                                        paymentBusy = event.id in state.busyPaymentEvents,
                                        onPaymentAction = onPaymentAction,
                                    )
                                }
                            }
                        }
                    }
                }
        }
        if (state.feed.nextCursor != null) item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onLoadMore)
                    .padding(spacing.space16),
                contentAlignment = Alignment.Center,
            ) {
                if (state.isLoadingMore) {
                    CircularProgressIndicator(color = c.actionPrimary)
                } else {
                    Text(stringResource(R.string.activity_load_more), style = SetryTheme.typography.body)
                }
            }
        }
    }
}

@Composable
private fun ActivityGate(message: String, action: String?, onAction: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(SetryTheme.spacing.space24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            message,
            style = SetryTheme.typography.body,
            color = SetryTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (action != null && onAction != null) {
            SetryPrimaryButton(action, onAction, modifier = Modifier.padding(top = SetryTheme.spacing.space16))
        }
    }
}

@Composable
private fun ActivityNote(
    event: ActivityEvent,
    byYou: Boolean,
    onEvent: (ActivityEvent) -> Unit,
    paymentBusy: Boolean,
    onPaymentAction: (ActivityEvent, Boolean) -> Unit,
) {
    val actionable = event.target !is ActivityTarget.Unavailable
    val actor = event.actor
    val involvement = event.expenseInvolvement
    val payment = event.payment
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(event.occurredAtEpochMillis))
    val detail = listOfNotNull(event.groupName, payment?.let { paymentDetail(it) }, time).joinToString(" · ")
    val (amount, tone) = when {
        involvement?.role == ActivityExpenseRole.LENT ->
            formatMoney(involvement.amountMinor, event.expenseCurrency) to SetryMoneyTone.Owed
        involvement?.role == ActivityExpenseRole.BORROWED ->
            formatMoney(involvement.amountMinor, event.expenseCurrency) to SetryMoneyTone.Owe
        payment != null -> formatMoney(payment.amountMinor, payment.currency) to SetryMoneyTone.Neutral
        else -> null to SetryMoneyTone.Neutral
    }
    Column {
        SetryActivityRow(
            text = eventCopy(event, byYou),
            character = SetryCharacter.forPerson(actor?.characterKey, actor?.userId?.value ?: event.id.value),
            detail = detail,
            amount = amount,
            tone = tone,
            onClick = if (actionable) ({ onEvent(event) }) else null,
        )
        // Only the note for the recording can be acted on; later notes describe the outcome.
        if (event.type == ActivityEventType.PAYMENT_RECORDED && payment?.canConfirm == true) {
            Row(
                // The card already pads the sides; line the buttons up with the text after the avatar.
                modifier = Modifier.padding(start = SetryAvatarSize.L + SetryTheme.spacing.space12, bottom = SetryTheme.spacing.space12),
                horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
            ) {
                SetryButton(
                    text = stringResource(R.string.activity_payment_confirm),
                    onClick = { onPaymentAction(event, true) },
                    size = SetryButtonSize.M,
                    enabled = !paymentBusy,
                )
                if (payment.canMarkNotReceived) {
                    SetryButton(
                        text = stringResource(R.string.activity_payment_reject),
                        onClick = { onPaymentAction(event, false) },
                        style = SetryButtonStyle.Secondary,
                        size = SetryButtonSize.M,
                        enabled = !paymentBusy,
                    )
                }
            }
        }
    }
}

@Composable
private fun eventCopy(event: ActivityEvent, byYou: Boolean): String = when (event.type) {
    ActivityEventType.EXPENSE_CREATED -> if (byYou) {
        stringResource(R.string.activity_expense_added_you, event.expenseTitle.orEmpty())
    } else event.actor?.let {
        stringResource(R.string.activity_expense_added, it.displayName, event.expenseTitle.orEmpty())
    } ?: stringResource(R.string.activity_expense_created, event.expenseTitle.orEmpty())
    ActivityEventType.FRIEND_REQUEST_RECEIVED -> stringResource(
        R.string.activity_request_received,
        event.actor?.displayName.orEmpty(),
    )
    ActivityEventType.FRIENDSHIP_CREATED -> stringResource(
        R.string.activity_friendship_created,
        event.actor?.displayName.orEmpty(),
    )
    ActivityEventType.PAYMENT_RECORDED -> stringResource(
        if (event.payment?.youPaid == true) R.string.activity_payment_recorded_you_paid
        else R.string.activity_payment_recorded_they_paid,
        event.actor?.displayName.orEmpty(),
    )
    ActivityEventType.PAYMENT_CONFIRMED -> stringResource(R.string.activity_payment_confirmed, event.actor?.displayName.orEmpty())
    ActivityEventType.PAYMENT_UNDONE -> stringResource(R.string.activity_payment_undone, event.actor?.displayName.orEmpty())
    ActivityEventType.PAYMENT_NOT_RECEIVED -> stringResource(
        R.string.activity_payment_not_received,
        event.actor?.displayName.orEmpty(),
    )
    ActivityEventType.GROUP_MEMBER_ADDED -> stringResource(
        R.string.activity_group_member_added,
        event.actor?.displayName.orEmpty(),
        event.groupName.orEmpty(),
    )
}

/** Method and status of a payment note; the amount is shown on the right. */
@Composable
private fun paymentDetail(payment: ActivityPayment): String? {
    val method = when (payment.method) {
        "CASH" -> stringResource(R.string.activity_payment_cash)
        "BANK_TRANSFER" -> stringResource(R.string.activity_payment_bank)
        else -> null
    }
    val status = when (payment.status) {
        ActivityPaymentStatus.CONFIRMED -> stringResource(R.string.activity_payment_status_confirmed)
        ActivityPaymentStatus.UNDONE -> stringResource(R.string.activity_payment_status_undone)
        ActivityPaymentStatus.NOT_RECEIVED -> stringResource(R.string.activity_payment_status_not_received)
        ActivityPaymentStatus.RECORDED -> null
    }
    return listOfNotNull(method, status).joinToString(" · ").ifEmpty { null }
}

@Composable
private fun dayLabel(day: LocalDate, zone: ZoneId): String = when (ChronoUnit.DAYS.between(day, LocalDate.now(zone))) {
    0L -> stringResource(R.string.activity_today)
    1L -> stringResource(R.string.activity_yesterday)
    else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date.from(day.atStartOfDay(zone).toInstant()))
}

@Composable
internal fun ExpenseDetailScreen(state: ExpenseDetailUiState, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SetryTopBar(
            title = stringResource(R.string.activity_expense_detail_title),
            onNavigationClick = onBack,
        )
        when {
            state.loading && state.expense == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.expense != null -> ExpenseSnapshot(state.expense)
            else -> ActivityGate(stringResource(R.string.activity_expense_unavailable), null, null)
        }
    }
}

@Composable
private fun ExpenseSnapshot(expense: SavedExpense) {
    val snapshot = expense.snapshot
    val names = snapshot.participants.associate { it.id to it.displayName }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(SetryTheme.spacing.space16),
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        item {
            Text(snapshot.title, style = SetryTheme.typography.screenTitle)
            Text(
                listOfNotNull(snapshot.transactionDate, formatMoney(snapshot.total.value, snapshot.currency)).joinToString(" · "),
                style = SetryTheme.typography.body,
                color = SetryTheme.colors.textSecondary,
            )
            Text(
                stringResource(R.string.activity_paid_by, names[snapshot.payerParticipantId].orEmpty()),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
        }
        item { SectionTitle(stringResource(R.string.activity_participants)) }
        items(snapshot.participantSummaries, key = { it.participantId }) { summary ->
            Column {
                Text(names[summary.participantId].orEmpty(), style = SetryTheme.typography.body)
                Text(
                    stringResource(
                        R.string.activity_participant_summary,
                        formatMoney(summary.baseShare.value, snapshot.currency),
                        formatMoney(summary.itemTotal.value, snapshot.currency),
                        formatMoney(summary.feeTotal.value, snapshot.currency),
                        formatMoney(summary.discountCredit.value, snapshot.currency),
                        formatMoney(summary.paid.value, snapshot.currency),
                        formatMoney(summary.totalShare.value, snapshot.currency),
                    ),
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        }
        item { SectionTitle(stringResource(R.string.activity_items)) }
        items(snapshot.items, key = { "item-${it.id}" }) { line ->
            Text(
                listOfNotNull(
                    line.label,
                    formatMoney(line.amount.value, snapshot.currency),
                    line.allocationMode,
                    line.shares.joinToString { "${names[it.participantId]} ${formatMoney(it.amount.value, snapshot.currency)}" },
                ).joinToString(" · "),
                style = SetryTheme.typography.body,
            )
        }
        items(snapshot.descriptiveItems, key = { "description-${it.id}" }) { line ->
            Text(
                listOfNotNull(
                    line.label,
                    line.quantity?.let { stringResource(R.string.activity_quantity, it) },
                ).joinToString(" · "),
                style = SetryTheme.typography.body,
            )
        }
        if (snapshot.baseShares.isNotEmpty()) item {
            Text(
                stringResource(R.string.activity_overall_split) + " · " +
                    snapshot.baseShares.joinToString { share ->
                        "${names[share.participantId]} ${formatMoney(share.amount.value, snapshot.currency)}"
                    },
                style = SetryTheme.typography.body,
            )
        }
        if (snapshot.fees.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.activity_fees_discounts)) }
            items(snapshot.fees, key = { "fee-${it.id}" }) { line ->
                Text(
                    listOfNotNull(
                        line.label,
                        formatMoney(line.amount.value, snapshot.currency),
                        line.allocationMode,
                        line.shares.joinToString { "${names[it.participantId]} ${formatMoney(it.amount.value, snapshot.currency)}" },
                    ).joinToString(" · "),
                    style = SetryTheme.typography.body,
                )
            }
        }
        item { SectionTitle(stringResource(R.string.activity_settlements)) }
        items(snapshot.settlements) { settlement ->
            Text(
                stringResource(
                    R.string.activity_settlement_row,
                    names[settlement.fromParticipantId].orEmpty(),
                    names[settlement.toParticipantId].orEmpty(),
                    formatMoney(settlement.amount.value, snapshot.currency),
                ),
                style = SetryTheme.typography.body,
            )
        }
    }
}

@Composable private fun SectionTitle(value: String) = Text(
    value,
    style = SetryTheme.typography.sectionTitle,
    modifier = Modifier.semantics { heading() },
)

private fun formatMoney(minor: Long, currencyCode: String?): String = runCatching {
    val currency = Currency.getInstance(currencyCode ?: "USD")
    val amount = BigDecimal.valueOf(minor).movePointLeft(currency.defaultFractionDigits.coerceAtLeast(0))
    NumberFormat.getCurrencyInstance().apply { this.currency = currency }.format(amount)
}.getOrElse { "$minor ${currencyCode.orEmpty()}" }
