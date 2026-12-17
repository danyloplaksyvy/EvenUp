package com.dps.setry.feature.friends.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountSessionFailureReason
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.AcceptFriendInviteUseCase
import com.dps.setry.domain.social.api.AcceptFriendRequestUseCase
import com.dps.setry.domain.social.api.BlockUserUseCase
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.domain.social.api.CancelFriendRequestUseCase
import com.dps.setry.domain.social.api.CreateFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendRequestUseCase
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendInvite
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.FriendRequestDirection
import com.dps.setry.domain.social.api.FriendRequestId
import com.dps.setry.domain.social.api.InviteToken
import com.dps.setry.domain.social.api.LoadNextBlockedUsersUseCase
import com.dps.setry.domain.social.api.LoadNextFriendRequestsUseCase
import com.dps.setry.domain.social.api.LoadNextFriendsUseCase
import com.dps.setry.domain.social.api.ObserveBlockedUsersUseCase
import com.dps.setry.domain.social.api.ObserveFriendRequestsUseCase
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.RemoveFriendUseCase
import com.dps.setry.domain.social.api.ResolvedFriendInvite
import com.dps.setry.domain.social.api.ResolveFriendInviteUseCase
import com.dps.setry.domain.social.api.SearchFriendsLocallyUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.domain.social.api.SocialAnalyticsEvent
import com.dps.setry.domain.social.api.SocialAnalyticsEventName
import com.dps.setry.domain.social.api.SocialAnalyticsOutcome
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.social.api.SocialResult
import com.dps.setry.domain.social.api.UnblockUserUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FriendsUiState(
    val query: String = "",
    val localFriends: List<Friend> = emptyList(),
    val remoteResult: PublicUserProfile? = null,
    val isRefreshing: Boolean = false,
    val isSearching: Boolean = false,
    val isOffline: Boolean = false,
    val error: SocialFailure? = null,
    val invite: FriendInvite? = null,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val status: SocialActionStatus? = null,
    val access: FriendsAccess = FriendsAccess.Resolving,
    val incomingRequestCount: Int = 0,
)

sealed interface FriendsAccess {
    data object Resolving : FriendsAccess
    data object SignedOut : FriendsAccess
    data object ActivationRequired : FriendsAccess
    data object Ready : FriendsAccess
    data class DeletionPending(val recoveryEndsAt: String?) : FriendsAccess
    data class Unavailable(
        val reason: AccountSessionFailureReason,
        val retryable: Boolean,
        val showDevelopmentDiagnostic: Boolean,
    ) : FriendsAccess
}

