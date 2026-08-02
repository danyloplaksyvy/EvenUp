package com.dps.setry.feature.friends.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.domain.account.api.AccountSessionState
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
import kotlinx.coroutines.flow.distinctUntilChanged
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
    val hasMore: Boolean = true,
    val status: SocialActionStatus? = null,
)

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
    private val createInvite: CreateFriendInviteUseCase,
    private val loadNextFriends: LoadNextFriendsUseCase,
    private val analytics: SocialAnalytics,
) : ViewModel() {
    private val owner = MutableStateFlow<UserId?>(null)
    private val query = MutableStateFlow("")
    private val remote = MutableStateFlow<PublicUserProfile?>(null)
    private val refreshing = MutableStateFlow(false)
    private val searching = MutableStateFlow(false)
    private val offline = MutableStateFlow(false)
    private val error = MutableStateFlow<SocialFailure?>(null)
    private val invite = MutableStateFlow<FriendInvite?>(null)
    private val loadingMore = MutableStateFlow(false)
    private val hasMore = MutableStateFlow(true)
    private val status = MutableStateFlow<SocialActionStatus?>(null)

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
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        FriendsUiState(
            query = values[0] as String,
            localFriends = values[1] as List<Friend>,
            remoteResult = values[2] as PublicUserProfile?,
            isRefreshing = values[3] as Boolean,
            isSearching = values[4] as Boolean,
            isOffline = values[5] as Boolean,
            error = values[6] as SocialFailure?,
            invite = values[7] as FriendInvite?,
            isLoadingMore = values[8] as Boolean,
            hasMore = values[9] as Boolean,
            status = values[10] as SocialActionStatus?,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FriendsUiState())

    init {
        analytics.record(SocialAnalyticsEvent(SocialAnalyticsEventName.FRIENDS_SCREEN_OPENED))
        viewModelScope.launch {
            accountRepository.observeSession().collectLatest { session ->
                owner.value = session.ownerUserId()
                offline.value = session is AccountSessionState.Offline
            }
        }
        viewModelScope.launch {
            query
                .debounce(500)
                .distinctUntilChanged()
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
        remote.value = null
        error.value = null
    }

    fun refresh() {
        val userId = owner.value ?: return
        if (offline.value) {
            error.value = SocialFailure.Offline
            return
        }
        viewModelScope.launch {
            refreshing.value = true
            when (val result = refreshFriends(userId)) {
                is SocialResult.Success -> {
                    error.value = null
                    hasMore.value = true
                }
                is SocialResult.Failure -> error.value = result.reason
            }
            refreshing.value = false
        }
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

    fun sendRequest(profile: PublicUserProfile) = mutate(
        SocialAnalyticsEventName.FRIEND_REQUEST_SENT,
        SocialActionStatus.REQUEST_SENT,
    ) {
        sendRequest(profile.userId)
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
    val hasMore: Boolean = true,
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
    private val hasMore = MutableStateFlow(true)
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
        .combine(hasMore) { current, more -> current.copy(hasMore = more) }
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
            if (result is SocialResult.Success) hasMore.value = true
            refreshing.value = false
        }
    }

    fun loadMore(direction: FriendRequestDirection) {
        val id = owner.value ?: return
        if (loadingMore.value || !hasMore.value || offline.value) return
        viewModelScope.launch {
            loadingMore.value = true
            when (val result = loadNextRequests(id, direction)) {
                is SocialResult.Success -> hasMore.value = result.value.nextCursor != null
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
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class FriendProfileViewModel(
    private val userId: UserId,
    accountRepository: AccountRepository,
    observeFriends: com.dps.setry.domain.social.api.ObserveFriendsUseCase,
    private val removeFriend: RemoveFriendUseCase,
    private val blockUser: BlockUserUseCase,
    private val analytics: SocialAnalytics,
) : ViewModel() {
    private val owner = MutableStateFlow<UserId?>(null)
    private val busy = MutableStateFlow(false)
    private val error = MutableStateFlow<SocialFailure?>(null)
    private val offline = MutableStateFlow(false)
    private val friend = owner.flatMapLatest { ownerId ->
        ownerId?.let(observeFriends::invoke) ?: flowOf(emptyList())
    }.map { list -> list.firstOrNull { it.profile.userId == userId } }

    val state = combine(friend, busy, error, offline) { a, b, c, d ->
        FriendProfileUiState(friend = a, busy = b, error = c, isOffline = d)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FriendProfileUiState())

    init {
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
    val hasMore: Boolean = true,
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
    private val hasMore = MutableStateFlow(true)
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
            if (result is SocialResult.Success) hasMore.value = true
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
                            pending.clear()
                            token = null
                            mutableState.value = InvitationUiState.Completed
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
        SocialFailure.InviteUnavailable, SocialFailure.DependencyUnavailable -> SocialAnalyticsOutcome.UNAVAILABLE
        else -> SocialAnalyticsOutcome.ERROR
    }
}

internal fun <T : ViewModel> friendViewModelFactory(create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
    }
