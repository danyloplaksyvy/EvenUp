package com.dps.setry.feature.home.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.domain.balance.api.BalancesOverview
import com.dps.setry.domain.balance.api.FilterFriendBalancesUseCase
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.OverallBalance
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Home (Figma ui v2 › 08, 09): greeting, avatar character, the Activity unread count for the
 * bell and, once balances with friends exist, the overall numbers and "Settle up next".
 */
internal data class HomeUiState(
    /** First name for "Hi, name"; null shows the anonymous greeting. */
    val firstName: String? = null,
    /** Stable key that picks the avatar character; null uses the default character. */
    val characterKey: String? = null,
    /** The character the user picked on Profile, if any; otherwise one comes from [characterKey]. */
    val pickedCharacter: String? = null,
    val activityUnreadCount: Int = 0,
    /** Null until balances are known; Home then shows the first-open state, never a guess. */
    val balances: HomeBalances? = null,
)

internal data class HomeBalances(
    val overall: OverallBalance,
    val settleNext: List<FriendBalance>,
) {
    /** Positive: overall you get money back; negative: overall you owe. */
    val netMinor: Long get() = overall.owedToYouMinor - overall.youOweMinor
}

internal fun homeUiState(
    session: AccountSessionState,
    activityUnreadCount: Int,
    overview: BalancesOverview? = null,
    settleUpNext: (List<FriendBalance>) -> List<FriendBalance> = { emptyList() },
): HomeUiState {
    val account = session.signedInAccount() ?: return HomeUiState()
    val overall = overview?.overall
    return HomeUiState(
        firstName = account.profile?.displayName?.firstName(),
        characterKey = account.id.value,
        pickedCharacter = account.profile?.characterKey,
        activityUnreadCount = activityUnreadCount.coerceAtLeast(0),
        // Numbers appear only with at least one Setry friend and a total in the user's currency.
        balances = if (overview != null && overall != null && overview.friends.isNotEmpty()) {
            HomeBalances(overall, settleUpNext(overview.friends))
        } else {
            null
        },
    )
}

internal fun AccountSessionState.signedInAccount(): Account? = when (this) {
    is AccountSessionState.Ready -> account
    is AccountSessionState.Offline -> account
    else -> null
}

internal fun String.firstName(): String? = trim().split(Regex("\\s+")).firstOrNull()?.takeIf(String::isNotEmpty)

@OptIn(ExperimentalCoroutinesApi::class)
internal class HomeViewModel(
    private val accounts: AccountRepository,
    activity: ActivityRepository,
    private val balances: BalanceRepository? = null,
    private val displayCurrency: suspend () -> String = { "USD" },
    private val filterBalances: FilterFriendBalancesUseCase? = null,
) : ViewModel() {
    val state: StateFlow<HomeUiState> = accounts.observeSession()
        .flatMapLatest { session ->
            val owner = session.signedInAccount()?.let { UserId(it.id.value) }
            if (owner == null) {
                flowOf(homeUiState(session, 0))
            } else {
                combine(
                    activity.observeUnreadCount(owner),
                    balances?.observeOverview(owner) ?: flowOf(null),
                ) { unread, overview ->
                    homeUiState(session, unread, overview) { friends ->
                        filterBalances?.settleUpNext(friends).orEmpty()
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refresh() {
        val repository = balances ?: return
        viewModelScope.launch {
            // At app start the session is still Resolving: wait for it, or Home never loads numbers.
            val owner = accounts.observeSession()
                .first { it !is AccountSessionState.Resolving }
                .signedInAccount()?.let { UserId(it.id.value) }
                ?: return@launch
            // A failed refresh keeps whatever was cached; Home never shows an error for numbers.
            repository.refresh(owner, displayCurrency())
        }
    }
}

internal inline fun <reified T : ViewModel> homeViewModelFactory(crossinline create: () -> T) =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <V : ViewModel> create(modelClass: Class<V>): V = create() as V
    }
