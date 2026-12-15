package com.dps.setry.feature.groups.impl

import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.feature.groups.api.GroupsDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(ActivityRetainedComponent::class)
object GroupsNavigationModule {
    @Provides
    @IntoSet
    fun provideGroupsEntryProviderInstaller(
        navigator: SetryNavigator,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<GroupsDestination> {
                GroupsScreen(onAddExpense = { navigator.startExpenseFlow(NewExpenseDestination.fresh()) })
            }
        }
    }
}
