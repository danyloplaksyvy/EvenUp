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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.unit.Dp
import com.dps.setry.core.designsystem.api.SetryCard
import com.dps.setry.core.designsystem.api.SetryPinnedTopBarScaffold
import com.dps.setry.core.designsystem.api.SetryPrimaryButton
import com.dps.setry.core.designsystem.api.SetryProfileAvatar
import com.dps.setry.core.designsystem.api.SetrySecondaryButton
import com.dps.setry.core.designsystem.api.SetryTextButton
import com.dps.setry.core.designsystem.api.SetryTheme
import com.dps.setry.core.designsystem.api.SetrySearchField
import com.dps.setry.core.designsystem.api.SetryTopBar
import com.dps.setry.core.designsystem.api.SetryIconButton
import com.dps.setry.domain.social.api.BlockedUser
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendRequest
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.account.api.AccountSessionFailureReason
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
    onAcceptRemote: (PublicUserProfile) -> Unit = {},
    onDeclineRemote: (PublicUserProfile) -> Unit = {},
    onCancelRemote: (PublicUserProfile) -> Unit = {},
    onRequests: () -> Unit,
    onInvite: () -> Unit,
    onProfile: () -> Unit,
    onSignIn: () -> Unit,
    onSetUpProfile: () -> Unit,
    onRetryAccess: () -> Unit = {},
    profileAvatarBytes: ByteArray? = null,
    profileDisplayName: String? = null,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
) {
    val snackbarHost = remember { SnackbarHostState() }
    val statusMessage = state.status?.let { stringResource(it.messageResource()) }
    LaunchedEffect(statusMessage) {
        statusMessage?.let { snackbarHost.showSnackbar(it) }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            SetryTopBar(
                title = stringResource(R.string.friends_title),
                actions = {
                    SetryIconButton(
                        contentDescription = stringResource(R.string.friends_open_profile),
                        onClick = onProfile,
                    ) {
                        SetryProfileAvatar(
                            avatarBytes = profileAvatarBytes,
                            displayName = profileDisplayName,
                            contentDescription = stringResource(R.string.friends_open_profile),
                        )
                    }
                },
            )
            when (val access = state.access) {
                FriendsAccess.Resolving -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                FriendsAccess.SignedOut -> FriendsAccessGate(
                    title = stringResource(R.string.friends_sign_in_title),
                    body = stringResource(R.string.friends_sign_in_body),
                    action = stringResource(R.string.friends_sign_in),
                    onAction = onSignIn,
                )
                FriendsAccess.ActivationRequired -> FriendsAccessGate(
                    title = stringResource(R.string.friends_setup_title),
                    body = stringResource(R.string.friends_setup_body),
                    action = stringResource(R.string.friends_setup),
                    onAction = onSetUpProfile,
                )
                is FriendsAccess.DeletionPending -> FriendsAccessGate(
                    title = stringResource(R.string.friends_deletion_pending_title),
                    body = stringResource(R.string.friends_deletion_pending_body),
                    action = stringResource(R.string.friends_open_profile),
                    onAction = onProfile,
                )
                is FriendsAccess.Unavailable -> UnavailableFriendsGate(access, onRetryAccess)
                FriendsAccess.Ready -> PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = SetryTheme.spacing.space24),
                ) {
                    item {
                        SetrySearchField(
                            value = state.query,
                            onValueChange = onQueryChange,
                            placeholder = stringResource(R.string.friends_search_hint),
                            clearContentDescription = stringResource(R.string.friends_search_clear),
                            isSearching = state.isSearching,
                            modifier = Modifier.fillMaxWidth().padding(
                                horizontal = SetryTheme.spacing.space16,
                                vertical = SetryTheme.spacing.space8,
                            ),
                        )
                    }
                    item {
                        FriendsActionRow(
                            icon = { Icon(Icons.Filled.MarkEmailUnread, contentDescription = null) },
                            title = stringResource(R.string.friends_requests_title),
                            supporting = stringResource(R.string.friends_requests_action_body),
                            badge = state.incomingRequestCount,
                            onClick = onRequests,
                        )
                    }
                    item {
                        FriendsActionRow(
                            icon = { Icon(Icons.Filled.GroupAdd, contentDescription = null) },
                            title = stringResource(R.string.friends_invite),
                            supporting = stringResource(R.string.friends_invite_action_body),
                            onClick = onInvite,
                        )
                    }
                    if (state.isOffline) item { Box(Modifier.padding(horizontal = SetryTheme.spacing.space16)) { OfflineBanner() } }
                    state.error?.let { failure -> item { Box(Modifier.padding(SetryTheme.spacing.space16)) { ErrorBanner(failure) } } }
                    state.remoteResult?.let { profile ->
                        item {
                            RemoteProfileRow(
                                profile = profile,
                                onSendRequest = onSendRequest,
                                onAccept = onAcceptRemote,
                                onDecline = onDeclineRemote,
                                onCancel = onCancelRemote,
                                loadAvatar = loadAvatar,
                                mutationsEnabled = !state.isOffline,
                            )
                        }
                    }
                    item {
                        Text(
                            text = stringResource(
                                R.string.friends_section_count,
                                state.localFriends.size,
                            ),
                            style = SetryTheme.typography.caption,
                            color = SetryTheme.colors.textSecondary,
                            modifier = Modifier.padding(horizontal = SetryTheme.spacing.space16, vertical = SetryTheme.spacing.space12),
                        )
                    }
                    if (state.localFriends.isEmpty()) {
                        item { EmptyFriends(hasQuery = state.query.isNotBlank()) }
                    } else {
                        items(state.localFriends, key = { it.profile.userId.value }) { friend ->
                            FriendRow(friend = friend, onClick = { onFriend(friend) }, loadAvatar = loadAvatar)
                        }
                    }
                    if (state.hasMore && state.localFriends.isNotEmpty()) item {
                        SetryTextButton(
                            text = stringResource(if (state.isLoadingMore) R.string.friends_loading_more else R.string.friends_load_more),
                            onClick = onLoadMore,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isLoadingMore && !state.isOffline,
                        )
                    }
                }
            }
        }
        }
        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier.align(Alignment.BottomCenter).padding(SetryTheme.spacing.space16),
        )
    }
}

