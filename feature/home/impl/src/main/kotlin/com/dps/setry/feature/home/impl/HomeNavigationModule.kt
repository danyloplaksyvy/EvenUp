package com.dps.setry.feature.home.impl

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.navigation.api.TopLevelDestination
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.balance.api.FilterFriendBalancesUseCase
import com.dps.setry.domain.balance.api.resolveDisplayCurrency
import com.dps.setry.feature.friends.api.FriendProfileDestination
import java.util.Locale
import com.dps.setry.feature.account.api.AccountDestination
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.feature.groups.api.NewGroupDestination
import com.dps.setry.feature.home.api.HomeDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(ActivityRetainedComponent::class)
object HomeNavigationModule {
    @Provides
    @IntoSet
    fun provideHomeEntryProviderInstaller(
        navigator: SetryNavigator,
        accounts: AccountRepository,
        activity: ActivityRepository,
        balances: BalanceRepository,
        preferences: AiExpensePreferencesRepository,
        filterBalances: FilterFriendBalancesUseCase,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<HomeDestination> {
                val model: HomeViewModel = viewModel(
                    factory = homeViewModelFactory {
                        HomeViewModel(
                            accounts = accounts,
                            activity = activity,
                            balances = balances,
                            displayCurrency = {
                                resolveDisplayCurrency(preferences.getDefaultCurrency(), Locale.getDefault())
                            },
                            filterBalances = filterBalances,
                        )
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                // Every visit refreshes the numbers (a payment may have changed them meanwhile).
                LaunchedEffect(model) { model.refresh() }
                HomeScreen(
                    state = state,
                    onProfile = { navigator.navigate(AccountDestination) },
                    onActivity = { navigator.selectTopLevel(TopLevelDestination.ACTIVITY) },
                    onAddExpense = { navigator.startExpenseFlow(NewExpenseDestination.fresh()) },
                    onCreateGroup = {
                        // Signed out, the Groups tab asks to sign in first; signed in, it opens New group.
                        navigator.selectTopLevel(TopLevelDestination.GROUPS)
                        if (state.characterKey != null) navigator.navigate(NewGroupDestination)
                    },
                    onFriend = { userId -> navigator.navigate(FriendProfileDestination(userId)) },
                    onSeeAllFriends = { navigator.selectTopLevel(TopLevelDestination.FRIENDS) },
                )
            }
        }
    }
}