enum class SocialActionStatus {
    REQUEST_SENT,
    REQUEST_ACCEPTED,
    REQUEST_DECLINED,
    REQUEST_CANCELLED,
    FRIEND_REMOVED,
    USER_BLOCKED,
    USER_UNBLOCKED,
    INVITE_CREATED,
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
internal class FriendsViewModel(
    accountRepository: AccountRepository,
    private val searchLocal: SearchFriendsLocallyUseCase,
    private val searchRemote: SearchUserByUsernameUseCase,
    private val refreshFriends: RefreshFriendsUseCase,
    private val sendRequest: SendFriendRequestUseCase,
    private val acceptRequest: AcceptFriendRequestUseCase,
    private val declineRequest: DeclineFriendRequestUseCase,
    private val cancelRequest: CancelFriendRequestUseCase,
    private val createInvite: CreateFriendInviteUseCase,
    private val loadNextFriends: LoadNextFriendsUseCase,
    private val analytics: SocialAnalytics,
    observeRequests: ObserveFriendRequestsUseCase? = null,
    private val showDevelopmentDiagnostics: Boolean = false,
) : ViewModel() {
    private val accountRepository = accountRepository
    private val owner = MutableStateFlow<UserId?>(null)
    private val query = MutableStateFlow("")
    private val searchInput = MutableStateFlow(0L to "")
    private val remote = MutableStateFlow<PublicUserProfile?>(null)
    private val refreshing = MutableStateFlow(false)
    private val searching = MutableStateFlow(false)
    private val offline = MutableStateFlow(false)
    private val error = MutableStateFlow<SocialFailure?>(null)
    private val invite = MutableStateFlow<FriendInvite?>(null)
    private val loadingMore = MutableStateFlow(false)
    // Known only after a refresh tells us the server has another page.
    private val hasMore = MutableStateFlow(false)
    private val status = MutableStateFlow<SocialActionStatus?>(null)
    private val access = MutableStateFlow<FriendsAccess>(FriendsAccess.Resolving)

    private val incomingCount = owner.flatMapLatest { userId ->
        if (userId == null || observeRequests == null) flowOf(0)
        else observeRequests.observeIncomingCount(userId)
    }

    private val localFriends = combine(owner, query) { userId, value -> userId to value }
        .flatMapLatest { (userId, value) ->
            if (userId == null) flowOf(emptyList()) else searchLocal(userId, value)
        }

    val state: StateFlow<FriendsUiState> = combine(
        query,
        localFriends,
        remote,
        refreshing,
        searching,
        offline,
        error,
        invite,
        loadingMore,
        hasMore,
        status,
        access,
        incomingCount,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val friends = values[1] as List<Friend>
        FriendsUiState(
            query = values[0] as String,
            localFriends = friends,
            // Someone who is already a friend shows in the list itself; an older search result
            // (for example "Request pending" from before they accepted) would contradict it.
            remoteResult = (values[2] as PublicUserProfile?)
                ?.takeUnless { result -> friends.any { it.profile.userId == result.userId } },
            isRefreshing = values[3] as Boolean,
            isSearching = values[4] as Boolean,
            isOffline = values[5] as Boolean,
            error = values[6] as SocialFailure?,
            invite = values[7] as FriendInvite?,
            isLoadingMore = values[8] as Boolean,
            hasMore = values[9] as Boolean,
            status = values[10] as SocialActionStatus?,
            access = values[11] as FriendsAccess,
            incomingRequestCount = values[12] as Int,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FriendsUiState())

    init {
        analytics.record(SocialAnalyticsEvent(SocialAnalyticsEventName.FRIENDS_SCREEN_OPENED))
        viewModelScope.launch {
            var stableOwner: UserId? = null
            accountRepository.observeSession().collectLatest { session ->
                val nextOwner = session.ownerUserId()
                if (session is AccountSessionState.SignedOut ||
                    (nextOwner != null && stableOwner != null && nextOwner != stableOwner)
                ) {
                    clearOwnerPresentation()
                }
                if (nextOwner != null) stableOwner = nextOwner
                if (session is AccountSessionState.SignedOut) stableOwner = null
                owner.value = nextOwner
                offline.value = session is AccountSessionState.Offline
                access.value = when (session) {
                    AccountSessionState.Resolving -> FriendsAccess.Resolving
                    AccountSessionState.SignedOut -> FriendsAccess.SignedOut
                    AccountSessionState.GoogleOnly -> FriendsAccess.Unavailable(
                        reason = AccountSessionFailureReason.ServiceUnavailable,
                        retryable = false,
                        showDevelopmentDiagnostic = false,
                    )
                    AccountSessionState.ActivationRequired -> FriendsAccess.ActivationRequired
                    is AccountSessionState.Ready,
                    is AccountSessionState.Offline,
                    -> FriendsAccess.Ready
                    is AccountSessionState.DeletionPending -> FriendsAccess.DeletionPending(
                        session.recoveryEndsAt,
                    )
                    is AccountSessionState.Failed -> FriendsAccess.Unavailable(
                        reason = session.reason,
                        retryable = session.retryable,
                        showDevelopmentDiagnostic = showDevelopmentDiagnostics,
                    )
                }
            }
        }
        viewModelScope.launch {
            searchInput
                .map { it.second }
                .debounce(500)
                .mapLatest { value ->
                    val normalized = Username.parse(value)?.value
                    if (normalized == null) {
                        searching.value = false
                        return@mapLatest null
                    }
                    searching.value = true
                    analytics.record(SocialAnalyticsEvent(SocialAnalyticsEventName.FRIEND_SEARCH_STARTED))
                    try {
                        when (val result = searchRemote(normalized)) {
                            is SocialResult.Success -> {
                                analytics.record(SocialAnalyticsEvent(
                                    if (result.value == null) SocialAnalyticsEventName.FRIEND_SEARCH_NO_RESULT
                                    else SocialAnalyticsEventName.FRIEND_SEARCH_RESULT,
                                    SocialAnalyticsOutcome.SUCCESS,
                                ))
                                error.value = null
                                result.value
                            }
                            is SocialResult.Failure -> {
                                error.value = result.reason
                                null
                            }
                        }
                    } finally {
                        searching.value = false
                    }
                }
                .collect { remote.value = it }
        }
    }

    fun setQuery(value: String) {
        query.value = value
        searchInput.value = (searchInput.value.first + 1L) to value
        remote.value = null
        error.value = null
    }

    private fun clearOwnerPresentation() {
        query.value = ""
        searchInput.value = (searchInput.value.first + 1L) to ""
        remote.value = null
        error.value = null
        invite.value = null
        status.value = null
        refreshing.value = false
        searching.value = false
        loadingMore.value = false
        hasMore.value = false
    }

    fun onEnter() = resolveAccountAndRefresh(forceRefresh = false)

    fun retryAccess() = resolveAccountAndRefresh(forceRefresh = true)

    private fun resolveAccountAndRefresh(forceRefresh: Boolean) {
        viewModelScope.launch {
            when (val session = accountRepository.resolve(forceRefresh)) {
                is AccountSessionState.Ready -> refreshForOwner(UserId(session.account.id.value))
                is AccountSessionState.Offline -> Unit
                else -> Unit
            }
        }
    }

    fun refresh() {
        val userId = owner.value ?: return
        if (offline.value) {
            error.value = SocialFailure.Offline
            return
        }
        viewModelScope.launch { refreshForOwner(userId) }
    }

    private suspend fun refreshForOwner(userId: UserId) {
        refreshing.value = true
        when (val result = refreshFriends(userId)) {
            is SocialResult.Success -> {
                error.value = null
                hasMore.value = result.value.hasMoreFriends
                // Re-run an open username search so its relationship state is current.
                if (query.value.isNotBlank()) searchInput.value = (searchInput.value.first + 1L) to query.value
            }
            is SocialResult.Failure -> error.value = result.reason
        }
        refreshing.value = false
    }

    fun loadMore() {
        val userId = owner.value ?: return
        if (loadingMore.value || !hasMore.value || offline.value) return
        viewModelScope.launch {
            loadingMore.value = true
            when (val result = loadNextFriends(userId)) {
                is SocialResult.Success -> {
                    hasMore.value = result.value.nextCursor != null
                    error.value = null
                }
                is SocialResult.Failure -> error.value = result.reason
            }
            loadingMore.value = false
        }
    }

    fun sendRequest(profile: PublicUserProfile) {
        viewModelScope.launch {
            if (offline.value) {
                error.value = SocialFailure.Offline
                analytics.record(SocialAnalyticsEvent(
                    SocialAnalyticsEventName.FRIEND_REQUEST_SENT,
                    SocialAnalyticsOutcome.OFFLINE,
                ))
                return@launch
            }
            val result = sendRequest(profile.userId)
            error.value = (result as? SocialResult.Failure)?.reason
            analytics.record(SocialAnalyticsEvent(
                SocialAnalyticsEventName.FRIEND_REQUEST_SENT,
                result.analyticsOutcome(),
            ))
            if (result is SocialResult.Success) {
                remote.value = when (val resolved = searchRemote(profile.username.value)) {
                    is SocialResult.Success -> resolved.value ?: profile.copy(
                        relationshipState = RelationshipState.OUTGOING_PENDING,
                        pendingRequestId = null,
                    )
                    is SocialResult.Failure -> profile.copy(
                        relationshipState = RelationshipState.OUTGOING_PENDING,
                        pendingRequestId = null,
                    )
                }
                status.value = SocialActionStatus.REQUEST_SENT
                refresh()
            }
        }
    }

    fun acceptRemote(profile: PublicUserProfile) = mutatePending(
        profile,
        SocialAnalyticsEventName.FRIEND_REQUEST_ACCEPTED,
        SocialActionStatus.REQUEST_ACCEPTED,
        RelationshipState.FRIEND,
        { acceptRequest(it) },
    )

    fun declineRemote(profile: PublicUserProfile) = mutatePending(
        profile,
        SocialAnalyticsEventName.FRIEND_REQUEST_DECLINED,
        SocialActionStatus.REQUEST_DECLINED,
        RelationshipState.NONE,
        { declineRequest(it) },
    )

    fun cancelRemote(profile: PublicUserProfile) = mutatePending(
        profile,
        SocialAnalyticsEventName.FRIEND_REQUEST_CANCELLED,
        SocialActionStatus.REQUEST_CANCELLED,
        RelationshipState.NONE,
        { cancelRequest(it) },
    )

    private fun mutatePending(
        profile: PublicUserProfile,
        event: SocialAnalyticsEventName,
        status: SocialActionStatus,
        successRelationship: RelationshipState,
        action: suspend (FriendRequestId) -> SocialResult<Unit>,
    ) {
        val requestId = profile.pendingRequestId ?: return
        mutate(
            event,
            status,
            onSuccess = {
                remote.value = profile.copy(
                    relationshipState = successRelationship,
                    pendingRequestId = null,
                )
            },
        ) { action(requestId) }
    }

    fun createInvite() = mutate(SocialAnalyticsEventName.INVITE_CREATED, SocialActionStatus.INVITE_CREATED) {
        when (val result = createInvite.invoke()) {
            is SocialResult.Success -> {
                invite.value = result.value
                result
            }
            is SocialResult.Failure -> result
        }
    }

    fun clearInvite() {
        invite.value = null
    }

    fun inviteShared() {
        analytics.record(SocialAnalyticsEvent(SocialAnalyticsEventName.INVITE_SHARED))
    }

    private fun mutate(
        name: SocialAnalyticsEventName,
        successStatus: SocialActionStatus,
        onSuccess: () -> Unit = {},
        action: suspend () -> SocialResult<*>,
    ) {
        viewModelScope.launch {
            if (offline.value) {
                error.value = SocialFailure.Offline
                analytics.record(SocialAnalyticsEvent(name, SocialAnalyticsOutcome.OFFLINE))
                return@launch
            }
            val result = action()
            error.value = (result as? SocialResult.Failure)?.reason
            analytics.record(SocialAnalyticsEvent(name, result.analyticsOutcome()))
            if (result is SocialResult.Success) {
                onSuccess()
                status.value = successStatus
                refresh()
            }
        }
    }
}

data class RequestsUiState(
    val incoming: List<FriendRequest> = emptyList(),
    val outgoing: List<FriendRequest> = emptyList(),
    val incomingCount: Int = 0,
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val error: SocialFailure? = null,
    val isLoadingMore: Boolean = false,
    val hasMoreIncoming: Boolean = false,
    val hasMoreOutgoing: Boolean = false,
    val status: SocialActionStatus? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class FriendRequestsViewModel(
    accountRepository: AccountRepository,
    observeRequests: ObserveFriendRequestsUseCase,
    private val refreshFriends: RefreshFriendsUseCase,
    private val acceptRequest: AcceptFriendRequestUseCase,
    private val declineRequest: DeclineFriendRequestUseCase,
    private val cancelRequest: CancelFriendRequestUseCase,
    private val loadNextRequests: LoadNextFriendRequestsUseCase,
    private val analytics: SocialAnalytics,
) : ViewModel() {
    private val owner = MutableStateFlow<UserId?>(null)
    private val refreshing = MutableStateFlow(false)
    private val offline = MutableStateFlow(false)
    private val error = MutableStateFlow<SocialFailure?>(null)
    private val loadingMore = MutableStateFlow(false)
    private val hasMore = MutableStateFlow(emptyMap<FriendRequestDirection, Boolean>())
    private val status = MutableStateFlow<SocialActionStatus?>(null)
    private val incoming = owner.flatMapLatest { id ->
        id?.let { observeRequests(it, FriendRequestDirection.INCOMING) } ?: flowOf(emptyList())
    }
    private val outgoing = owner.flatMapLatest { id ->
        id?.let { observeRequests(it, FriendRequestDirection.OUTGOING) } ?: flowOf(emptyList())
    }
    private val count = owner.flatMapLatest { id ->
        id?.let(observeRequests::observeIncomingCount) ?: flowOf(0)
    }

    val state = combine(incoming, outgoing, count, refreshing, offline) { a, b, c, d, e ->
        RequestsUiState(incoming = a, outgoing = b, incomingCount = c, isRefreshing = d, isOffline = e)
    }.combine(error) { current, currentError -> current.copy(error = currentError) }
        .combine(loadingMore) { current, loading -> current.copy(isLoadingMore = loading) }
        .combine(hasMore) { current, more ->
            current.copy(
                hasMoreIncoming = more[FriendRequestDirection.INCOMING] == true,
                hasMoreOutgoing = more[FriendRequestDirection.OUTGOING] == true,
            )
        }
        .combine(status) { current, value -> current.copy(status = value) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RequestsUiState())

    init {
        analytics.record(SocialAnalyticsEvent(SocialAnalyticsEventName.REQUESTS_SCREEN_OPENED))
        viewModelScope.launch {
            accountRepository.observeSession().collectLatest { session ->
                owner.value = session.ownerUserId()
                offline.value = session is AccountSessionState.Offline
            }
        }
    }

    fun refresh() {
        val id = owner.value ?: return
        if (offline.value) {
            error.value = SocialFailure.Offline
            return
        }
        viewModelScope.launch {
            refreshing.value = true
            val result = refreshFriends(id)
            error.value = (result as? SocialResult.Failure)?.reason
            if (result is SocialResult.Success) {
                hasMore.value = mapOf(
                    FriendRequestDirection.INCOMING to result.value.hasMoreIncomingRequests,
                    FriendRequestDirection.OUTGOING to result.value.hasMoreOutgoingRequests,
                )
            }
            refreshing.value = false
        }
    }

    fun loadMore(direction: FriendRequestDirection) {
        val id = owner.value ?: return
        if (loadingMore.value || hasMore.value[direction] != true || offline.value) return
        viewModelScope.launch {
            loadingMore.value = true
            when (val result = loadNextRequests(id, direction)) {
                is SocialResult.Success -> hasMore.value = hasMore.value + (direction to (result.value.nextCursor != null))
                is SocialResult.Failure -> error.value = result.reason
            }
            loadingMore.value = false
        }
    }

    fun accept(request: FriendRequest) = mutate(
        SocialAnalyticsEventName.FRIEND_REQUEST_ACCEPTED,
        SocialActionStatus.REQUEST_ACCEPTED,
    ) {
        acceptRequest(request.id)
    }

    fun decline(request: FriendRequest) = mutate(
        SocialAnalyticsEventName.FRIEND_REQUEST_DECLINED,
        SocialActionStatus.REQUEST_DECLINED,
    ) {
        declineRequest(request.id)
    }

    fun cancel(request: FriendRequest) = mutate(
        SocialAnalyticsEventName.FRIEND_REQUEST_CANCELLED,
        SocialActionStatus.REQUEST_CANCELLED,
    ) {
        cancelRequest(request.id)
    }

    private fun mutate(
        name: SocialAnalyticsEventName,
        successStatus: SocialActionStatus,
        action: suspend () -> SocialResult<Unit>,
    ) {
        viewModelScope.launch {
            if (offline.value) {
                error.value = SocialFailure.Offline
                analytics.record(SocialAnalyticsEvent(name, SocialAnalyticsOutcome.OFFLINE))
                return@launch
            }
            val result = action()
            error.value = (result as? SocialResult.Failure)?.reason
            analytics.record(SocialAnalyticsEvent(name, result.analyticsOutcome()))
            if (result is SocialResult.Success) {
                status.value = successStatus
                refresh()
            }
        }
    }
}

data class FriendProfileUiState(
    val friend: Friend? = null,
    val busy: Boolean = false,
    val error: SocialFailure? = null,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val isOffline: Boolean = false,
    val hasExpenseDraft: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class FriendProfileViewModel(
    private val userId: UserId,
    accountRepository: AccountRepository,
    observeFriends: com.dps.setry.domain.social.api.ObserveFriendsUseCase,
    private val removeFriend: RemoveFriendUseCase,
    private val blockUser: BlockUserUseCase,
    private val draftRepository: ExpenseDraftRepository,
    private val pendingExpenseFriend: PendingExpenseFriendSelection,
    private val analytics: SocialAnalytics,
) : ViewModel() {
    private val owner = MutableStateFlow<UserId?>(null)
    private val busy = MutableStateFlow(false)
    private val error = MutableStateFlow<SocialFailure?>(null)
    private val offline = MutableStateFlow(false)
    private val hasExpenseDraft = MutableStateFlow(false)
    private val friend = owner.flatMapLatest { ownerId ->
        ownerId?.let(observeFriends::invoke) ?: flowOf(emptyList())
    }.map { list -> list.firstOrNull { it.profile.userId == userId } }

    val state = combine(friend, busy, error, offline, hasExpenseDraft) { a, b, c, d, e ->
        FriendProfileUiState(friend = a, busy = b, error = c, isOffline = d, hasExpenseDraft = e)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FriendProfileUiState())

    init {
        viewModelScope.launch {
            hasExpenseDraft.value = runCatching { draftRepository.getDraft() != null }.getOrDefault(false)
        }
        viewModelScope.launch {
            accountRepository.observeSession().collectLatest {
                owner.value = it.ownerUserId()
                offline.value = it is AccountSessionState.Offline
            }
        }
    }

    fun remove(onSuccess: () -> Unit) = mutate(
        userId,
        SocialAnalyticsEventName.FRIEND_REMOVED,
        removeFriend::invoke,
        onSuccess,
    )

    fun block(onSuccess: () -> Unit) = mutate(
        userId,
        SocialAnalyticsEventName.USER_BLOCKED,
        blockUser::invoke,
        onSuccess,
    )

    fun prepareExpense(startNew: Boolean, onReady: () -> Unit) {
        val selectedFriend = state.value.friend ?: return
        viewModelScope.launch {
            busy.value = true
            error.value = null
            val prepared = runCatching {
                if (startNew) draftRepository.clearDraft()
                pendingExpenseFriend.select(selectedFriend.profile.userId)
            }
            busy.value = false
            if (prepared.isSuccess) {
                analytics.record(
                    SocialAnalyticsEvent(
                        SocialAnalyticsEventName.FRIEND_SELECTED_FOR_EXPENSE,
                        SocialAnalyticsOutcome.SUCCESS,
                    ),
                )
                onReady()
            } else {
                error.value = SocialFailure.Unknown
            }
        }
    }

    private fun mutate(
        userId: UserId,
        name: SocialAnalyticsEventName,
        action: suspend (UserId) -> SocialResult<Unit>,
        onSuccess: () -> Unit,
    ) {
        viewModelScope.launch {
            if (offline.value) {
                error.value = SocialFailure.Offline
                analytics.record(SocialAnalyticsEvent(name, SocialAnalyticsOutcome.OFFLINE))
                return@launch
            }
            busy.value = true
            val result = action(userId)
            busy.value = false
            error.value = (result as? SocialResult.Failure)?.reason
            analytics.record(SocialAnalyticsEvent(name, result.analyticsOutcome()))
            if (result is SocialResult.Success) onSuccess()
        }
    }
}

data class BlockedUsersUiState(
    val users: List<BlockedUser> = emptyList(),
    val isRefreshing: Boolean = false,
    val error: SocialFailure? = null,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val isOffline: Boolean = false,
    val status: SocialActionStatus? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class BlockedUsersViewModel(
    accountRepository: AccountRepository,
    observeBlocked: ObserveBlockedUsersUseCase,
    private val refreshFriends: RefreshFriendsUseCase,
    private val unblockUser: UnblockUserUseCase,
    private val loadNextBlocked: LoadNextBlockedUsersUseCase,
    private val analytics: SocialAnalytics,
) : ViewModel() {
    private val owner = MutableStateFlow<UserId?>(null)
    private val refreshing = MutableStateFlow(false)
    private val error = MutableStateFlow<SocialFailure?>(null)
    private val loadingMore = MutableStateFlow(false)
    private val hasMore = MutableStateFlow(false)
    private val offline = MutableStateFlow(false)
    private val status = MutableStateFlow<SocialActionStatus?>(null)
    private val users = owner.flatMapLatest { id -> id?.let(observeBlocked::invoke) ?: flowOf(emptyList()) }
    val state = combine(users, refreshing, error, loadingMore, hasMore, offline, status) { values ->
        @Suppress("UNCHECKED_CAST")
        BlockedUsersUiState(
            users = values[0] as List<BlockedUser>,
            isRefreshing = values[1] as Boolean,
            error = values[2] as SocialFailure?,
            isLoadingMore = values[3] as Boolean,
            hasMore = values[4] as Boolean,
            isOffline = values[5] as Boolean,
            status = values[6] as SocialActionStatus?,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BlockedUsersUiState())

    init {
        viewModelScope.launch {
            accountRepository.observeSession().collectLatest {
                owner.value = it.ownerUserId()
                offline.value = it is AccountSessionState.Offline
            }
        }
    }

    fun refresh() {
        val id = owner.value ?: return
        if (offline.value) {
            error.value = SocialFailure.Offline
            return
        }
        viewModelScope.launch {
            refreshing.value = true
            val result = refreshFriends(id)
            error.value = (result as? SocialResult.Failure)?.reason
            if (result is SocialResult.Success) hasMore.value = result.value.hasMoreBlockedUsers
            refreshing.value = false
        }
    }

    fun loadMore() {
        val id = owner.value ?: return
        if (loadingMore.value || !hasMore.value || offline.value) return
        viewModelScope.launch {
            loadingMore.value = true
            when (val result = loadNextBlocked(id)) {
                is SocialResult.Success -> hasMore.value = result.value.nextCursor != null
                is SocialResult.Failure -> error.value = result.reason
            }
            loadingMore.value = false
        }
    }

    fun unblock(user: BlockedUser) {
        viewModelScope.launch {
            if (offline.value) {
                error.value = SocialFailure.Offline
                analytics.record(
                    SocialAnalyticsEvent(SocialAnalyticsEventName.USER_UNBLOCKED, SocialAnalyticsOutcome.OFFLINE),
                )
                return@launch
            }
            val result = unblockUser(user.profile.userId)
            error.value = (result as? SocialResult.Failure)?.reason
            analytics.record(
                SocialAnalyticsEvent(SocialAnalyticsEventName.USER_UNBLOCKED, result.analyticsOutcome()),
            )
            if (result is SocialResult.Success) {
                status.value = SocialActionStatus.USER_UNBLOCKED
                refresh()
            }
        }
    }
}

sealed interface InvitationUiState {
    data object Loading : InvitationUiState
    data object AuthenticationRequired : InvitationUiState
    data object ActivationRequired : InvitationUiState
    data class Ready(val invitation: ResolvedFriendInvite, val busy: Boolean = false) : InvitationUiState
    data class Unavailable(val failure: SocialFailure) : InvitationUiState
    data object Completed : InvitationUiState
}

sealed interface FriendInviteShareUiState {
    data object Loading : FriendInviteShareUiState
    data class Ready(
        val invite: FriendInvite,
        val copied: Boolean = false,
    ) : FriendInviteShareUiState
    data class RetryableFailure(val failure: SocialFailure) : FriendInviteShareUiState
    data object ExpiredOrInvalid : FriendInviteShareUiState
    data object LinkUnavailableAfterReplay : FriendInviteShareUiState
}

internal class FriendInviteShareViewModel(
    private val createInvite: CreateFriendInviteUseCase,
    private val analytics: SocialAnalytics,
) : ViewModel() {
    private val mutableState = MutableStateFlow<FriendInviteShareUiState>(FriendInviteShareUiState.Loading)
    val state: StateFlow<FriendInviteShareUiState> = mutableState
    private var creating = false

    init {
        createLink()
    }

    fun createLink() {
        if (creating) return
        viewModelScope.launch {
            creating = true
            mutableState.value = FriendInviteShareUiState.Loading
            val result = createInvite()
            creating = false
            analytics.record(
                SocialAnalyticsEvent(
                    SocialAnalyticsEventName.INVITE_CREATED,
                    result.analyticsOutcome(),
                ),
            )
            mutableState.value = when (result) {
                is SocialResult.Success -> FriendInviteShareUiState.Ready(result.value)
                is SocialResult.Failure -> when (result.reason) {
                    SocialFailure.InviteLinkAlreadyCreated ->
                        FriendInviteShareUiState.LinkUnavailableAfterReplay
                    SocialFailure.InviteUnavailable -> FriendInviteShareUiState.ExpiredOrInvalid
                    else -> FriendInviteShareUiState.RetryableFailure(result.reason)
                }
            }
        }
    }

    fun copied() {
        val ready = mutableState.value as? FriendInviteShareUiState.Ready ?: return
        mutableState.value = ready.copy(copied = true)
    }

    fun shared() {
        analytics.record(
            SocialAnalyticsEvent(
                SocialAnalyticsEventName.INVITE_SHARED,
                SocialAnalyticsOutcome.SUCCESS,
            ),
        )
    }
}

internal class FriendInvitationViewModel(
    accountRepository: AccountRepository,
    private val pending: PendingFriendInviteRepository,
    private val resolveInvite: ResolveFriendInviteUseCase,
    private val acceptInvite: AcceptFriendInviteUseCase,
    private val declineInvite: DeclineFriendInviteUseCase,
    private val analytics: SocialAnalytics,
) : ViewModel() {
    private val mutableState = MutableStateFlow<InvitationUiState>(InvitationUiState.Loading)
    val state: StateFlow<InvitationUiState> = mutableState
    private var token: InviteToken? = null
    private var latestSession: AccountSessionState = AccountSessionState.Resolving

    init {
        analytics.record(SocialAnalyticsEvent(SocialAnalyticsEventName.INVITE_OPENED))
        viewModelScope.launch {
            token = pending.get()
            accountRepository.resolve(forceRefresh = false)
            accountRepository.observeSession().collectLatest { session ->
                latestSession = session
                resolveForSession(session)
            }
        }
    }

    fun retry() {
        viewModelScope.launch { resolveForSession(latestSession) }
    }

    fun accept() = complete(SocialAnalyticsEventName.INVITE_ACCEPTED, acceptInvite::invoke)
    fun decline() = complete(SocialAnalyticsEventName.INVITE_DECLINED, declineInvite::invoke)

    private suspend fun resolveForSession(sessionOverride: AccountSessionState) {
        val currentToken = token ?: pending.get()?.also { token = it }
        if (currentToken == null) {
            mutableState.value = InvitationUiState.Unavailable(SocialFailure.InviteUnavailable)
            return
        }
        when (sessionOverride) {
            AccountSessionState.SignedOut, AccountSessionState.GoogleOnly ->
                mutableState.value = InvitationUiState.AuthenticationRequired
            AccountSessionState.ActivationRequired -> mutableState.value = InvitationUiState.ActivationRequired
            is AccountSessionState.Ready, is AccountSessionState.Offline -> {
                mutableState.value = InvitationUiState.Loading
                when (val result = resolveInvite(currentToken)) {
                    is SocialResult.Success -> {
                        if (result.value.inviter.relationshipState == RelationshipState.FRIEND) {
                            when (val consumed = acceptInvite(currentToken)) {
                                is SocialResult.Success -> {
                                    pending.clear()
                                    token = null
                                    mutableState.value = InvitationUiState.Completed
                                }
                                is SocialResult.Failure -> {
                                    if (consumed.reason == SocialFailure.InviteUnavailable ||
                                        consumed.reason == SocialFailure.NotFound
                                    ) {
                                        pending.clear()
                                        token = null
                                    }
                                    mutableState.value = InvitationUiState.Unavailable(consumed.reason)
                                }
                            }
                        } else {
                            mutableState.value = InvitationUiState.Ready(result.value)
                        }
                    }
                    is SocialResult.Failure -> {
                        if (result.reason == SocialFailure.InviteUnavailable || result.reason == SocialFailure.NotFound) {
                            pending.clear()
                            token = null
                        }
                        mutableState.value = InvitationUiState.Unavailable(result.reason)
                    }
                }
            }
            is AccountSessionState.DeletionPending, is AccountSessionState.Failed ->
                mutableState.value = InvitationUiState.Unavailable(SocialFailure.DependencyUnavailable)
            AccountSessionState.Resolving -> mutableState.value = InvitationUiState.Loading
        }
    }

    private fun complete(
        name: SocialAnalyticsEventName,
        action: suspend (InviteToken) -> SocialResult<Unit>,
    ) {
        val currentToken = token ?: return
        val ready = mutableState.value as? InvitationUiState.Ready ?: return
        viewModelScope.launch {
            mutableState.value = ready.copy(busy = true)
            val result = action(currentToken)
            analytics.record(SocialAnalyticsEvent(name, result.analyticsOutcome()))
            when (result) {
                is SocialResult.Success -> {
                    pending.clear()
                    token = null
                    mutableState.value = InvitationUiState.Completed
                }
                is SocialResult.Failure -> {
                    if (result.reason == SocialFailure.InviteUnavailable || result.reason == SocialFailure.NotFound) {
                        pending.clear()
                        token = null
                    }
                    mutableState.value = InvitationUiState.Unavailable(result.reason)
                }
            }
        }
    }
}

internal fun AccountSessionState.ownerUserId(): UserId? = when (this) {
    is AccountSessionState.Ready -> UserId(account.id.value)
    is AccountSessionState.Offline -> UserId(account.id.value)
    else -> null
}

internal fun SocialResult<*>.analyticsOutcome(): SocialAnalyticsOutcome = when (this) {
    is SocialResult.Success -> SocialAnalyticsOutcome.SUCCESS
    is SocialResult.Failure -> when (reason) {
        SocialFailure.Offline -> SocialAnalyticsOutcome.OFFLINE
        is SocialFailure.RateLimited -> SocialAnalyticsOutcome.RATE_LIMITED
        SocialFailure.RequestCooldown -> SocialAnalyticsOutcome.COOLDOWN
        SocialFailure.FriendLimitReached -> SocialAnalyticsOutcome.LIMIT_REACHED
        SocialFailure.InviteUnavailable,
        SocialFailure.InviteLinkAlreadyCreated,
        SocialFailure.DependencyUnavailable,
        -> SocialAnalyticsOutcome.UNAVAILABLE
        else -> SocialAnalyticsOutcome.ERROR
    }
}

internal fun <T : ViewModel> friendViewModelFactory(create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
    }
