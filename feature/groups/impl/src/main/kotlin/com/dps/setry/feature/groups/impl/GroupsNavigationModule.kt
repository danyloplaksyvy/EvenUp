package com.dps.setry.feature.groups.impl

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.domain.balance.api.SettleUpUseCase
import com.dps.setry.domain.balance.api.resolveDisplayCurrency
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.feature.account.api.AuthenticationReason
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.feature.friends.api.FriendInviteShareDestination
import com.dps.setry.feature.groups.api.GroupDestination
import com.dps.setry.feature.groups.api.GroupsDestination
import com.dps.setry.feature.groups.api.NewGroupDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import java.util.Locale

@Module
@InstallIn(ActivityRetainedComponent::class)
object GroupsNavigationModule {
    @Provides
    @IntoSet
    @Suppress("LongParameterList")
    fun provideGroupsEntryProviderInstaller(
        navigator: SetryNavigator,
        accounts: AccountRepository,
        groups: GroupRepository,
        rules: GroupRules,
        preferences: AiExpensePreferencesRepository,
        observeFriends: ObserveFriendsUseCase,
        refreshFriends: RefreshFriendsUseCase,
        balances: BalanceRepository,
        settleUp: SettleUpUseCase,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        val displayCurrency: suspend () -> String = {
            resolveDisplayCurrency(preferences.getDefaultCurrency(), Locale.getDefault())
        }
        val signIn = { navigator.navigate(ContextualGoogleSignInDestination(AuthenticationReason.Friends)) }
        with(scope) {
            entry<GroupsDestination> {
                val model: GroupsViewModel = viewModel(
                    factory = groupViewModelFactory { GroupsViewModel(accounts, groups, rules, displayCurrency) },
                )
                val state by model.state.collectAsStateWithLifecycle()
                // Every visit refreshes the numbers (an expense or payment may have changed them).
                LaunchedEffect(model) { model.refresh() }
                GroupsScreen(
                    state = state,
                    onNewGroup = { navigator.navigate(NewGroupDestination) },
                    onSignIn = signIn,
                    onGroup = { id -> navigator.navigate(GroupDestination(id.value)) },
                    onSearch = model::toggleSearch,
                    onQuery = model::queryChanged,
                    onRetry = model::refresh,
                )
            }
            entry<NewGroupDestination> {
                val model: NewGroupViewModel = viewModel(
                    factory = groupViewModelFactory {
                        NewGroupViewModel(accounts, groups, rules, observeFriends, refreshFriends, displayCurrency)
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                LaunchedEffect(state.created) {
                    // Open the new group in place of this screen.
                    state.created?.let { id ->
                        navigator.navigateBack()
                        navigator.navigate(GroupDestination(id.value))
                    }
                }
                NewGroupScreen(
                    state = state,
                    onClose = { navigator.navigateBack() },
                    onNameChange = model::nameChanged,
                    onKind = model::kindSelected,
                    onToggle = model::toggle,
                    onShareInvite = { navigator.navigate(FriendInviteShareDestination) },
                    onCreate = model::create,
                )
            }
            entry<GroupDestination> { key ->
                val model: GroupDetailViewModel = viewModel(
                    factory = groupViewModelFactory {
                        GroupDetailViewModel(
                            GroupId(key.groupId), accounts, groups, balances, rules, settleUp, observeFriends, displayCurrency,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                // Every visit reloads: an expense may have been added from here meanwhile.
                LaunchedEffect(model) { model.load() }
                LaunchedEffect(state.left) { if (state.left) navigator.navigateBack() }
                GroupDetailScreen(
                    state = state,
                    actions = GroupDetailActions(
                        onBack = { navigator.navigateBack() },
                        onRetry = model::load,
                        onTab = model::selectTab,
                        onSettleUp = model::startSettleUp,
                        onSettleWith = model::settleWith,
                        onDismissMemberChoice = model::dismissMemberChoice,
                        onDismissSettle = model::dismissSettleUp,
                        onSelectOption = model::selectOption,
                        onEditAmount = model::editAmount,
                        onAmountChange = model::amountChanged,
                        onMethod = model::methodSelected,
                        onRecord = model::record,
                        onUndoRecorded = model::undoRecorded,
                        onDismissRecorded = model::dismissRecorded,
                        onAddPeople = model::openAddPeople,
                        onDismissAddPeople = model::dismissAddPeople,
                        onToggleCandidate = model::toggleCandidate,
                        onAddSelected = model::addSelected,
                        onShareInvite = { navigator.navigate(FriendInviteShareDestination) },
                        onLeave = model::leave,
                        onDismissLeaveFailure = model::dismissLeaveFailure,
                        onAddExpense = { navigator.startExpenseFlow(NewExpenseDestination.fresh(groupId = key.groupId)) },
                    ),
                )
            }
        }
    }
}
