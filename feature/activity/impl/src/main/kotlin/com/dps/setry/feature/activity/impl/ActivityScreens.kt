package com.dps.setry.feature.activity.impl

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dps.setry.core.designsystem.api.SetryButton
import com.dps.setry.core.designsystem.api.SetryButtonSize
import com.dps.setry.core.designsystem.api.SetryButtonStyle
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetryProfileAvatar
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetryTopBar
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.activity.api.ActivityEvent
import com.dps.setry.domain.activity.api.ActivityEventType
import com.dps.setry.domain.activity.api.ActivityPayment
import com.dps.setry.domain.activity.api.ActivityPaymentStatus
import com.dps.setry.domain.activity.api.ActivityTarget
import com.dps.setry.domain.expense.api.SavedExpense
import java.text.DateFormat
import java.text.NumberFormat
import java.math.BigDecimal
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
    loadActorAvatar: suspend (UserId) -> ByteArray?,
    onPaymentAction: (ActivityEvent, Boolean) -> Unit = { _, _ -> },
) {
    Column(Modifier.fillMaxSize()) {
        SetryTopBar(stringResource(R.string.activity_title))
        when (state.access) {
            ActivityAccess.RESOLVING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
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
            ActivityAccess.READY -> PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = SetryTheme.spacing.space24),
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
                            color = SetryTheme.colors.textSecondary,
                            modifier = Modifier.fillMaxWidth().padding(SetryTheme.spacing.space16),
                        )
                    }
                    if (state.feed.events.isEmpty()) item {
                        ActivityGate(stringResource(R.string.activity_empty), null, null)
                    } else {
                        val groups = state.feed.events.groupBy { dayLabel(it.occurredAtEpochMillis) }
                        groups.forEach { (day, events) ->
                            item(key = "day-$day") {
                                Text(
                                    day,
                                    style = SetryTheme.typography.caption,
                                    color = SetryTheme.colors.textSecondary,
                                    modifier = Modifier.padding(
                                        horizontal = SetryTheme.spacing.space16,
                                        vertical = SetryTheme.spacing.space12,
                                    ).semantics { heading() },
                                )
                            }
                            items(events, key = { it.id.value }) { event ->
                                ActivityRow(
                                    event = event,
                                    onEvent = onEvent,
                                    loadActorAvatar = loadActorAvatar,
                                    paymentBusy = event.id in state.busyPaymentEvents,
                                    onPaymentAction = onPaymentAction,
                                )
                            }
                        }
                    }
                    if (state.feed.nextCursor != null) item {
                        Box(
                            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onLoadMore)
                                .padding(SetryTheme.spacing.space16),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.isLoadingMore) CircularProgressIndicator(Modifier.size(20.dp))
                            else Text(stringResource(R.string.activity_load_more), style = SetryTheme.typography.body)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityGate(message: String, action: String?, onAction: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize().padding(SetryTheme.spacing.space24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, style = SetryTheme.typography.body, color = SetryTheme.colors.textSecondary)
        if (action != null && onAction != null) {
            SetryPrimaryButton(action, onAction, modifier = Modifier.padding(top = SetryTheme.spacing.space16))
        }
    }
}

@Composable
private fun ActivityRow(
    event: ActivityEvent,
    onEvent: (ActivityEvent) -> Unit,
    loadActorAvatar: suspend (UserId) -> ByteArray?,
    paymentBusy: Boolean = false,
    onPaymentAction: (ActivityEvent, Boolean) -> Unit = { _, _ -> },
) {
    val actionable = event.target !is ActivityTarget.Unavailable
    val actor = event.actor
    val avatarBytes by produceState<ByteArray?>(null, actor?.userId, actor?.avatarAvailable) {
        value = if (actor?.avatarAvailable == true) loadActorAvatar(actor.userId) else null
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(enabled = actionable, role = Role.Button) { onEvent(event) }
            .padding(horizontal = SetryTheme.spacing.space16, vertical = SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        SetryProfileAvatar(
            avatarBytes = avatarBytes,
            displayName = actor?.displayName ?: "Setry",
            contentDescription = "",
            modifier = Modifier.size(40.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(eventCopy(event), style = SetryTheme.typography.body, color = SetryTheme.colors.textPrimary)
            event.expenseAmountMinor?.let { amount ->
                Text(
                    listOfNotNull(event.expenseDate, formatMoney(amount, event.expenseCurrency)).joinToString(" · "),
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                )
            }
            event.payment?.let { payment -> PaymentNoteDetail(payment) }
            Text(
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(event.occurredAtEpochMillis)),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textTertiary,
            )
            val payment = event.payment
            // Only the note for the recording can be acted on; later notes describe the outcome.
            if (event.type == ActivityEventType.PAYMENT_RECORDED && payment?.canConfirm == true) {
                Row(
                    modifier = Modifier.padding(top = SetryTheme.spacing.space8),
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
        if (actionable) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
    HorizontalDivider(color = SetryTheme.colors.divider)
}

@Composable
private fun eventCopy(event: ActivityEvent): String = when (event.type) {
    ActivityEventType.EXPENSE_CREATED -> stringResource(R.string.activity_expense_created, event.expenseTitle.orEmpty())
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

@Composable
private fun PaymentNoteDetail(payment: ActivityPayment) {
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
    Text(
        listOfNotNull(formatMoney(payment.amountMinor, payment.currency), method, status).joinToString(" · "),
        style = SetryTheme.typography.caption,
        color = SetryTheme.colors.textSecondary,
    )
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

private fun dayLabel(epochMillis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMillis))
private fun formatMoney(minor: Long, currencyCode: String?): String = runCatching {
    val currency = Currency.getInstance(currencyCode ?: "USD")
    val amount = BigDecimal.valueOf(minor).movePointLeft(currency.defaultFractionDigits.coerceAtLeast(0))
    NumberFormat.getCurrencyInstance().apply { this.currency = currency }.format(amount)
}.getOrElse { "$minor ${currencyCode.orEmpty()}" }
