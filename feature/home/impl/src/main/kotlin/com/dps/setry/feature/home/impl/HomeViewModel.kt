package com.dps.setry.feature.home.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountSessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Home before balances exist (Redesign v2, Phase 1): greeting, avatar character, and the
 * Activity unread count for the bell. Amounts arrive with the Phase 3 balance read model.
 */
internal data class HomeUiState(
    /** First name for "Hi, name"; null shows the anonymous greeting. */
    val firstName: String? = null,
    /** Stable key that picks the avatar character; null uses the default character. */
    val characterKey: String? = null,
    val activityUnreadCount: Int = 0,
)

internal fun homeUiState(session: AccountSessionState, activityUnreadCount: Int): HomeUiState {
    val account = session.signedInAccount() ?: return HomeUiState()
    return HomeUiState(
        firstName = account.profile?.displayName?.firstName(),
        characterKey = account.id.value,
        activityUnreadCount = activityUnreadCount.coerceAtLeast(0),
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
    accounts: AccountRepository,
    activity: ActivityRepository,
) : ViewModel() {
    val state: StateFlow<HomeUiState> = accounts.observeSession()
        .flatMapLatest { session ->
            val owner = session.signedInAccount()?.let { UserId(it.id.value) }
            if (owner == null) flowOf(homeUiState(session, 0))
            else activity.observeUnreadCount(owner).map { unread -> homeUiState(session, unread) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}

internal inline fun <reified T : ViewModel> homeViewModelFactory(crossinline create: () -> T) =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <V : ViewModel> create(modelClass: Class<V>): V = create() as V
    }
