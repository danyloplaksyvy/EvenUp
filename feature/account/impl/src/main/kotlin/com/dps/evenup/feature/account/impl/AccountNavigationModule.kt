package com.dps.evenup.feature.account.impl

import android.app.Activity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.evenup.core.auth.api.AuthConfiguration
import com.dps.evenup.core.auth.api.AuthStateObserver
import com.dps.evenup.core.auth.api.AuthenticationProvider
import com.dps.evenup.core.navigation.api.EvenUpEntryProviderInstaller
import com.dps.evenup.core.navigation.api.EvenUpNavigator
import com.dps.evenup.data.account.api.PendingAuthActionRepository
import com.dps.evenup.domain.account.api.ProtectedAuthActionType
import com.dps.evenup.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.evenup.domain.account.api.SignOutUseCase
import com.dps.evenup.feature.account.api.AccountDestination
import com.dps.evenup.feature.account.api.ContextualGoogleSignInDestination
import com.dps.evenup.feature.expenseflow.api.NewExpenseDestination
import com.dps.evenup.feature.expenseflow.api.ReceiptScanDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.launch

@Module
@InstallIn(ActivityRetainedComponent::class)
object AccountNavigationModule {
    @Provides
    @IntoSet
    fun provideAccountEntryProviderInstaller(
        navigator: EvenUpNavigator,
        authenticationProvider: AuthenticationProvider,
        authStateObserver: AuthStateObserver,
        signOut: SignOutUseCase,
        configuration: AuthConfiguration,
        pendingActions: PendingAuthActionRepository,
        resumePendingAction: ResumePendingAuthActionUseCase,
    ): EvenUpEntryProviderInstaller = EvenUpEntryProviderInstaller { scope ->
        with(scope) {
            entry<ContextualGoogleSignInDestination> { destination ->
                val model: AuthenticationViewModel = viewModel(
                    factory = AuthenticationViewModel.factory(
                        authenticationProvider,
                        authStateObserver,
                        signOut,
                        configuration,
                    ),
                )
                val state by model.state.collectAsStateWithLifecycle()
                val activity = LocalContext.current as Activity
                val coroutineScope = rememberCoroutineScope()
                var cancellationStarted by remember { mutableStateOf(false) }
                val cancelAuthentication = {
                    if (!cancellationStarted) {
                        cancellationStarted = true
                        coroutineScope.launch {
                            pendingActions.clear()
                            navigator.navigateBack()
                        }
                    }
                }
                ContextualGoogleSignInScreen(
                    state = state,
                    reason = destination.reason,
                    onGoogle = {
                        model.authenticate(activity) {
                            continuePendingAction(
                                navigator,
                                pendingActions,
                                resumePendingAction,
                            )
                        }
                    },
                    onCancel = cancelAuthentication,
                )
            }
            entry<AccountDestination> {
                val model: AuthenticationViewModel = viewModel(
                    factory = AuthenticationViewModel.factory(
                        authenticationProvider,
                        authStateObserver,
                        signOut,
                        configuration,
                    ),
                )
                val state by model.state.collectAsStateWithLifecycle()
                val activity = LocalContext.current as Activity
                AccountScreen(
                    state = state,
                    onSignIn = {
                        model.authenticate(activity) { Unit }
                    },
                    onSignOut = {
                        model.signOut { Unit }
                    },
                    onBack = navigator::navigateBack,
                )
            }
        }
    }
}

private suspend fun continuePendingAction(
    navigator: EvenUpNavigator,
    pendingActions: PendingAuthActionRepository,
    resumePendingAction: ResumePendingAuthActionUseCase,
) {
    val pending = pendingActions.get()
    when (pending?.type) {
        ProtectedAuthActionType.OpenReceiptScan -> {
            val claimed = resumePendingAction.claim(pending.id)
            if (claimed != null) resumePendingAction.complete(claimed.id)
            navigator.replaceAll(NewExpenseDestination.fresh())
            navigator.navigate(ReceiptScanDestination)
        }
        ProtectedAuthActionType.SubmitAiDescription,
        ProtectedAuthActionType.SubmitAiClarification,
        -> navigator.replaceAll(NewExpenseDestination.fresh())
        null -> navigator.navigateBack()
    }
}
