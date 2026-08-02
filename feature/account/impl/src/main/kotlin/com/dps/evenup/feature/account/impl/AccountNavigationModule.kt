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
import com.dps.evenup.core.auth.api.ReauthenticationManager
import com.dps.evenup.core.navigation.api.EvenUpEntryProviderInstaller
import com.dps.evenup.core.navigation.api.EvenUpNavigator
import com.dps.evenup.data.account.api.PendingAuthActionRepository
import com.dps.evenup.data.account.api.LegalAcceptanceRepository
import com.dps.evenup.data.account.api.ProfileRepository
import com.dps.evenup.domain.account.api.ActivateAccountUseCase
import com.dps.evenup.domain.account.api.CancelAccountDeletionUseCase
import com.dps.evenup.domain.account.api.ImportGooglePhotoUseCase
import com.dps.evenup.domain.account.api.RequestAccountDeletionUseCase
import com.dps.evenup.domain.account.api.ResolveAccountSessionUseCase
import com.dps.evenup.domain.account.api.UpdateProfileUseCase
import com.dps.evenup.domain.account.api.ProtectedAuthActionType
import com.dps.evenup.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.evenup.domain.account.api.SignOutUseCase
import com.dps.evenup.feature.account.api.AccountDestination
import com.dps.evenup.feature.account.api.AccountSetupDestination
import com.dps.evenup.feature.account.api.DeleteAccountDestination
import com.dps.evenup.feature.account.api.EditAccountProfileDestination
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
        reauthenticationManager: ReauthenticationManager,
        authStateObserver: AuthStateObserver,
        resolveAccount: ResolveAccountSessionUseCase,
        activateAccount: ActivateAccountUseCase,
        profileRepository: ProfileRepository,
        updateProfile: UpdateProfileUseCase,
        googlePhoto: ImportGooglePhotoUseCase,
        requestDeletion: RequestAccountDeletionUseCase,
        cancelDeletion: CancelAccountDeletionUseCase,
        signOut: SignOutUseCase,
        legal: LegalAcceptanceRepository,
        configuration: AuthConfiguration,
        pendingActions: PendingAuthActionRepository,
        resumePendingAction: ResumePendingAuthActionUseCase,
    ): EvenUpEntryProviderInstaller = EvenUpEntryProviderInstaller { scope ->
        with(scope) {
            fun accountViewModelFactory() = AuthenticationViewModel.factory(
                authenticationProvider = authenticationProvider,
                reauthenticationManager = reauthenticationManager,
                authStateObserver = authStateObserver,
                resolveAccount = resolveAccount,
                activateAccount = activateAccount,
                profileRepository = profileRepository,
                updateProfile = updateProfile,
                googlePhoto = googlePhoto,
                requestDeletion = requestDeletion,
                cancelDeletion = cancelDeletion,
                signOut = signOut,
                legal = legal,
                configuration = configuration,
            )
            entry<ContextualGoogleSignInDestination> { destination ->
                val model: AuthenticationViewModel = viewModel(
                    factory = accountViewModelFactory(),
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
                    factory = accountViewModelFactory(),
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
                    onSetUpProfile = { navigator.navigate(AccountSetupDestination()) },
                    onEditProfile = { navigator.navigate(EditAccountProfileDestination) },
                    onDeleteAccount = { navigator.navigate(DeleteAccountDestination) },
                    onCancelDeletion = { model.cancelDeletion(activity) },
                    onRetry = { model.resolveAccountState(forceRefresh = true) },
                    onBack = navigator::navigateBack,
                )
            }
            entry<AccountSetupDestination> {
                val model: AuthenticationViewModel = viewModel(factory = accountViewModelFactory())
                val state by model.state.collectAsStateWithLifecycle()
                AccountSetupScreen(
                    state = state,
                    legal = legal,
                    onDisplayNameChange = model::setDisplayName,
                    onUsernameChange = model::setUsername,
                    onCheckUsername = model::checkUsername,
                    onImportPhotoChange = model::setImportGooglePhoto,
                    onAcceptedTermsChange = model::setAcceptedTerms,
                    onContinue = { model.activate { navigator.navigateBack() } },
                    onBack = navigator::navigateBack,
                )
            }
            entry<EditAccountProfileDestination> {
                val model: AuthenticationViewModel = viewModel(factory = accountViewModelFactory())
                val state by model.state.collectAsStateWithLifecycle()
                EditAccountProfileScreen(
                    state = state,
                    onDisplayNameChange = model::setDisplayName,
                    onUsernameChange = model::setUsername,
                    onCheckUsername = model::checkUsername,
                    onSave = { model.saveProfile { navigator.navigateBack() } },
                    onImportPhoto = model::importGooglePhoto,
                    onRemovePhoto = model::removePhoto,
                    onRefresh = { model.resolveAccountState(forceRefresh = true) },
                    onBack = navigator::navigateBack,
                )
            }
            entry<DeleteAccountDestination> {
                val model: AuthenticationViewModel = viewModel(factory = accountViewModelFactory())
                val state by model.state.collectAsStateWithLifecycle()
                val activity = LocalContext.current as Activity
                DeleteAccountScreen(
                    state = state,
                    onConfirmationChange = model::setDeletionConfirmation,
                    onDelete = {
                        model.deleteAccount(activity) {
                            navigator.replaceAll(NewExpenseDestination.fresh())
                        }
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
