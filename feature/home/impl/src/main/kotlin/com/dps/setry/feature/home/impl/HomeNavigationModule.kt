package com.dps.setry.feature.home.impl

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.navigation.api.TopLevelDestination
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.feature.account.api.AccountDestination
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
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
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<HomeDestination> {
                val model: HomeViewModel = viewModel(
                    factory = homeViewModelFactory { HomeViewModel(accounts, activity) },
                )
                val state by model.state.collectAsStateWithLifecycle()
                HomeScreen(
                    state = state,
                    onProfile = { navigator.navigate(AccountDestination) },
                    onActivity = { navigator.selectTopLevel(TopLevelDestination.ACTIVITY) },
                    onAddExpense = { navigator.startExpenseFlow(NewExpenseDestination.fresh()) },
                )
            }
        }
    }
}