@Composable
private fun UnavailableFriendsGate(
    access: FriendsAccess.Unavailable,
    onRetry: () -> Unit,
) {
    val appCheck = access.reason == AccountSessionFailureReason.AppAttestation
    FriendsAccessGate(
        title = stringResource(
            if (appCheck && access.showDevelopmentDiagnostic) {
                R.string.friends_app_check_setup_title
            } else {
                R.string.friends_secure_connection_title
            },
        ),
        body = stringResource(
            if (appCheck && access.showDevelopmentDiagnostic) {
                R.string.friends_app_check_setup_body
            } else {
                R.string.friends_secure_connection_body
            },
        ),
        diagnostic = if (access.showDevelopmentDiagnostic) access.reason.diagnosticCode() else null,
        action = stringResource(R.string.friends_try_again),
        onAction = onRetry,
        actionEnabled = access.retryable,
    )
}

@Composable
private fun FriendsAccessGate(
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    diagnostic: String? = null,
    actionEnabled: Boolean = true,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(SetryTheme.spacing.space24),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = SetryTheme.typography.screenTitle, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(SetryTheme.spacing.space8))
        Text(body, style = SetryTheme.typography.body, color = SetryTheme.colors.textSecondary)
        diagnostic?.let {
            Spacer(Modifier.height(SetryTheme.spacing.space8))
            Text(
                stringResource(R.string.friends_diagnostic_code, it),
                style = SetryTheme.typography.caption,
                color = SetryTheme.colors.textSecondary,
            )
        }
        Spacer(Modifier.height(SetryTheme.spacing.space20))
        SetryPrimaryButton(text = action, onClick = onAction, enabled = actionEnabled)
    }
}

