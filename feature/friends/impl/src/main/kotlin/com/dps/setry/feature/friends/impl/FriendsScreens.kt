package com.dps.setry.feature.friends.impl

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dps.setry.core.designsystem.api.SetryCard
import com.dps.setry.core.designsystem.api.SetryPinnedTopBarScaffold
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetrySecondaryButton
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.SocialFailure
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendsScreen(
    state: FriendsUiState,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onFriend: (Friend) -> Unit,
    onSendRequest: (PublicUserProfile) -> Unit,
    onCreateInvite: () -> Unit,
    onShareInvite: (String) -> Unit,
    onInviteShared: () -> Unit,
    onClearInvite: () -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
    onBack: () -> Unit,
) {
    SetryPinnedTopBarScaffold(
        title = stringResource(R.string.friends_title),
        onNavigationClick = onBack,
        navigationContentDescription = stringResource(R.string.friends_back),
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(SetryTheme.spacing.space20),
                verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
            ) {
                item {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.friends_search_label)) },
                        placeholder = { Text(stringResource(R.string.friends_search_hint)) },
                        singleLine = true,
                        shape = SetryTheme.shapes.input,
                    )
                }
                if (state.isOffline) item { OfflineBanner() }
                state.error?.let { failure -> item { ErrorBanner(failure) } }
                state.status?.let { status -> item { StatusAnnouncement(status) } }
                if (state.isSearching) {
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.friends_searching), style = SetryTheme.typography.bodySmall)
                        }
                    }
                }
                state.remoteResult?.let { profile ->
                    item { RemoteProfileCard(profile, onSendRequest, loadAvatar, mutationsEnabled = !state.isOffline) }
                }
                item {
                    SetrySecondaryButton(
                        text = stringResource(R.string.friends_invite),
                        onClick = onCreateInvite,
                        enabled = !state.isOffline,
                    )
                }
                if (state.localFriends.isEmpty()) {
                    item {
                        EmptyFriends(hasQuery = state.query.isNotBlank())
                    }
                } else {
                    items(state.localFriends, key = { it.profile.userId.value }) { friend ->
                        FriendRow(friend = friend, onClick = { onFriend(friend) }, loadAvatar = loadAvatar)
                    }
                }
                if (state.hasMore && state.localFriends.isNotEmpty()) {
                    item {
                        SetryTextButton(
                            text = stringResource(
                                if (state.isLoadingMore) R.string.friends_loading_more else R.string.friends_load_more,
                            ),
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isLoadingMore && !state.isOffline,
                        )
                    }
                }
            }
        }
    }

    state.invite?.let { invite ->
        AlertDialog(
            onDismissRequest = onClearInvite,
            title = { Text(stringResource(R.string.friends_invite_ready_title)) },
            text = { Text(stringResource(R.string.friends_invite_ready_body)) },
            dismissButton = {
                TextButton(onClick = onClearInvite) { Text(stringResource(R.string.friends_close)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onShareInvite(invite.inviteUrl)
                        onInviteShared()
                        onClearInvite()
                    },
                ) { Text(stringResource(R.string.friends_invite_share)) }
            },
        )
    }
}

