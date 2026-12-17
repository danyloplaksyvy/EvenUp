package com.dps.setry.feature.groups.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.PaymentAction
import com.dps.setry.domain.balance.api.PaymentMethod
import com.dps.setry.domain.balance.api.RecordPaymentCommand
import com.dps.setry.domain.balance.api.SettleAmountError
import com.dps.setry.domain.balance.api.SettleOption
import com.dps.setry.domain.balance.api.SettleUpUseCase
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupFailure
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupResult
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.MemberBalance
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import java.math.BigDecimal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class GroupTab { Expenses, Balances }

/** Settle up inside a group (Figma ui v2 › 21, reached from 17): with one member. */
internal data class GroupSettleState(
    val member: MemberBalance,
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

internal data class AddPeopleState(
    val candidates: List<Friend> = emptyList(),
    val selected: Set<UserId> = emptySet(),
    val busy: Boolean = false,
    val failure: GroupFailure? = null,
)

internal data class GroupDetailUiState(
    val isLoading: Boolean = true,
    val detail: GroupDetail? = null,
    val standing: GroupStanding? = null,
    /** "Your balances": people who owe you first, then people you owe. Nonzero only. */
    val yourBalances: List<MemberBalance> = emptyList(),
    val failure: GroupFailure? = null,
    val tab: GroupTab = GroupTab.Expenses,
    /** Choosing who to settle with, when more than one member has a balance with you. */
    val choosingMember: Boolean = false,
    val settle: GroupSettleState? = null,
    /** The payment just recorded here, until dismissed or undone. */
    val recorded: LedgerEntry.Payment? = null,
    val undoing: Boolean = false,
    val addPeople: AddPeopleState? = null,
    val leaving: Boolean = false,
    val leaveFailure: GroupFailure? = null,
    /** Set after leaving: the screen goes back. */
    val left: Boolean = false,
) {
    val canLeave: Boolean get() = detail != null && yourBalances.isEmpty()
}

@Suppress("TooManyFunctions", "LongParameterList")
internal class GroupDetailViewModel(
    private val groupId: GroupId,
    private val accounts: AccountRepository,
    private val groups: GroupRepository,
    private val balances: BalanceRepository,
    private val rules: GroupRules,
    private val settleUp: SettleUpUseCase,
    private val observeFriends: ObserveFriendsUseCase,
    private val displayCurrency: suspend () -> String,
) : ViewModel() {
    private val mutableState = MutableStateFlow(GroupDetailUiState())
    val state: StateFlow<GroupDetailUiState> = mutableState.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val owner = accounts.resolvedOwner()
                ?: return@launch mutableState.update { it.copy(isLoading = false, failure = GroupFailure.AuthenticationRequired) }
            when (val result = groups.detail(owner, groupId, displayCurrency())) {
                is GroupResult.Success -> show(result.value)
                is GroupResult.Failure -> mutableState.update { it.copy(isLoading = false, failure = result.reason) }
            }
        }
    }

    private fun show(detail: GroupDetail) = mutableState.update {
        it.copy(
            isLoading = false,
            failure = null,
            detail = detail,
            standing = rules.standing(detail.yourBalances, detail.yourTotal),
            yourBalances = rules.orderMemberBalances(detail.withMembers.filter { member -> member.balances.isNotEmpty() }),
        )
    }

    fun selectTab(tab: GroupTab) = mutableState.update { it.copy(tab = tab) }

    // Settle up ---------------------------------------------------------------------------------

    /** "Settle up" on the balance card: straight to the person when there is only one. */
    fun startSettleUp() {
        val members = state.value.yourBalances
        when (members.size) {
            0 -> Unit
            1 -> settleWith(members.single())
            else -> mutableState.update { it.copy(choosingMember = true) }
        }
    }

    fun dismissMemberChoice() = mutableState.update { it.copy(choosingMember = false) }

    fun settleWith(member: MemberBalance) {
        val options = settleUp.options(member.balances, state.value.detail?.displayCurrency)
        val first = options.firstOrNull() ?: return
        mutableState.update {
            it.copy(
                choosingMember = false,
                settle = GroupSettleState(member = member, options = options, amountText = first.maxMinor.toInput(first.currency)),
            )
        }
    }

    fun dismissSettleUp() = mutableState.update { it.copy(settle = null) }

    fun selectOption(index: Int) = updateSettle { sheet ->
        val option = sheet.options.getOrNull(index) ?: return@updateSettle sheet
        sheet.copy(selected = index, amountText = option.maxMinor.toInput(option.currency), amountError = null)
    }

    fun editAmount() = updateSettle { it.copy(editingAmount = true) }

    fun amountChanged(text: String) = updateSettle { sheet ->
        val digits = currencyDigits(sheet.option.currency)
        val cleaned = text.replace(',', '.').filter { it.isDigit() || it == '.' }
        val valid = cleaned.count { it == '.' } <= 1 &&
            (digits > 0 || '.' !in cleaned) &&
            cleaned.substringAfter('.', "").length <= digits &&
            cleaned.substringBefore('.').length <= MAX_WHOLE_DIGITS
        if (valid) sheet.copy(amountText = cleaned, amountError = null) else sheet
    }

    fun methodSelected(method: PaymentMethod) = updateSettle { it.copy(method = method) }

    fun record() {
        val sheet = state.value.settle ?: return
        if (sheet.busy) return
        val amount = sheet.amountText.toMinor(sheet.option.currency)
        settleUp.validate(sheet.option, amount)?.let { error ->
            updateSettle { it.copy(amountError = error) }
            return
        }
        updateSettle { it.copy(busy = true, failure = null) }
        viewModelScope.launch {
            val owner = accounts.resolvedOwner() ?: return@launch
            val command = RecordPaymentCommand(
                friendUserId = sheet.member.userId,
                direction = sheet.option.direction,
                amountMinor = amount,
                currency = sheet.option.currency,
                method = sheet.method,
                displayCurrency = state.value.detail?.displayCurrency,
                groupId = groupId.value,
            )
            when (val result = balances.recordPayment(owner, command)) {
                is BalanceResult.Success -> {
                    mutableState.update { it.copy(settle = null, recorded = result.value) }
                    afterPaymentChange(owner)
                }
                is BalanceResult.Failure -> updateSettle { it.copy(busy = false, failure = result.reason) }
            }
        }
    }

    /** Only the person who recorded a payment can undo it. */
    fun undoRecorded() {
        val payment = state.value.recorded ?: return
        if (state.value.undoing) return
        mutableState.update { it.copy(undoing = true) }
        viewModelScope.launch {
            val owner = accounts.resolvedOwner() ?: return@launch
            val result = balances.changePayment(owner, payment.id, PaymentAction.Undo)
            mutableState.update {
                it.copy(undoing = false, recorded = if (result is BalanceResult.Success) null else it.recorded)
            }
            afterPaymentChange(owner)
        }
    }

    fun dismissRecorded() = mutableState.update { it.copy(recorded = null) }

    private suspend fun afterPaymentChange(owner: UserId) {
        load()
        balances.refresh(owner, displayCurrency())
    }

    private fun updateSettle(change: (GroupSettleState) -> GroupSettleState) =
        mutableState.update { state -> state.settle?.let { state.copy(settle = change(it)) } ?: state }

    // Add people and leave ----------------------------------------------------------------------

    fun openAddPeople() {
        viewModelScope.launch {
            val owner = accounts.resolvedOwner() ?: return@launch
            val members = state.value.detail?.members.orEmpty().map { it.userId }.toSet()
            val friends = observeFriends(owner).first()
                .filter { it.profile.userId !in members }
                .sortedBy { it.profile.displayName.lowercase() }
            mutableState.update { it.copy(addPeople = AddPeopleState(candidates = friends)) }
        }
    }

    fun dismissAddPeople() = mutableState.update { it.copy(addPeople = null) }

    fun toggleCandidate(userId: UserId) = mutableState.update { state ->
        val sheet = state.addPeople ?: return@update state
        val selected = if (userId in sheet.selected) sheet.selected - userId else sheet.selected + userId
        state.copy(addPeople = sheet.copy(selected = selected, failure = null))
    }

    fun addSelected() {
        val sheet = state.value.addPeople ?: return
        if (sheet.busy || sheet.selected.isEmpty()) return
        mutableState.update { it.copy(addPeople = sheet.copy(busy = true, failure = null)) }
        viewModelScope.launch {
            val owner = accounts.resolvedOwner() ?: return@launch
            val ids = sheet.candidates.map { it.profile.userId }.filter { it in sheet.selected }
            when (val result = groups.addMembers(owner, groupId, ids, displayCurrency())) {
                is GroupResult.Success -> {
                    mutableState.update { it.copy(addPeople = null) }
                    show(result.value)
                }
                is GroupResult.Failure -> mutableState.update {
                    it.copy(addPeople = it.addPeople?.copy(busy = false, failure = result.reason))
                }
            }
        }
    }

    fun leave() {
        val current = state.value
        val detail = current.detail ?: return
        if (current.leaving) return
        if (!rules.canLeave(detail)) {
            mutableState.update { it.copy(leaveFailure = GroupFailure.BalanceNotSettled) }
            return
        }
        mutableState.update { it.copy(leaving = true, leaveFailure = null) }
        viewModelScope.launch {
            val owner = accounts.resolvedOwner() ?: return@launch
            when (val result = groups.leave(owner, groupId)) {
                is GroupResult.Success -> {
                    if (groups.lastUsedGroup(owner) == groupId) groups.setLastUsedGroup(owner, null)
                    groups.refresh(owner, displayCurrency())
                    mutableState.update { it.copy(leaving = false, left = true) }
                }
                is GroupResult.Failure -> mutableState.update { it.copy(leaving = false, leaveFailure = result.reason) }
            }
        }
    }

    fun dismissLeaveFailure() = mutableState.update { it.copy(leaveFailure = null) }

    companion object {
        private const val MAX_WHOLE_DIGITS = 9
    }
}

/** "24.00" for 2400 USD minor units; the shape the amount field edits. */
internal fun Long.toInput(currency: String): String = BigDecimal.valueOf(this, currencyDigits(currency)).toPlainString()

internal fun String.toMinor(currency: String): Long {
    if (isEmpty() || this == ".") return 0
    return runCatching { BigDecimal(this).movePointRight(currencyDigits(currency)).longValueExact() }.getOrDefault(0)
}
