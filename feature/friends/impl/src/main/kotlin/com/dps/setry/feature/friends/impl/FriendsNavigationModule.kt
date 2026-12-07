package com.dps.setry.feature.friends.impl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.model.UserId
import com.dps.setry.core.auth.api.AuthConfiguration
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.social.api.PendingExpenseFriendSelection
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
import com.dps.setry.feature.account.api.AccountDestination
import com.dps.setry.feature.account.api.AccountSetupDestination
import com.dps.setry.feature.account.api.AuthenticationReason
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.feature.friends.api.BlockedUsersDestination
import com.dps.setry.feature.friends.api.FriendInvitationDestination
import com.dps.setry.feature.expenseflow.api.ChoosePeopleDestination
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.feature.friends.api.FriendProfileDestination
import com.dps.setry.feature.friends.api.FriendRequestsDestination
import com.dps.setry.feature.friends.api.FriendInviteShareDestination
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
        profiles: ProfileRepository,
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
        draftRepository: ExpenseDraftRepository,
        pendingExpenseFriend: PendingExpenseFriendSelection,
        authConfiguration: AuthConfiguration,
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
                            acceptRequest,
                            declineRequest,
                            cancelRequest,
                            createInvite,
                            loadNextFriends,
                            analytics,
                            observeRequests,
                            authConfiguration.debugDiagnostics,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                val profile by profiles.observeProfile().collectAsStateWithLifecycle(initialValue = null)
                val profileAvatarBytes by produceState<ByteArray?>(
                    initialValue = null,
                    key1 = profile?.avatar?.revision,
                ) {
                    value = if (profile?.avatar?.available == true) {
                        runCatching { profiles.loadAvatar() }.getOrNull()
                    } else {
                        null
                    }
                }
                FriendsScreen(
                    state = state,
                    onQueryChange = model::setQuery,
                    onRefresh = model::refresh,
                    onLoadMore = model::loadMore,
                    onFriend = { navigator.navigate(FriendProfileDestination(it.profile.userId.value)) },
                    onSendRequest = model::sendRequest,
                    onAcceptRemote = model::acceptRemote,
                    onDeclineRemote = model::declineRemote,
                    onCancelRemote = model::cancelRemote,
                    onRequests = { navigator.navigate(FriendRequestsDestination) },
                    onInvite = { navigator.navigate(FriendInviteShareDestination) },
                    onProfile = { navigator.navigate(AccountDestination) },
                    onSignIn = {
                        navigator.navigate(ContextualGoogleSignInDestination(AuthenticationReason.Friends))
                    },
                    onSetUpProfile = {
                        navigator.navigate(AccountSetupDestination(AccountActivationReason.Friends))
                    },
                    onRetryAccess = model::retryAccess,
                    profileAvatarBytes = profileAvatarBytes,
                    profileDisplayName = profile?.displayName,
                    loadAvatar = { userId ->
                        (avatars.loadAvatar(userId) as? SocialResult.Success)?.value
                    },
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
                            draftRepository,
                            pendingExpenseFriend,
                            analytics,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                FriendProfileScreen(
                    state = state,
                    onCreateExpense = { startNew ->
                        model.prepareExpense(startNew) {
                            if (startNew) {
                                navigator.startExpenseFlow(NewExpenseDestination.fresh(destination.userId))
                            } else {
                                navigator.startExpenseFlow(NewExpenseDestination.fresh(destination.userId))
                                navigator.navigate(ChoosePeopleDestination)
                            }
                        }
                    },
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
            entry<FriendInviteShareDestination> {
                val model: FriendInviteShareViewModel = viewModel(
                    factory = friendViewModelFactory {
                        FriendInviteShareViewModel(createInvite, analytics)
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                val context = LocalContext.current
                FriendInviteShareScreen(
                    state = state,
                    onCopy = { url ->
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText(context.getString(R.string.friends_invite_share_title), url))
                        model.copied()
                    },
                    onShare = { url ->
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.friends_invite_share_subject))
                            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.friends_invite_share_text, url))
                        }
                        context.startActivity(
                            Intent.createChooser(share, context.getString(R.string.friends_invite_share)),
                        )
                        model.shared()
                    },
                    onCreateAnother = model::createLink,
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
