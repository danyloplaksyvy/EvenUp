package com.dps.setry.di

import androidx.navigation3.runtime.NavKey
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.navigation.api.SetryStartDestination
import com.dps.setry.core.navigation.impl.DefaultSetryNavigator
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.hilt.android.scopes.ActivityRetainedScoped

@Module
@InstallIn(ActivityRetainedComponent::class)
object NavigationModule {
    @Provides
    @SetryStartDestination
    fun provideStartDestination(): NavKey = NewExpenseDestination.fresh()

    @Provides
    @ActivityRetainedScoped
    fun provideSetryNavigator(
        @SetryStartDestination startDestination: NavKey,
    ): SetryNavigator = DefaultSetryNavigator(startDestination)
}
