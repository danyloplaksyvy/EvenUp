package com.dps.setry.feature.friends.impl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.model.UserId
import com.dps.setry.core.auth.api.AuthConfiguration
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.data.account.api.AccountRepository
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
import com.dps.setry.feature.expenseflow.api.SplitDestination
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.data.balance.api.ContactDiscoveryRepository
import com.dps.setry.data.balance.api.DeviceContactsReader
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.balance.api.FilterFriendBalancesUseCase
import com.dps.setry.domain.balance.api.SettleUpUseCase
import com.dps.setry.domain.balance.api.SplitLedgerUseCase
import com.dps.setry.feature.friends.api.FriendProfileDestination
import com.dps.setry.feature.friends.api.FriendRequestsDestination
import com.dps.setry.feature.friends.api.FindFriendsFromContactsDestination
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
        balanceRepository: BalanceRepository,
        preferences: AiExpensePreferencesRepository,
        filterBalances: FilterFriendBalancesUseCase,
        splitLedger: SplitLedgerUseCase,
        settleUp: SettleUpUseCase,
        contactDiscovery: ContactDiscoveryRepository,
        deviceContacts: DeviceContactsReader,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<FindFriendsFromContactsDestination> {
                val model: ContactsMatchingViewModel = viewModel(
                    factory = friendViewModelFactory {
                        ContactsMatchingViewModel(contactDiscovery, deviceContacts, sendRequest)
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                ContactsMatchingScreen(
                    state = state,
                    onBack = navigator::navigateBack,
                    onDiscoverableChange = model::setDiscoverable,
                    onScan = model::scan,
                    onPermissionDenied = model::permissionDenied,
                    onAddFriend = model::addFriend,
                )
            }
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
                val balancesModel: FriendBalancesViewModel = viewModel(
                    factory = friendViewModelFactory {
                        FriendBalancesViewModel(accounts, balanceRepository, preferences, filterBalances)
                    },
                )
                val balances by balancesModel.state.collectAsStateWithLifecycle()
                // Each visit refreshes friends and requests (a request or acceptance may have
                // arrived since the app came to the foreground).
                LaunchedEffect(model) { model.onEnter() }
                AskForNotificationsWhenOwed(
                    moneyOwedToYou = balances.overview?.friends.orEmpty().any { friend ->
                        friend.balances.any { it.amountMinor > 0 }
                    },
                )
                FriendsScreen(
                    balances = balances,
                    rows = balancesModel.rows(state.localFriends, balances),
                    onFilter = balancesModel::setFilter,
                    state = state,
                    onQueryChange = model::setQuery,
                    onRefresh = {
                        model.refresh()
                        balancesModel.refresh()
                    },
                    onLoadMore = model::loadMore,
                    onFriend = { navigator.navigate(FriendProfileDestination(it.profile.userId.value)) },
                    onSendRequest = model::sendRequest,
                    onAcceptRemote = model::acceptRemote,
                    onDeclineRemote = model::declineRemote,
                    onCancelRemote = model::cancelRemote,
                    onRequests = { navigator.navigate(FriendRequestsDestination) },
                    onInvite = { navigator.navigate(FriendInviteShareDestination) },
                    onFindContacts = { navigator.navigate(FindFriendsFromContactsDestination) },
                    onProfile = { navigator.navigate(AccountDestination) },
                    onSignIn = {
                        navigator.navigate(ContextualGoogleSignInDestination(AuthenticationReason.Friends))
                    },
                    onSetUpProfile = {
                        navigator.navigate(AccountSetupDestination(AccountActivationReason.Friends))
                    },
                    onRetryAccess = model::retryAccess,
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
                val askForNotifications = rememberNotificationPermissionRequest()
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
                val balanceModel: FriendBalanceDetailViewModel = viewModel(
                    key = "friend-balance-${destination.userId}",
                    factory = friendViewModelFactory {
                        FriendBalanceDetailViewModel(
                            UserId(destination.userId),
                            accounts,
                            balanceRepository,
                            preferences,
                            filterBalances,
                            splitLedger,
                            settleUp,
                        )
                    },
                )
                val balance by balanceModel.state.collectAsStateWithLifecycle()
                val friendName = balance.ledger?.friend?.displayName ?: state.friend?.profile?.displayName.orEmpty()
                val square = balance.allSquare
                if (square != null) {
                    AllSquareScreen(
                        state = square,
                        friendName = friendName,
                        friendId = destination.userId,
                        onDone = balanceModel::dismissAllSquare,
                        onUndo = balanceModel::undoRecorded,
                    )
                } else {
                    FriendDetailScreen(
                        profile = state,
                        balance = balance,
                        onBack = navigator::navigateBack,
                        onAddExpense = { startNew ->
                            model.prepareExpense(startNew) {
                                navigator.startExpenseFlow(NewExpenseDestination.fresh(destination.userId))
                                if (!startNew) navigator.navigate(SplitDestination)
                            }
                        },
                        onSettleUp = balanceModel::openSettleUp,
                        onPaymentAction = balanceModel::changePayment,
                        onRetry = balanceModel::load,
                        onRemove = { model.remove(navigator::navigateBack) },
                        onBlock = { model.block(navigator::navigateBack) },
                        onRemind = {
                            askForNotifications()
                            balanceModel.sendReminder()
                        },
                    )
                }
                balance.settle?.let { sheet ->
                    SettleUpSheet(
                        state = sheet,
                        friendName = friendName,
                        friendId = destination.userId,
                        onSelectOption = balanceModel::selectOption,
                        onEditAmount = balanceModel::editAmount,
                        onAmountChange = balanceModel::amountChanged,
                        onMethod = balanceModel::methodSelected,
                        onRecord = {
                            // Asked here, in context: the friend's reply arrives as a notification.
                            askForNotifications()
                            balanceModel.record()
                        },
                        onDismiss = balanceModel::dismissSettleUp,
                    )
                }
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
