package com.dps.setry.feature.activity.impl

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.social.api.PublicSocialAvatarRepository
import com.dps.setry.domain.activity.api.ActivityTarget
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.PaymentAction
import com.dps.setry.domain.social.api.SocialResult
import com.dps.setry.feature.account.api.AccountActivationReason
import com.dps.setry.feature.account.api.AccountSetupDestination
import com.dps.setry.feature.account.api.AuthenticationReason
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.feature.activity.api.ActivityDestination
import com.dps.setry.feature.activity.api.ActivityExpenseDestination
import com.dps.setry.feature.friends.api.FriendProfileDestination
import com.dps.setry.feature.groups.api.GroupDestination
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
        balances: BalanceRepository,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<ActivityDestination> {
                val model: ActivityViewModel = viewModel(
                    factory = activityViewModelFactory {
                        ActivityViewModel(accounts, activity) { owner, paymentId, confirm ->
                            val action = if (confirm) PaymentAction.Confirm else PaymentAction.NotReceived
                            balances.changePayment(owner, paymentId, action) is BalanceResult.Success
                        }
                    },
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
                            is ActivityTarget.Payment -> navigator.navigate(FriendProfileDestination(target.friendUserId.value))
                            is ActivityTarget.Group -> navigator.navigate(GroupDestination(target.groupId))
                            ActivityTarget.Unavailable -> Unit
                        }
                    },
                    onSignIn = {
                        navigator.navigate(ContextualGoogleSignInDestination(AuthenticationReason.Friends))
                    },
                    onSetUp = {
                        navigator.navigate(AccountSetupDestination(AccountActivationReason.Friends))
                    },
                    onPaymentAction = model::respond,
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
