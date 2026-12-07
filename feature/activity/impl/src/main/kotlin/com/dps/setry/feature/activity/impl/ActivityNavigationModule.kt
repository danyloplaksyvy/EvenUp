package com.dps.setry.feature.activity.impl

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.social.api.PublicSocialAvatarRepository
import com.dps.setry.domain.activity.api.ActivityTarget
import com.dps.setry.domain.social.api.SocialResult
import com.dps.setry.feature.account.api.AccountActivationReason
import com.dps.setry.feature.account.api.AccountSetupDestination
import com.dps.setry.feature.account.api.AuthenticationReason
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.feature.activity.api.ActivityDestination
import com.dps.setry.feature.activity.api.ActivityExpenseDestination
import com.dps.setry.feature.friends.api.FriendProfileDestination
import com.dps.setry.feature.friends.api.FriendRequestsDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(ActivityRetainedComponent::class)
object ActivityNavigationModule {
    @Provides
    @IntoSet
    fun provideActivityEntryProviderInstaller(
        navigator: SetryNavigator,
        accounts: AccountRepository,
        activity: ActivityRepository,
        expenses: ExpenseRepository,
        avatars: PublicSocialAvatarRepository,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<ActivityDestination> {
                val model: ActivityViewModel = viewModel(
                    factory = activityViewModelFactory { ActivityViewModel(accounts, activity) },
                )
                val state by model.state.collectAsStateWithLifecycle()
                LaunchedEffect(state.feed.lastSuccessfulSyncEpochMillis) { model.firstPageDisplayed() }
                ActivityScreen(
                    state = state,
                    onRefresh = model::refresh,
                    onLoadMore = model::loadMore,
                    onEvent = { event ->
                        when (val target = event.target) {
                            is ActivityTarget.Expense -> navigator.navigate(ActivityExpenseDestination(target.expenseId))
                            is ActivityTarget.FriendRequest -> navigator.navigate(FriendRequestsDestination)
                            is ActivityTarget.FriendProfile -> navigator.navigate(FriendProfileDestination(target.userId.value))
                            ActivityTarget.Unavailable -> Unit
                        }
                    },
                    onSignIn = {
                        navigator.navigate(ContextualGoogleSignInDestination(AuthenticationReason.Friends))
                    },
                    onSetUp = {
                        navigator.navigate(AccountSetupDestination(AccountActivationReason.Friends))
                    },
                    loadActorAvatar = { userId ->
                        (avatars.loadAvatar(userId) as? SocialResult.Success)?.value
                    },
                )
            }
            entry<ActivityExpenseDestination> { destination ->
                val model: ExpenseDetailViewModel = viewModel(
                    key = "activity-expense-${destination.expenseId}",
                    factory = activityViewModelFactory {
                        ExpenseDetailViewModel(destination.expenseId, expenses)
                    },
                )
                val state by model.state.collectAsStateWithLifecycle()
                ExpenseDetailScreen(state, navigator::navigateBack)
            }
        }
    }
}
