package com.dps.setry.feature.activity.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.activity.api.ActivityActor
import com.dps.setry.domain.activity.api.ActivityEvent
import com.dps.setry.domain.activity.api.ActivityEventId
import com.dps.setry.domain.activity.api.ActivityFailure
import com.dps.setry.domain.activity.api.ActivityFeed
import com.dps.setry.domain.activity.api.ActivityFilter
import com.dps.setry.domain.activity.api.ActivityQuickFilter
import com.dps.setry.domain.activity.api.ActivityResult
import com.dps.setry.domain.activity.api.ActivityRules
import com.dps.setry.domain.activity.api.ActivityTarget
import com.dps.setry.domain.expense.api.SavedExpense
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

internal enum class ActivityAccess { RESOLVING, SIGNED_OUT, ACTIVATION_REQUIRED, READY, UNAVAILABLE }

internal data class ActivityUiState(
    val access: ActivityAccess = ActivityAccess.RESOLVING,
    val feed: ActivityFeed = ActivityFeed(),
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: ActivityFailure? = null,
    val offline: Boolean = false,
    val busyPaymentEvents: Set<ActivityEventId> = emptySet(),
    val paymentActionFailed: Boolean = false,
    val quick: ActivityQuickFilter = ActivityQuickFilter.ALL,
    val filter: ActivityFilter = ActivityFilter(),
    /** The notes that pass the chip and the filter. */
    val visible: List<ActivityEvent> = emptyList(),
    /** The people in the loaded notes, for the filter's Who row. */
    val people: List<ActivityActor> = emptyList(),
    /** The signed-in user, so their own notes read "You". */
    val viewer: UserId? = null,
) {
    val filtered: Boolean get() = quick != ActivityQuickFilter.ALL || !filter.isEmpty
}

/** Confirms (true) or rejects (false) a recorded payment; returns whether the server accepted it. */
internal typealias PaymentResponder = suspend (owner: UserId, paymentId: String, confirm: Boolean) -> Boolean