@Composable
private fun FriendsActionRow(
    icon: @Composable () -> Unit,
    title: String,
    supporting: String,
    badge: Int = 0,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(
            horizontal = SetryTheme.spacing.space16,
            vertical = 10.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
    ) {
        Surface(shape = CircleShape, color = SetryTheme.colors.surface, modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(SetryTheme.spacing.space8)) { icon() }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = SetryTheme.typography.sectionTitle)
            Text(supporting, style = SetryTheme.typography.caption, color = SetryTheme.colors.textSecondary)
        }
        if (badge > 0) {
            Surface(shape = CircleShape, color = SetryTheme.colors.primary, contentColor = SetryTheme.colors.onPrimary) {
                Text(badge.coerceAtMost(99).toString(), modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = SetryTheme.typography.caption)
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SetryTheme.colors.textSecondary)
    }
    HorizontalDivider(color = SetryTheme.colors.divider, modifier = Modifier.padding(start = 72.dp))
}

@Composable
private fun SearchingRow() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space12),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(SetryTheme.spacing.space16).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.friends_searching), style = SetryTheme.typography.bodySmall)
    }
}

@Composable
private fun EmptyFriends(hasQuery: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(SetryTheme.spacing.space20),
        verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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

@Composable
private fun RemoteProfileRow(
    profile: PublicUserProfile,
    onSendRequest: (PublicUserProfile) -> Unit,
    onAccept: (PublicUserProfile) -> Unit,
    onDecline: (PublicUserProfile) -> Unit,
    onCancel: (PublicUserProfile) -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray?,
    mutationsEnabled: Boolean,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(
                horizontal = SetryTheme.spacing.space16,
                vertical = SetryTheme.spacing.space8,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space8),
        ) {
            Box(Modifier.weight(1f)) { ProfileIdentity(profile, loadAvatar) }
            when (profile.relationshipState) {
                RelationshipState.NONE -> CompactAction(
                    text = stringResource(R.string.friends_add),
                    enabled = mutationsEnabled,
                    onClick = { onSendRequest(profile) },
                )
                RelationshipState.INCOMING_PENDING -> Row {
                    CompactAction(
                        text = stringResource(R.string.friends_decline),
                        enabled = mutationsEnabled && profile.pendingRequestId != null,
                        onClick = { onDecline(profile) },
                    )
                    CompactAction(
                        text = stringResource(R.string.friends_accept),
                        enabled = mutationsEnabled && profile.pendingRequestId != null,
                        onClick = { onAccept(profile) },
                    )
                }
                RelationshipState.OUTGOING_PENDING -> CompactAction(
                    text = stringResource(R.string.friends_cancel),
                    enabled = mutationsEnabled && profile.pendingRequestId != null,
                    onClick = { onCancel(profile) },
                )
                else -> Text(
                    stringResource(profile.relationshipState.relationshipLabel()),
                    style = SetryTheme.typography.caption,
                    color = SetryTheme.colors.textSecondary,
                )
            }
        }
        Text(
            stringResource(profile.relationshipState.relationshipLabel()),
            style = SetryTheme.typography.caption,
            color = SetryTheme.colors.textSecondary,
            modifier = Modifier.padding(
                start = 76.dp,
                end = SetryTheme.spacing.space16,
                bottom = SetryTheme.spacing.space8,
            ),
        )
    }
    HorizontalDivider(color = SetryTheme.colors.divider, modifier = Modifier.padding(start = 72.dp))
}

@Composable
private fun CompactAction(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(text, maxLines = 1)
    }
}

@Composable
private fun FriendRow(
    friend: Friend,
    onClick: () -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray?,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(
            horizontal = SetryTheme.spacing.space16,
            vertical = SetryTheme.spacing.space8,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) { ProfileIdentity(friend.profile, loadAvatar) }
    HorizontalDivider(color = SetryTheme.colors.divider, modifier = Modifier.padding(start = 76.dp))
}

