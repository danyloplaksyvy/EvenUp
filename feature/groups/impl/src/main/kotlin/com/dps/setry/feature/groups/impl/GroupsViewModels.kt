package com.dps.setry.feature.groups.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.group.api.CreateGroupCommand
import com.dps.setry.domain.group.api.GroupFailure
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupNameError
import com.dps.setry.domain.group.api.GroupResult
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.domain.group.api.GroupsOverview
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun <T : ViewModel> groupViewModelFactory(create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
    }

internal fun AccountSessionState.ownerUserId(): UserId? = when (this) {
    is AccountSessionState.Ready -> UserId(account.id.value)
    is AccountSessionState.Offline -> UserId(account.id.value)
    else -> null
}

/** The signed-in owner once the session has resolved; null when signed out. */
internal suspend fun AccountRepository.resolvedOwner(): UserId? =
    observeSession().first { it !is AccountSessionState.Resolving }.ownerUserId()

// ---------------------------------------------------------------------------------------------
// Groups list (Figma ui v2 › 15)

internal data class GroupsUiState(
    val isLoading: Boolean = true,
    val signedIn: Boolean = true,
    val overview: GroupsOverview? = null,
    val standing: GroupStanding? = null,
    val failure: GroupFailure? = null,
    val searching: Boolean = false,
    val query: String = "",
) {
    val visibleGroups: List<GroupSummary>
        get() {
            val groups = overview?.groups.orEmpty()
            val q = query.trim()
            return if (q.isEmpty()) groups else groups.filter { it.name.contains(q, ignoreCase = true) }
        }
}

internal class GroupsViewModel(
    private val accounts: AccountRepository,
    private val groups: GroupRepository,
    private val rules: GroupRules,
    private val displayCurrency: suspend () -> String,
) : ViewModel() {
    private val mutableState = MutableStateFlow(GroupsUiState())
    val state: StateFlow<GroupsUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            @OptIn(ExperimentalCoroutinesApi::class)
            accounts.observeSession()
                .map { it.ownerUserId() }
                .flatMapLatest { owner -> if (owner == null) flowOf(null) else groups.observeGroups(owner) }
                .collect { overview ->
                    if (overview != null) {
                        mutableState.update {
                            it.copy(overview = overview, standing = rules.overallStanding(overview), isLoading = false)
                        }
                    }
                }
        }
    }

    /** Called on every visit: an expense or payment may have changed the numbers meanwhile. */
    fun refresh() {
        viewModelScope.launch {
            val owner = accounts.resolvedOwner()
            if (owner == null) {
                mutableState.update { GroupsUiState(isLoading = false, signedIn = false) }
                return@launch
            }
            mutableState.update { it.copy(signedIn = true, isLoading = it.overview == null) }
            when (val result = groups.refresh(owner, displayCurrency())) {
                is GroupResult.Success -> mutableState.update { it.copy(failure = null, isLoading = false) }
                is GroupResult.Failure -> mutableState.update { it.copy(failure = result.reason, isLoading = false) }
            }
        }
    }

    fun toggleSearch() = mutableState.update { it.copy(searching = !it.searching, query = "") }

    fun queryChanged(query: String) = mutableState.update { it.copy(query = query) }
}

// ---------------------------------------------------------------------------------------------
// New group (Figma ui v2 › 16)

internal data class NewGroupUiState(
    val name: String = "",
    val nameError: GroupNameError? = null,
    val kind: GroupKind = GroupKind.Trip,
    val friends: List<Friend> = emptyList(),
    val friendsLoading: Boolean = true,
    val selected: Set<UserId> = emptySet(),
    val busy: Boolean = false,
    val failure: GroupFailure? = null,
    /** Set once the group exists: the screen opens it. */
    val created: GroupId? = null,
)

internal class NewGroupViewModel(
    private val accounts: AccountRepository,
    private val groups: GroupRepository,
    private val rules: GroupRules,
    private val observeFriends: ObserveFriendsUseCase,
    private val refreshFriends: RefreshFriendsUseCase,
    private val displayCurrency: suspend () -> String,
) : ViewModel() {
    private val mutableState = MutableStateFlow(NewGroupUiState())
    val state: StateFlow<NewGroupUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val owner = accounts.resolvedOwner() ?: return@launch mutableState.update { it.copy(friendsLoading = false) }
            launch { refreshFriends(owner) }
            observeFriends(owner).collect { friends ->
                mutableState.update { state ->
                    val ids = friends.map { it.profile.userId }.toSet()
                    state.copy(
                        friends = friends.sortedBy { it.profile.displayName.lowercase() },
                        friendsLoading = false,
                        selected = state.selected intersect ids,
                    )
                }
            }
        }
    }

    fun nameChanged(name: String) {
        if (name.length > GroupRules.MAX_NAME_LENGTH) return
        mutableState.update { it.copy(name = name, nameError = null, failure = null) }
    }

    fun kindSelected(kind: GroupKind) = mutableState.update { it.copy(kind = kind) }

    fun toggle(userId: UserId) = mutableState.update {
        it.copy(selected = if (userId in it.selected) it.selected - userId else it.selected + userId, failure = null)
    }

    fun create() {
        val current = state.value
        if (current.busy) return
        val (name, error) = rules.validateName(current.name)
        if (name == null) {
            mutableState.update { it.copy(nameError = error) }
            return
        }
        mutableState.update { it.copy(busy = true, failure = null) }
        viewModelScope.launch {
            val owner = accounts.resolvedOwner()
            if (owner == null) {
                mutableState.update { it.copy(busy = false, failure = GroupFailure.AuthenticationRequired) }
                return@launch
            }
            // Keep the friends list order so the server sees the same members the user ticked.
            val members = current.friends.map { it.profile.userId }.filter { it in current.selected }
            val command = CreateGroupCommand(name = name, kind = current.kind, memberUserIds = members)
            when (val result = groups.create(owner, command, displayCurrency())) {
                is GroupResult.Success -> mutableState.update { it.copy(busy = false, created = result.value.id) }
                is GroupResult.Failure -> mutableState.update { it.copy(busy = false, failure = result.reason) }
            }
        }
    }
}
