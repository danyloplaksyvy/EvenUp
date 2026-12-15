package com.dps.setry.di

import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.navigation.api.TopLevelDestination
import com.dps.setry.core.navigation.impl.DefaultSetryNavigator
import com.dps.setry.feature.activity.api.ActivityDestination
import com.dps.setry.feature.friends.api.FriendsDestination
import com.dps.setry.feature.groups.api.GroupsDestination
import com.dps.setry.feature.home.api.HomeDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.hilt.android.scopes.ActivityRetainedScoped

@Module
@InstallIn(ActivityRetainedComponent::class)
object NavigationModule {
    @Provides
    @ActivityRetainedScoped
    fun provideSetryNavigator(): SetryNavigator = DefaultSetryNavigator(
        mapOf(
            TopLevelDestination.HOME to HomeDestination,
            TopLevelDestination.GROUPS to GroupsDestination,
            TopLevelDestination.FRIENDS to FriendsDestination,
            TopLevelDestination.ACTIVITY to ActivityDestination,
        ),
    )
}