@Composable
private fun ProfileIdentity(
    profile: PublicUserProfile,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
    avatarSize: Dp = 48.dp,
    prominent: Boolean = false,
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
            modifier = Modifier.size(avatarSize).clip(CircleShape),
            shape = CircleShape,
            color = SetryTheme.colors.primary,
            contentColor = SetryTheme.colors.onPrimary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    profile.displayName.trim().take(1).uppercase(),
                    style = if (prominent) SetryTheme.typography.screenTitle else SetryTheme.typography.sectionTitle,
                )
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
            Text(
                profile.displayName,
                style = if (prominent) SetryTheme.typography.screenTitle else SetryTheme.typography.sectionTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
                    contentPadding = PaddingValues(vertical = SetryTheme.spacing.space8),
                ) {
                    if (selectedTab == 0) item {
                        Text(
                            stringResource(R.string.friends_requests_incoming_count, state.incomingCount),
                            style = SetryTheme.typography.bodySmall,
                            color = SetryTheme.colors.textSecondary,
                            modifier = Modifier.padding(
                                horizontal = SetryTheme.spacing.space16,
                                vertical = SetryTheme.spacing.space8,
                            ).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (state.isOffline) item {
                        Box(Modifier.padding(horizontal = SetryTheme.spacing.space16)) { OfflineBanner() }
                    }
                    state.error?.let { failure -> item {
                        Box(Modifier.padding(SetryTheme.spacing.space16)) { ErrorBanner(failure) }
                    } }
                    state.status?.let { status -> item {
                        Box(Modifier.padding(horizontal = SetryTheme.spacing.space16)) { StatusAnnouncement(status) }
                    } }
                    if (requests.isEmpty()) {
                        item {
                            Text(
                                stringResource(
                                    if (selectedTab == 0) R.string.friends_requests_empty_incoming
                                    else R.string.friends_requests_empty_outgoing,
                                ),
                                style = SetryTheme.typography.body,
                                modifier = Modifier.padding(SetryTheme.spacing.space20),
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
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = SetryTheme.spacing.space8)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = SetryTheme.spacing.space16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) { ProfileIdentity(request.profile, loadAvatar) }
            if (request.direction == com.dps.setry.domain.social.api.FriendRequestDirection.INCOMING) {
                TextButton(onClick = { onDecline(request) }, enabled = mutationsEnabled) {
                    Text(stringResource(R.string.friends_decline))
                }
                TextButton(onClick = { onAccept(request) }, enabled = mutationsEnabled) {
                    Text(stringResource(R.string.friends_accept))
                }
            } else {
                TextButton(onClick = { onCancel(request) }, enabled = mutationsEnabled) {
                    Text(stringResource(R.string.friends_cancel_request))
                }
            }
        }
        Text(
            stringResource(
                R.string.friends_expires,
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(request.expiresAtEpochMillis)),
            ),
            style = SetryTheme.typography.caption,
            color = SetryTheme.colors.textSecondary,
            modifier = Modifier.padding(start = 76.dp, end = SetryTheme.spacing.space16),
        )
        HorizontalDivider(color = SetryTheme.colors.divider, modifier = Modifier.padding(start = 76.dp))
    }
}

