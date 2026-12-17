package com.dps.setry.feature.friends.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.balance.api.resolveDisplayCurrency
import com.dps.setry.domain.balance.api.BalanceDirection
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.BalanceFilter
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.BalancesOverview
import com.dps.setry.domain.balance.api.FilterFriendBalancesUseCase
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.FriendLedger
import com.dps.setry.domain.balance.api.LedgerSections
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.PaymentAction
import com.dps.setry.domain.balance.api.PaymentDirection
import com.dps.setry.domain.balance.api.PaymentMethod
import com.dps.setry.domain.balance.api.RecordPaymentCommand
import com.dps.setry.domain.balance.api.SettleAmountError
import com.dps.setry.domain.balance.api.SettleOption
import com.dps.setry.domain.balance.api.SettleUpUseCase
import com.dps.setry.domain.balance.api.SplitLedgerUseCase
import com.dps.setry.domain.social.api.Friend
import java.math.BigDecimal
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The user's default currency for converted totals: the one they last used, else the locale's. */
internal suspend fun AiExpensePreferencesRepository.displayCurrency(): String =
    resolveDisplayCurrency(getDefaultCurrency(), Locale.getDefault())

data class FriendBalancesUiState(
    val overview: BalancesOverview? = null,
    val filter: BalanceFilter = BalanceFilter.All,
    val isLoading: Boolean = false,
    val failure: BalanceFailure? = null,
)

/** One friend row on the v2 Friends list. */
data class FriendListRow(
    val friend: Friend,
    val balance: FriendBalance?,
    val direction: BalanceDirection,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class FriendBalancesViewModel(
    private val accounts: AccountRepository,
    private val balances: BalanceRepository,
    private val preferences: AiExpensePreferencesRepository,
    private val filterBalances: FilterFriendBalancesUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(FriendBalancesUiState())
    val state: StateFlow<FriendBalancesUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            accounts.observeSession()
                .map { it.ownerUserId() }
                .filterNotNull()
                .flatMapLatest { owner -> balances.observeOverview(owner) }
                .collect { overview -> mutableState.update { it.copy(overview = overview) } }
        }
        refresh()
    }

    fun setFilter(filter: BalanceFilter) = mutableState.update { it.copy(filter = filter) }

    fun refresh() {
        viewModelScope.launch {
            val owner = accounts.observeSession().map { it.ownerUserId() }.first() ?: return@launch
            mutableState.update { it.copy(isLoading = true) }
            val result = balances.refresh(owner, preferences.displayCurrency())
            mutableState.update {
                it.copy(isLoading = false, failure = (result as? BalanceResult.Failure)?.reason)
            }
        }
    }

    /** Friends in list order, with their balance, after the chip is applied. */
    fun rows(friends: List<Friend>, state: FriendBalancesUiState): List<FriendListRow> {
        val byId = state.overview?.friends.orEmpty().associateBy { it.friend.userId }
        val withBalance = friends.mapNotNull { friend -> byId[friend.profile.userId] }
        val visible = filterBalances(withBalance, state.filter, query = "").map { it.friend.userId }.toSet()
        return friends.mapNotNull { friend ->
            val balance = byId[friend.profile.userId]
            val direction = balance?.let(filterBalances::direction) ?: BalanceDirection.Settled
            val shown = when {
                state.filter == BalanceFilter.All -> true
                balance == null -> state.filter == BalanceFilter.Settled
                else -> friend.profile.userId in visible
            }
            if (shown) FriendListRow(friend, balance, direction) else null
        }
    }
}

/** Settle up sheet (Figma ui v2 › 21). */
data class SettleUpSheetState(
    val options: List<SettleOption>,
    val selected: Int = 0,
    val amountText: String,
    val method: PaymentMethod = PaymentMethod.Cash,
    val editingAmount: Boolean = false,
    val busy: Boolean = false,
    val amountError: SettleAmountError? = null,
    val failure: BalanceFailure? = null,
) {
    val option: SettleOption get() = options[selected]
}

/** All square (Figma ui v2 › 22), or the partial version when some is still owed. */
data class AllSquareState(
    val payment: LedgerEntry.Payment,
    val remainingMinor: Long,
    val undoing: Boolean = false,
    val failure: BalanceFailure? = null,
)

