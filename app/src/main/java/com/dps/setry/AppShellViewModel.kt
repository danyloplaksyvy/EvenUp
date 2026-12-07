package com.dps.setry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.data.social.api.BlockedUsersRepository
import com.dps.setry.data.social.api.FriendRequestsRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.social.api.ObserveFriendRequestsUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

data class AppShellUiState(
    val incomingRequestCount: Int = 0,
    val activityUnreadCount: Int = 0,
)

/** Owns account-scoped badges and the single foreground refresh entry point. */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class AppShellViewModel @Inject constructor(
    private val accounts: AccountRepository,
    observeRequests: ObserveFriendRequestsUseCase,
    private val requests: FriendRequestsRepository,
    private val blockedUsers: BlockedUsersRepository,
    private val refreshFriends: RefreshFriendsUseCase,
    private val activity: ActivityRepository,
) : ViewModel() {
    private val foregroundRefreshRunning = AtomicBoolean(false)

    private val owner = accounts.observeSession()
        .runningFold(null as UserId?) { currentOwner, session ->
            when (session) {
                is AccountSessionState.Ready -> UserId(session.account.id.value)
                is AccountSessionState.Offline -> UserId(session.account.id.value)
                AccountSessionState.Resolving, is AccountSessionState.Failed -> currentOwner
                else -> null
            }
        }
        .distinctUntilChanged()

    private val counts = owner.flatMapLatest { active ->
        if (active == null) flowOf(0 to 0)
        else combine(
            observeRequests.observeIncomingCount(active),
            activity.observeUnreadCount(active),
        ) { incoming, unread -> incoming to unread }
    }

    val state = counts
        .map { (incoming, unread) -> AppShellUiState(incoming, unread) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppShellUiState())

    fun onForeground() {
        if (!foregroundRefreshRunning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val resolved = accounts.resolve(forceRefresh = false)
                val active = when (resolved) {
                    is AccountSessionState.Ready -> UserId(resolved.account.id.value)
                    is AccountSessionState.Offline -> UserId(resolved.account.id.value)
                    else -> null
                } ?: return@launch
                if (resolved is AccountSessionState.Offline) return@launch
                supervisorScope {
                    launch { refreshFriends(active) }
                    launch { requests.refreshRequests(active) }
                    launch { blockedUsers.refreshBlockedUsers(active) }
                    launch { activity.refresh(active) }
                }
            } finally {
                foregroundRefreshRunning.set(false)
            }
        }
    }

}
