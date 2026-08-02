package com.dps.setry.feature.friends.impl

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.model.UserId
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.data.social.api.PublicSocialAvatarRepository
import com.dps.setry.domain.social.api.AcceptFriendInviteUseCase
import com.dps.setry.domain.social.api.AcceptFriendRequestUseCase
import com.dps.setry.domain.social.api.BlockUserUseCase
import com.dps.setry.domain.social.api.CancelFriendRequestUseCase
import com.dps.setry.domain.social.api.CreateFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendRequestUseCase
import com.dps.setry.domain.social.api.ObserveBlockedUsersUseCase
import com.dps.setry.domain.social.api.ObserveFriendRequestsUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.LoadNextFriendsUseCase
import com.dps.setry.domain.social.api.LoadNextFriendRequestsUseCase
import com.dps.setry.domain.social.api.LoadNextBlockedUsersUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.RemoveFriendUseCase
import com.dps.setry.domain.social.api.ResolveFriendInviteUseCase
import com.dps.setry.domain.social.api.SearchFriendsLocallyUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.domain.social.api.UnblockUserUseCase
import com.dps.setry.domain.social.api.SocialResult
import com.dps.setry.feature.account.api.AccountActivationReason
import com.dps.setry.feature.account.api.AccountSetupDestination
import com.dps.setry.feature.account.api.AuthenticationReason
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.feature.friends.api.BlockedUsersDestination
import com.dps.setry.feature.friends.api.FriendInvitationDestination
import com.dps.setry.feature.friends.api.FriendProfileDestination
import com.dps.setry.feature.friends.api.FriendRequestsDestination
import com.dps.setry.feature.friends.api.FriendsDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(ActivityRetainedComponent::class)
object FriendsNavigationModule {
    @Provides
    @IntoSet
    @Suppress("LongParameterList")
    fun provideFriendsEntryProviderInstaller(
        navigator: SetryNavigator,
        accounts: AccountRepository,
        pendingInvite: PendingFriendInviteRepository,
        searchLocal: SearchFriendsLocallyUseCase,
        searchRemote: SearchUserByUsernameUseCase,
        observeFriends: ObserveFriendsUseCase,
        observeRequests: ObserveFriendRequestsUseCase,
        observeBlocked: ObserveBlockedUsersUseCase,
        refreshFriends: RefreshFriendsUseCase,
        sendRequest: SendFriendRequestUseCase,
        acceptRequest: AcceptFriendRequestUseCase,
        declineRequest: DeclineFriendRequestUseCase,
        cancelRequest: CancelFriendRequestUseCase,
        removeFriend: RemoveFriendUseCase,
        blockUser: BlockUserUseCase,
        unblockUser: UnblockUserUseCase,
        createInvite: CreateFriendInviteUseCase,
        resolveInvite: ResolveFriendInviteUseCase,
        acceptInvite: AcceptFriendInviteUseCase,
        declineInvite: DeclineFriendInviteUseCase,
        loadNextFriends: LoadNextFriendsUseCase,
        loadNextRequests: LoadNextFriendRequestsUseCase,
        loadNextBlocked: LoadNextBlockedUsersUseCase,
        analytics: SocialAnalytics,
        avatars: PublicSocialAvatarRepository,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<FriendsDestination> {
                val model: FriendsViewModel = viewModel(
                    factory = friendViewModelFactory {
                        FriendsViewModel(
                            accounts,
                            searchLocal,
                            searchRemote,
                            refreshFriends,
                            sendRequest,
                            createInvite,
                            loadNextFriends,
                            analytics,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                val context = LocalContext.current
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }
                FriendsScreen(
                    state = state,
                    onQueryChange = model::setQuery,
                    onRefresh = model::refresh,
                    onLoadMore = model::loadMore,
                    onFriend = { navigator.navigate(FriendProfileDestination(it.profile.userId.value)) },
                    onSendRequest = model::sendRequest,
                    onCreateInvite = model::createInvite,
                    onShareInvite = { url ->
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.friends_invite_share_subject))
                            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.friends_invite_share_text, url))
                        }
                        context.startActivity(Intent.createChooser(share, context.getString(R.string.friends_invite_share)))
                    },
                    onInviteShared = model::inviteShared,
                    onClearInvite = model::clearInvite,
                    loadAvatar = { userId ->
                        (avatars.loadAvatar(userId) as? SocialResult.Success)?.value
                    },
                    onBack = navigator::navigateBack,
                )
            }
            entry<FriendRequestsDestination> {
                val model: FriendRequestsViewModel = viewModel(
                    factory = friendViewModelFactory {
                        FriendRequestsViewModel(
                            accounts,
                            observeRequests,
                            refreshFriends,
                            acceptRequest,
                            declineRequest,
                            cancelRequest,
                            loadNextRequests,
                            analytics,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }
                FriendRequestsScreen(
                    state = state,
                    onRefresh = model::refresh,
                    onAccept = model::accept,
                    onDecline = model::decline,
                    onCancel = model::cancel,
                    onLoadMore = model::loadMore,
                    loadAvatar = { userId ->
                        (avatars.loadAvatar(userId) as? SocialResult.Success)?.value
                    },
                    onBack = navigator::navigateBack,
                )
            }
            entry<FriendProfileDestination> { destination ->
                val model: FriendProfileViewModel = viewModel(
                    key = "friend-profile-${destination.userId}",
                    factory = friendViewModelFactory {
                        FriendProfileViewModel(
                            UserId(destination.userId),
                            accounts,
                            observeFriends,
                            removeFriend,
                            blockUser,
                            analytics,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                FriendProfileScreen(
                    state = state,
                    onRemove = { model.remove(navigator::navigateBack) },
                    onBlock = { model.block(navigator::navigateBack) },
                    loadAvatar = { userId ->
                        (avatars.loadAvatar(userId) as? SocialResult.Success)?.value
                    },
                    onBack = navigator::navigateBack,
                )
            }
            entry<BlockedUsersDestination> {
                val model: BlockedUsersViewModel = viewModel(
                    factory = friendViewModelFactory {
                        BlockedUsersViewModel(
                            accounts,
                            observeBlocked,
                            refreshFriends,
                            unblockUser,
                            loadNextBlocked,
                            analytics,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }
                BlockedUsersScreen(
                    state = state,
                    onRefresh = model::refresh,
                    onUnblock = model::unblock,
                    onLoadMore = model::loadMore,
                    loadAvatar = { userId ->
                        (avatars.loadAvatar(userId) as? SocialResult.Success)?.value
                    },
                    onBack = navigator::navigateBack,
                )
            }
            entry<FriendInvitationDestination> {
                val model: FriendInvitationViewModel = viewModel(
                    factory = friendViewModelFactory {
                        FriendInvitationViewModel(
                            accounts,
                            pendingInvite,
                            resolveInvite,
                            acceptInvite,
                            declineInvite,
                            analytics,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                FriendInvitationScreen(
                    state = state,
                    onSignIn = {
                        navigator.navigate(ContextualGoogleSignInDestination(AuthenticationReason.FriendInvite))
                    },
                    onSetUpProfile = {
                        navigator.navigate(AccountSetupDestination(AccountActivationReason.Friends))
                    },
                    onAccept = model::accept,
                    onDecline = model::decline,
                    onRetry = model::retry,
                    onDone = navigator::navigateBack,
                    loadAvatar = { userId ->
                        (avatars.loadAvatar(userId) as? SocialResult.Success)?.value
                    },
                    onBack = navigator::navigateBack,
                )
            }
        }
    }
}
