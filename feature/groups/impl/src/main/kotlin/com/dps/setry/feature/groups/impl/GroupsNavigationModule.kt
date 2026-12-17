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
import com.dps.setry.domain.balance.api.resolveDisplayCurrency
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.feature.account.api.AuthenticationReason
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.feature.friends.api.FriendInviteShareDestination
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
                    onGroup = { },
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
                    if (state.created != null) navigator.navigateBack()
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
        }
    }
}