data class FriendBalanceDetailUiState(
    val ledger: FriendLedger? = null,
    val sections: LedgerSections = LedgerSections(emptyList(), emptyList()),
    val direction: BalanceDirection = BalanceDirection.Settled,
    val isLoading: Boolean = true,
    val failure: BalanceFailure? = null,
    val settle: SettleUpSheetState? = null,
    val allSquare: AllSquareState? = null,
    val busyPaymentId: String? = null,
    val reminderBusy: Boolean = false,
    /** True right after this screen sent a reminder. */
    val reminderSent: Boolean = false,
    val reminderFailure: BalanceFailure? = null,
) {
    /** A reminder can be sent now: the friend owes you and none was sent in the last day. */
    fun canRemind(nowEpochMillis: Long): Boolean {
        val ledger = ledger ?: return false
        val next = ledger.nextReminderAtEpochMillis
        return ledger.friendOwesYou && (next == null || next <= nowEpochMillis)
    }
}

internal class FriendBalanceDetailViewModel(
    private val friendId: UserId,
    private val accounts: AccountRepository,
    private val balances: BalanceRepository,
    private val preferences: AiExpensePreferencesRepository,
    private val filterBalances: FilterFriendBalancesUseCase,
    private val splitLedger: SplitLedgerUseCase,
    private val settleUp: SettleUpUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(FriendBalanceDetailUiState())
    val state: StateFlow<FriendBalanceDetailUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val owner = owner() ?: return@launch
            when (val result = balances.ledger(owner, friendId, preferences.displayCurrency())) {
                is BalanceResult.Success -> {
                    val ledger = result.value
                    val asFriendBalance = FriendBalance(ledger.friend, null, ledger.balances, ledger.total)
                    mutableState.update {
                        it.copy(
                            ledger = ledger,
                            sections = splitLedger(ledger.entries, ledger.balances),
                            direction = filterBalances.direction(asFriendBalance),
                            isLoading = false,
                            failure = null,
                        )
                    }
                }
                is BalanceResult.Failure -> mutableState.update { it.copy(isLoading = false, failure = result.reason) }
            }
        }
    }

    /** Opens Settle up for one direction: [PaymentDirection.YouPaid] to pay, TheyPaid to mark as paid. */
    fun openSettleUp(direction: PaymentDirection) {
        val ledger = state.value.ledger ?: return
        val options = settleUp.options(ledger.balances, ledger.displayCurrency).filter { it.direction == direction }
        val first = options.firstOrNull() ?: return
        mutableState.update {
            it.copy(settle = SettleUpSheetState(options = options, amountText = first.maxMinor.toInput(first.currency)))
        }
    }

    fun dismissSettleUp() = mutableState.update { it.copy(settle = null) }

    fun selectOption(index: Int) = updateSheet { sheet ->
        val option = sheet.options.getOrNull(index) ?: return@updateSheet sheet
        sheet.copy(selected = index, amountText = option.maxMinor.toInput(option.currency), amountError = null)
    }

    fun editAmount() = updateSheet { it.copy(editingAmount = true) }

    fun amountChanged(text: String) = updateSheet { sheet ->
        val digits = currencyDigits(sheet.option.currency)
        val cleaned = text.replace(',', '.').filter { it.isDigit() || it == '.' }
        val valid = cleaned.count { it == '.' } <= 1 &&
            (digits > 0 || '.' !in cleaned) &&
            cleaned.substringAfter('.', "").length <= digits &&
            cleaned.substringBefore('.').length <= MAX_WHOLE_DIGITS
        if (valid) sheet.copy(amountText = cleaned, amountError = null) else sheet
    }

    fun methodSelected(method: PaymentMethod) = updateSheet { it.copy(method = method) }

    fun record() {
        val sheet = state.value.settle ?: return
        if (sheet.busy) return
        val amount = sheet.amountText.toMinor(sheet.option.currency)
        settleUp.validate(sheet.option, amount)?.let { error ->
            updateSheet { it.copy(amountError = error) }
            return
        }
        updateSheet { it.copy(busy = true, failure = null) }
        viewModelScope.launch {
            val owner = owner() ?: return@launch
            val command = RecordPaymentCommand(
                friendUserId = friendId,
                direction = sheet.option.direction,
                amountMinor = amount,
                currency = sheet.option.currency,
                method = sheet.method,
                displayCurrency = state.value.ledger?.displayCurrency,
            )
            when (val result = balances.recordPayment(owner, command)) {
                is BalanceResult.Success -> {
                    mutableState.update {
                        it.copy(settle = null, allSquare = AllSquareState(result.value, sheet.option.maxMinor - amount))
                    }
                    afterChange(owner)
                }
                is BalanceResult.Failure -> updateSheet { it.copy(busy = false, failure = result.reason) }
            }
        }
    }

    /** Undo from All square: only the person who recorded the payment can do this. */
    fun undoRecorded() {
        val square = state.value.allSquare ?: return
        if (square.undoing) return
        mutableState.update { it.copy(allSquare = square.copy(undoing = true, failure = null)) }
        viewModelScope.launch {
            val owner = owner() ?: return@launch
            when (val result = balances.changePayment(owner, square.payment.id, PaymentAction.Undo)) {
                is BalanceResult.Success -> {
                    mutableState.update { it.copy(allSquare = null) }
                    afterChange(owner)
                }
                is BalanceResult.Failure -> mutableState.update {
                    it.copy(allSquare = square.copy(undoing = false, failure = result.reason))
                }
            }
        }
    }

    fun dismissAllSquare() = mutableState.update { it.copy(allSquare = null) }

    /** Confirm or reject a payment the friend recorded, or undo one you recorded. */
    fun changePayment(paymentId: String, action: PaymentAction) {
        if (state.value.busyPaymentId != null) return
        mutableState.update { it.copy(busyPaymentId = paymentId) }
        viewModelScope.launch {
            val owner = owner() ?: return@launch
            val result = balances.changePayment(owner, paymentId, action)
            mutableState.update { it.copy(busyPaymentId = null, failure = (result as? BalanceResult.Failure)?.reason) }
            afterChange(owner)
        }
    }

    fun sendReminder() {
        val current = state.value
        if (current.reminderBusy || current.ledger?.friendOwesYou != true) return
        mutableState.update { it.copy(reminderBusy = true, reminderFailure = null) }
        viewModelScope.launch {
            val owner = owner() ?: return@launch
            when (val result = balances.sendReminder(owner, friendId)) {
                is BalanceResult.Success -> mutableState.update {
                    it.copy(
                        reminderBusy = false,
                        reminderSent = true,
                        ledger = it.ledger?.copy(nextReminderAtEpochMillis = result.value),
                    )
                }
                is BalanceResult.Failure -> {
                    mutableState.update { it.copy(reminderBusy = false, reminderFailure = result.reason) }
                    // Already reminded (perhaps from another device) or settled: show the real state.
                    if (result.reason == BalanceFailure.RateLimited || result.reason == BalanceFailure.NothingOwed) load()
                }
            }
        }
    }

    private suspend fun afterChange(owner: UserId) {
        load()
        balances.refresh(owner, preferences.displayCurrency())
    }

    private fun updateSheet(change: (SettleUpSheetState) -> SettleUpSheetState) =
        mutableState.update { state -> state.settle?.let { state.copy(settle = change(it)) } ?: state }

    private suspend fun owner(): UserId? = accounts.observeSession().map { it.ownerUserId() }.first()

    companion object {
        private const val MAX_WHOLE_DIGITS = 9
    }
}

internal fun currencyDigits(currency: String): Int =
    runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrNull()?.takeIf { it >= 0 } ?: 2

/** "24.00" for 2400 USD minor units; the shape the amount field edits. */
internal fun Long.toInput(currency: String): String = BigDecimal.valueOf(this, currencyDigits(currency)).toPlainString()

internal fun String.toMinor(currency: String): Long {
    if (isEmpty() || this == ".") return 0
    return runCatching { BigDecimal(this).movePointRight(currencyDigits(currency)).longValueExact() }.getOrDefault(0)
}