@Composable
internal fun FriendProfileScreen(
    state: FriendProfileUiState,
    onCreateExpense: (startNew: Boolean) -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
    loadAvatar: suspend (UserId) -> ByteArray? = { null },
    onBack: () -> Unit,
) {
    var confirmation by remember { mutableStateOf<ProfileConfirmation?>(null) }
    var showExpenseChoice by rememberSaveable { mutableStateOf(false) }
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
                ProfileIdentity(
                    profile = friend.profile,
                    loadAvatar = loadAvatar,
                    avatarSize = 72.dp,
                    prominent = true,
                )
                Text(
                    stringResource(R.string.friends_relationship_friend),
                    style = SetryTheme.typography.bodySmall,
                    color = SetryTheme.colors.success,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (state.isOffline) OfflineBanner()
                HorizontalDivider(color = SetryTheme.colors.divider)
                SetryPrimaryButton(
                    text = stringResource(R.string.friends_create_expense),
                    onClick = {
                        if (state.hasExpenseDraft) showExpenseChoice = true else onCreateExpense(true)
                    },
                    enabled = !state.busy,
                )
                ProfileActionRow(
                    text = stringResource(R.string.friends_remove),
                    onClick = { confirmation = ProfileConfirmation.Remove },
                    enabled = !state.busy && !state.isOffline,
                )
                ProfileActionRow(
                    text = stringResource(R.string.friends_block),
                    onClick = { confirmation = ProfileConfirmation.Block },
                    enabled = !state.busy && !state.isOffline,
                    destructive = true,
                )
                state.error?.let { ErrorBanner(it) }
            }
        }
    }
    if (showExpenseChoice) {
        AlertDialog(
            onDismissRequest = { showExpenseChoice = false },
            title = { Text(stringResource(R.string.friends_expense_choice_title)) },
            text = { Text(stringResource(R.string.friends_expense_choice_body)) },
            dismissButton = {
                TextButton(onClick = { showExpenseChoice = false }) {
                    Text(stringResource(R.string.friends_close))
                }
            },
            confirmButton = {
                Row {
                    TextButton(
                        onClick = {
                            showExpenseChoice = false
                            onCreateExpense(false)
                        },
                    ) { Text(stringResource(R.string.friends_add_current_expense)) }
                    TextButton(
                        onClick = {
                            showExpenseChoice = false
                            onCreateExpense(true)
                        },
                    ) { Text(stringResource(R.string.friends_start_new_expense)) }
                }
            },
        )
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

@Composable
private fun ProfileActionRow(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    destructive: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = SetryTheme.spacing.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = SetryTheme.typography.body,
            color = when {
                !enabled -> SetryTheme.colors.textTertiary
                destructive -> SetryTheme.colors.error
                else -> SetryTheme.colors.textPrimary
            },
        )
    }
    HorizontalDivider(color = SetryTheme.colors.divider)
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
                contentPadding = PaddingValues(vertical = SetryTheme.spacing.space8),
            ) {
                if (state.isOffline) item {
                    Box(Modifier.padding(horizontal = SetryTheme.spacing.space16)) { OfflineBanner() }
                }
                state.error?.let { failure -> item {
                    Box(Modifier.padding(SetryTheme.spacing.space16)) { ErrorBanner(failure) }
                } }
                state.status?.let { status -> item {
                    Box(Modifier.padding(horizontal = SetryTheme.spacing.space16)) { StatusAnnouncement(status) }
                } }
                if (state.users.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.friends_blocked_empty),
                            style = SetryTheme.typography.body,
                            modifier = Modifier.padding(SetryTheme.spacing.space20),
                        )
                    }
                } else {
                    items(state.users, key = { it.profile.userId.value }) { user ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(
                                horizontal = SetryTheme.spacing.space16,
                                vertical = SetryTheme.spacing.space8,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) { ProfileIdentity(user.profile, loadAvatar) }
                            CompactAction(
                                text = stringResource(R.string.friends_unblock),
                                enabled = !state.isOffline,
                                onClick = { onUnblock(user) },
                            )
                        }
                        HorizontalDivider(color = SetryTheme.colors.divider, modifier = Modifier.padding(start = 76.dp))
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
internal fun FriendInviteShareScreen(
    state: FriendInviteShareUiState,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onCreateAnother: () -> Unit,
    onBack: () -> Unit,
) {
    SetryPinnedTopBarScaffold(
        title = stringResource(R.string.friends_invite_share_title),
        onNavigationClick = onBack,
        navigationContentDescription = stringResource(R.string.friends_back),
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(SetryTheme.spacing.space20),
            verticalArrangement = Arrangement.spacedBy(SetryTheme.spacing.space16),
        ) {
            when (state) {
                FriendInviteShareUiState.Loading -> {
                    Box(Modifier.fillMaxWidth().padding(SetryTheme.spacing.space24), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(SetryTheme.spacing.space12))
                            Text(
                                stringResource(R.string.friends_invite_creating),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }
                is FriendInviteShareUiState.Ready -> {
                    Text(
                        stringResource(R.string.friends_invite_share_heading),
                        style = SetryTheme.typography.screenTitle,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.friends_invite_ready_body),
                        style = SetryTheme.typography.body,
                        color = SetryTheme.colors.textSecondary,
                    )
                    SetryCard {
                        Text(
                            state.invite.inviteUrl,
                            style = SetryTheme.typography.bodySmall,
                        )
                        Text(
                            stringResource(
                                R.string.friends_expires,
                                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(state.invite.expiresAtEpochMillis)),
                            ),
                            style = SetryTheme.typography.caption,
                            color = SetryTheme.colors.textSecondary,
                        )
                    }
                    if (state.copied) {
                        Text(
                            stringResource(R.string.friends_invite_copied),
                            style = SetryTheme.typography.bodySmall,
                            color = SetryTheme.colors.success,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    SetryPrimaryButton(
                        text = stringResource(R.string.friends_invite_share),
                        onClick = { onShare(state.invite.inviteUrl) },
                    )
                    SetrySecondaryButton(
                        text = stringResource(R.string.friends_invite_copy),
                        onClick = { onCopy(state.invite.inviteUrl) },
                    )
                    SetryTextButton(
                        text = stringResource(R.string.friends_invite_create_another),
                        onClick = onCreateAnother,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                is FriendInviteShareUiState.RetryableFailure -> {
                    Text(
                        stringResource(R.string.friends_invite_error_title),
                        style = SetryTheme.typography.screenTitle,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(state.failure.messageResource()),
                        style = SetryTheme.typography.body,
                        color = SetryTheme.colors.textSecondary,
                    )
                    SetryPrimaryButton(
                        text = stringResource(R.string.friends_try_again),
                        onClick = onCreateAnother,
                    )
                }
                FriendInviteShareUiState.ExpiredOrInvalid -> {
                    Text(
                        stringResource(R.string.friends_invitation_unavailable_title),
                        style = SetryTheme.typography.screenTitle,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.friends_invitation_unavailable_body),
                        style = SetryTheme.typography.body,
                        color = SetryTheme.colors.textSecondary,
                    )
                    SetryPrimaryButton(
                        text = stringResource(R.string.friends_invite_create_another),
                        onClick = onCreateAnother,
                    )
                }
                FriendInviteShareUiState.LinkUnavailableAfterReplay -> {
                    Text(
                        stringResource(R.string.friends_invite_replay_title),
                        style = SetryTheme.typography.screenTitle,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.friends_invite_replay_body),
                        style = SetryTheme.typography.body,
                        color = SetryTheme.colors.textSecondary,
                    )
                    SetryPrimaryButton(
                        text = stringResource(R.string.friends_invite_create_another),
                        onClick = onCreateAnother,
                    )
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
    RelationshipState.NONE -> R.string.friends_not_connected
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
    SocialFailure.DependencyUnavailable,
    SocialFailure.InviteUnavailable,
    SocialFailure.InviteLinkAlreadyCreated,
    -> R.string.friends_error_unavailable
    else -> R.string.friends_error_generic
}

private fun AccountSessionFailureReason.diagnosticCode(): String = when (this) {
    AccountSessionFailureReason.AppAttestation -> "APP_ATTESTATION"
    AccountSessionFailureReason.Network -> "NETWORK"
    AccountSessionFailureReason.ServiceUnavailable -> "SERVICE_UNAVAILABLE"
    AccountSessionFailureReason.InvalidResponse -> "INVALID_RESPONSE"
    AccountSessionFailureReason.Unknown -> "UNKNOWN"
}