@Composable
private fun EmptyFriends(hasQuery: Boolean) {
    SetryCard {
        Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
            Text(
                stringResource(if (hasQuery) R.string.friends_no_local_results else R.string.friends_empty_title),
                style = SetryTheme.typography.sectionTitle,
            )
            if (!hasQuery) {
                Text(
                    stringResource(R.string.friends_empty_body),
                    style = SetryTheme.typography.body,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun RemoteProfileCard(
    profile: PublicUserProfile,
    onSendRequest: (PublicUserProfile) -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray?,
    mutationsEnabled: Boolean,
) {
    SetryCard {
        Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
            ProfileIdentity(profile, loadAvatar)
            Text(
                stringResource(R.string.friends_search_registered_guest),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
            if (profile.relationshipState == RelationshipState.NONE) {
                Text(
                    stringResource(R.string.friends_search_not_shared),
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.textSecondary,
                )
                SetryPrimaryButton(
                    text = stringResource(R.string.friends_send_request),
                    onClick = { onSendRequest(profile) },
                    enabled = mutationsEnabled,
                )
            } else {
                Text(
                    stringResource(profile.relationshipState.relationshipLabel()),
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun FriendRow(
    friend: Friend,
    onClick: () -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray?,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clip(SetryTheme.shapes.screenCard).clickable(onClick = onClick),
        shape = SetryTheme.shapes.screenCard,
        color = SetryTheme.colors.surfaceElevated,
    ) {
        Box(Modifier.padding(SetryTheme.spacing.space16)) { ProfileIdentity(friend.profile, loadAvatar) }
    }
}

@Composable
private fun ProfileIdentity(
    profile: PublicUserProfile,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
) {
    val profileDescription = stringResource(
        R.string.friends_profile_semantics,
        profile.displayName,
        profile.username.value,
    )
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = profileDescription
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        val avatarBytes by produceState<ByteArray?>(null, profile.userId, profile.avatarUrl) {
            value = if (profile.avatarUrl == null) null else loadAvatar(profile.userId)
        }
        val avatarBitmap = remember(avatarBytes) {
            avatarBytes?.let { bytes ->
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
        Surface(
            modifier = Modifier.size(48.dp).clip(CircleShape),
            shape = CircleShape,
            color = SetryTheme.colors.primary,
            contentColor = SetryTheme.colors.onPrimary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(profile.displayName.trim().take(1).uppercase(), style = SetryTheme.typography.sectionTitle)
                avatarBitmap?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.friends_profile_description, profile.displayName),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(profile.displayName, style = SetryTheme.typography.sectionTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.friends_username, profile.username.value),
                style = SetryTheme.typography.bodySmall,
                color = SetryTheme.colors.textSecondary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendRequestsScreen(
    state: RequestsUiState,
    onRefresh: () -> Unit,
    onAccept: (FriendRequest) -> Unit,
    onDecline: (FriendRequest) -> Unit,
    onCancel: (FriendRequest) -> Unit,
    onLoadMore: (com.dps.setry.domain.social.api.FriendRequestDirection) -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
    onBack: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val requests = if (selectedTab == 0) state.incoming else state.outgoing
    SetryPinnedTopBarScaffold(
        title = stringResource(R.string.friends_requests_title),
        onNavigationClick = onBack,
        navigationContentDescription = stringResource(R.string.friends_back),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab, containerColor = SetryTheme.colors.background) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.friends_requests_incoming)) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.friends_requests_outgoing)) },
                )
            }
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(SetryTheme.spacing.space20),
                    verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
                ) {
                    if (selectedTab == 0) item {
                        Text(
                            stringResource(R.string.friends_requests_incoming_count, state.incomingCount),
                            style = SetryTheme.typography.bodySmall,
                            color = SetryTheme.colors.textSecondary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (state.isOffline) item { OfflineBanner() }
                    state.error?.let { failure -> item { ErrorBanner(failure) } }
                    state.status?.let { status -> item { StatusAnnouncement(status) } }
                    if (requests.isEmpty()) {
                        item {
                            Text(
                                stringResource(
                                    if (selectedTab == 0) R.string.friends_requests_empty_incoming
                                    else R.string.friends_requests_empty_outgoing,
                                ),
                                style = SetryTheme.typography.body,
                            )
                        }
                    } else {
                        items(requests, key = { it.id.value }) { request ->
                            RequestCard(
                                request,
                                onAccept,
                                onDecline,
                                onCancel,
                                loadAvatar,
                                mutationsEnabled = !state.isOffline,
                            )
                        }
                    }
                    if (state.hasMore && requests.isNotEmpty()) {
                        item {
                            SetryTextButton(
                                text = stringResource(
                                    if (state.isLoadingMore) R.string.friends_loading_more else R.string.friends_load_more,
                                ),
                                onClick = {
                                    onLoadMore(
                                        if (selectedTab == 0) com.dps.setry.domain.social.api.FriendRequestDirection.INCOMING
                                        else com.dps.setry.domain.social.api.FriendRequestDirection.OUTGOING,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.isLoadingMore && !state.isOffline,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RequestCard(
    request: FriendRequest,
    onAccept: (FriendRequest) -> Unit,
    onDecline: (FriendRequest) -> Unit,
    onCancel: (FriendRequest) -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray?,
    mutationsEnabled: Boolean,
) {
    SetryCard {
        Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
            ProfileIdentity(request.profile, loadAvatar)
            Text(
                stringResource(
                    R.string.friends_expires,
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(request.expiresAtEpochMillis)),
                ),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
            if (request.direction == com.dps.setry.domain.social.api.FriendRequestDirection.INCOMING) {
                Row(horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8)) {
                    TextButton(onClick = { onDecline(request) }, enabled = mutationsEnabled) {
                        Text(stringResource(R.string.friends_decline))
                    }
                    TextButton(onClick = { onAccept(request) }, enabled = mutationsEnabled) {
                        Text(stringResource(R.string.friends_accept))
                    }
                }
            } else {
                TextButton(onClick = { onCancel(request) }, enabled = mutationsEnabled) {
                    Text(stringResource(R.string.friends_cancel_request))
                }
            }
        }
    }
}

@Composable
internal fun FriendProfileScreen(
    state: FriendProfileUiState,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
    onBack: () -> Unit,
) {
    var confirmation by remember { mutableStateOf<ProfileConfirmation?>(null) }
    SetryPinnedTopBarScaffold(
        title = stringResource(R.string.friends_profile_title),
        onNavigationClick = onBack,
        navigationContentDescription = stringResource(R.string.friends_back),
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(SetryTheme.spacing.space20),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
        ) {
            val friend = state.friend
            if (friend == null) {
                Text(stringResource(R.string.friends_profile_unavailable), style = SetryTheme.typography.body)
            } else {
                ProfileIdentity(friend.profile, loadAvatar)
                if (state.isOffline) OfflineBanner()
                HorizontalDivider(color = SetryTheme.colors.divider)
                Text(
                    stringResource(R.string.friends_profile_expense_deferred),
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.textSecondary,
                )
                SetrySecondaryButton(
                    text = stringResource(R.string.friends_remove),
                    onClick = { confirmation = ProfileConfirmation.Remove },
                    enabled = !state.busy && !state.isOffline,
                )
                SetryTextButton(
                    text = stringResource(R.string.friends_block),
                    onClick = { confirmation = ProfileConfirmation.Block },
                    enabled = !state.busy && !state.isOffline,
                )
                state.error?.let { ErrorBanner(it) }
            }
        }
    }
    confirmation?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = {
                Text(stringResource(if (action == ProfileConfirmation.Remove) R.string.friends_remove_confirm_title else R.string.friends_block_confirm_title))
            },
            text = {
                Text(stringResource(if (action == ProfileConfirmation.Remove) R.string.friends_remove_confirm_body else R.string.friends_block_confirm_body))
            },
            dismissButton = {
                TextButton(onClick = { confirmation = null }) { Text(stringResource(R.string.friends_close)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmation = null
                        if (action == ProfileConfirmation.Remove) onRemove() else onBlock()
                    },
                ) { Text(stringResource(R.string.friends_confirm)) }
            },
        )
    }
}

private enum class ProfileConfirmation { Remove, Block }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BlockedUsersScreen(
    state: BlockedUsersUiState,
    onRefresh: () -> Unit,
    onUnblock: (BlockedUser) -> Unit,
    onLoadMore: () -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
    onBack: () -> Unit,
) {
    SetryPinnedTopBarScaffold(
        title = stringResource(R.string.friends_blocked_title),
        onNavigationClick = onBack,
        navigationContentDescription = stringResource(R.string.friends_back),
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(SetryTheme.spacing.space20),
                verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
            ) {
                if (state.isOffline) item { OfflineBanner() }
                state.error?.let { item { ErrorBanner(it) } }
                state.status?.let { item { StatusAnnouncement(it) } }
                if (state.users.isEmpty()) {
                    item { Text(stringResource(R.string.friends_blocked_empty), style = SetryTheme.typography.body) }
                } else {
                    items(state.users, key = { it.profile.userId.value }) { user ->
                        SetryCard {
                            Column(verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12)) {
                                ProfileIdentity(user.profile, loadAvatar)
                                SetrySecondaryButton(
                                    text = stringResource(R.string.friends_unblock),
                                    onClick = { onUnblock(user) },
                                    enabled = !state.isOffline,
                                )
                            }
                        }
                    }
                }
                if (state.hasMore && state.users.isNotEmpty()) {
                    item {
                        SetryTextButton(
                            text = stringResource(
                                if (state.isLoadingMore) R.string.friends_loading_more else R.string.friends_load_more,
                            ),
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isLoadingMore && !state.isOffline,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FriendInvitationScreen(
    state: InvitationUiState,
    onSignIn: () -> Unit,
    onSetUpProfile: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
    onBack: () -> Unit,
) {
    SetryPinnedTopBarScaffold(
        title = stringResource(R.string.friends_invitation_title),
        onNavigationClick = onBack,
        navigationContentDescription = stringResource(R.string.friends_back),
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(SetryTheme.spacing.space24),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state) {
                InvitationUiState.Loading -> {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.friends_invitation_loading), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                InvitationUiState.AuthenticationRequired -> InvitationMessage(
                    R.string.friends_invitation_sign_in_title,
                    R.string.friends_invitation_sign_in_body,
                    R.string.friends_invitation_sign_in,
                    onSignIn,
                )
                InvitationUiState.ActivationRequired -> InvitationMessage(
                    R.string.friends_invitation_setup_title,
                    R.string.friends_invitation_setup_body,
                    R.string.friends_invitation_setup,
                    onSetUpProfile,
                )
                is InvitationUiState.Ready -> {
                    ProfileIdentity(state.invitation.inviter, loadAvatar)
                    Text(
                        stringResource(R.string.friends_invitation_from, state.invitation.inviter.displayName),
                        style = SetryTheme.typography.body,
                    )
                    SetryPrimaryButton(
                        text = stringResource(R.string.friends_invitation_accept),
                        onClick = onAccept,
                        enabled = !state.busy,
                    )
                    SetryTextButton(
                        text = stringResource(R.string.friends_invitation_decline),
                        onClick = onDecline,
                        enabled = !state.busy,
                    )
                }
                is InvitationUiState.Unavailable -> {
                    Text(stringResource(R.string.friends_invitation_unavailable_title), style = SetryTheme.typography.screenTitle, modifier = Modifier.semantics { heading() })
                    Text(stringResource(R.string.friends_invitation_unavailable_body), style = SetryTheme.typography.body, color = SetryTheme.colors.textSecondary)
                    if (state.failure == SocialFailure.Offline) {
                        SetrySecondaryButton(text = stringResource(R.string.friends_try_again), onClick = onRetry)
                    }
                }
                InvitationUiState.Completed -> {
                    Text(stringResource(R.string.friends_invitation_completed_title), style = SetryTheme.typography.screenTitle, modifier = Modifier.semantics { heading() })
                    Text(stringResource(R.string.friends_invitation_completed_body), style = SetryTheme.typography.body)
                    SetryPrimaryButton(text = stringResource(R.string.friends_done), onClick = onDone)
                }
            }
        }
    }
}

@Composable
private fun InvitationMessage(title: Int, body: Int, button: Int, onClick: () -> Unit) {
    Text(stringResource(title), style = SetryTheme.typography.screenTitle, modifier = Modifier.semantics { heading() })
    Text(stringResource(body), style = SetryTheme.typography.body, color = SetryTheme.colors.textSecondary)
    SetryPrimaryButton(text = stringResource(button), onClick = onClick)
}

@Composable
private fun OfflineBanner() {
    Surface(shape = SetryTheme.shapes.screenCard, color = SetryTheme.colors.surface) {
        Text(
            stringResource(R.string.friends_offline),
            modifier = Modifier.fillMaxWidth().padding(SetryTheme.spacing.space12).semantics { liveRegion = LiveRegionMode.Polite },
            style = SetryTheme.typography.bodySmall,
            color = SetryTheme.colors.warning,
        )
    }
}

@Composable
private fun ErrorBanner(failure: SocialFailure) {
    Text(
        text = stringResource(failure.messageResource()),
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
        style = SetryTheme.typography.bodySmall,
        color = SetryTheme.colors.error,
    )
}

@Composable
private fun StatusAnnouncement(status: SocialActionStatus) {
    Text(
        text = stringResource(status.messageResource()),
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        style = SetryTheme.typography.bodySmall,
        color = SetryTheme.colors.success,
    )
}

private fun RelationshipState.relationshipLabel(): Int = when (this) {
    RelationshipState.FRIEND -> R.string.friends_already_friend
    RelationshipState.INCOMING_PENDING -> R.string.friends_incoming_request
    RelationshipState.OUTGOING_PENDING -> R.string.friends_request_sent
    RelationshipState.SELF -> R.string.friends_search_self
    RelationshipState.BLOCKED -> R.string.friends_blocked_relationship
    else -> R.string.friends_error_unavailable
}

private fun SocialActionStatus.messageResource(): Int = when (this) {
    SocialActionStatus.REQUEST_SENT -> R.string.friends_status_request_sent
    SocialActionStatus.REQUEST_ACCEPTED -> R.string.friends_status_request_accepted
    SocialActionStatus.REQUEST_DECLINED -> R.string.friends_status_request_declined
    SocialActionStatus.REQUEST_CANCELLED -> R.string.friends_status_request_cancelled
    SocialActionStatus.FRIEND_REMOVED -> R.string.friends_status_friend_removed
    SocialActionStatus.USER_BLOCKED -> R.string.friends_status_user_blocked
    SocialActionStatus.USER_UNBLOCKED -> R.string.friends_status_user_unblocked
    SocialActionStatus.INVITE_CREATED -> R.string.friends_status_invite_created
}

private fun SocialFailure.messageResource(): Int = when (this) {
    SocialFailure.Offline -> R.string.friends_error_offline
    is SocialFailure.RateLimited -> R.string.friends_error_rate_limited
    SocialFailure.RequestCooldown -> R.string.friends_error_cooldown
    SocialFailure.FriendLimitReached -> R.string.friends_error_limit
    SocialFailure.DependencyUnavailable, SocialFailure.InviteUnavailable -> R.string.friends_error_unavailable
    else -> R.string.friends_error_generic
}