internal class ActivityViewModel(
    accounts: AccountRepository,
    private val repository: ActivityRepository,
    private val rules: ActivityRules,
    private val respondToPayment: PaymentResponder = { _, _, _ -> false },
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
    private val quick = MutableStateFlow(ActivityQuickFilter.ALL)
    private val filter = MutableStateFlow(ActivityFilter())
    private val busyPayments = MutableStateFlow<Set<ActivityEventId>>(emptySet())
    private val paymentFailed = MutableStateFlow(false)
    private val owner = MutableStateFlow<UserId?>(null)
    private val access = MutableStateFlow(ActivityAccess.RESOLVING)
    private val refreshing = MutableStateFlow(false)
    private val loadingMore = MutableStateFlow(false)
    private val error = MutableStateFlow<ActivityFailure?>(null)
    private val offline = MutableStateFlow(false)
    private var lastMarkedCursorSync: Long? = null

    private val feed = owner.flatMapLatest { it?.let(repository::observeFeed) ?: flowOf(ActivityFeed()) }
    val state: StateFlow<ActivityUiState> = combine(
        access, feed, refreshing, loadingMore, error,
    ) { resolvedAccess, cached, isRefreshing, isLoadingMore, failure ->
        ActivityUiState(resolvedAccess, cached, isRefreshing, isLoadingMore, failure)
    }.combine(offline) { current, isOffline ->
        current.copy(offline = isOffline)
    }.combine(busyPayments) { current, busy ->
        current.copy(busyPaymentEvents = busy)
    }.combine(paymentFailed) { current, failed ->
        current.copy(paymentActionFailed = failed)
    }.combine(combine(quick, filter, ::Pair)) { current, (chip, chosen) ->
        val zoneId = zone()
        current.copy(
            quick = chip,
            filter = chosen,
            visible = rules.filter(current.feed.events, chip, chosen, LocalDate.now(zoneId), zoneId),
            // You are not someone to filter by.
            people = rules.people(current.feed.events).filterNot { it.userId == owner.value },
            viewer = owner.value,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActivityUiState())

    init {
        viewModelScope.launch {
            accounts.observeSession().collect { session ->
                owner.value = when (session) {
                    is AccountSessionState.Ready -> UserId(session.account.id.value)
                    is AccountSessionState.Offline -> UserId(session.account.id.value)
                    else -> null
                }
                offline.value = session is AccountSessionState.Offline
                access.value = when (session) {
                    AccountSessionState.Resolving -> ActivityAccess.RESOLVING
                    AccountSessionState.SignedOut, AccountSessionState.GoogleOnly -> ActivityAccess.SIGNED_OUT
                    AccountSessionState.ActivationRequired -> ActivityAccess.ACTIVATION_REQUIRED
                    is AccountSessionState.Ready, is AccountSessionState.Offline -> ActivityAccess.READY
                    else -> ActivityAccess.UNAVAILABLE
                }
            }
        }
    }

    fun respond(event: ActivityEvent, confirm: Boolean) {
        val active = owner.value ?: return
        val target = event.target as? ActivityTarget.Payment ?: return
        if (event.id in busyPayments.value) return
        viewModelScope.launch {
            busyPayments.value = busyPayments.value + event.id
            paymentFailed.value = false
            val accepted = respondToPayment(active, target.paymentId, confirm)
            // The feed shows each payment's current status, so a refresh updates the note.
            if (accepted) repository.refresh(active) else paymentFailed.value = true
            busyPayments.value = busyPayments.value - event.id
        }
    }

    fun selectQuick(value: ActivityQuickFilter) {
        quick.value = value
    }

    fun applyFilter(value: ActivityFilter) {
        filter.value = value
    }

    /** How many loaded notes [candidate] would show with the current chip. */
    fun countFor(candidate: ActivityFilter): Int {
        val zoneId = zone()
        return rules.filter(state.value.feed.events, quick.value, candidate, LocalDate.now(zoneId), zoneId).size
    }

    fun clearFilters() {
        quick.value = ActivityQuickFilter.ALL
        filter.value = ActivityFilter()
    }

    fun refresh() {
        val active = owner.value ?: return
        viewModelScope.launch {
            refreshing.value = true
            error.value = (repository.refresh(active) as? ActivityResult.Failure)?.reason
            refreshing.value = false
        }
    }

    fun loadMore() {
        val active = owner.value ?: return
        if (loadingMore.value || state.value.feed.nextCursor == null) return
        viewModelScope.launch {
            loadingMore.value = true
            error.value = (repository.loadNextPage(active) as? ActivityResult.Failure)?.reason
            loadingMore.value = false
        }
    }

    fun firstPageDisplayed() {
        val active = owner.value ?: return
        val sync = state.value.feed.lastSuccessfulSyncEpochMillis ?: return
        if (lastMarkedCursorSync == sync) return
        lastMarkedCursorSync = sync
        viewModelScope.launch { repository.markSeen(active) }
    }
}

internal data class ExpenseDetailUiState(
    val expense: SavedExpense? = null,
    val loading: Boolean = true,
    val failed: Boolean = false,
)

internal class ExpenseDetailViewModel(
    expenseId: String,
    repository: ExpenseRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ExpenseDetailUiState())
    val state: StateFlow<ExpenseDetailUiState> = mutableState

    init {
        viewModelScope.launch {
            runCatching { repository.getExpense(expenseId) }.fold(
                onSuccess = { mutableState.value = ExpenseDetailUiState(expense = it, loading = false) },
                onFailure = { mutableState.value = ExpenseDetailUiState(loading = false, failed = true) },
            )
        }
    }
}

internal inline fun <reified T : ViewModel> activityViewModelFactory(crossinline create: () -> T) =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <V : ViewModel> create(modelClass: Class<V>): V = create() as V
    }
