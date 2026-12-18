package com.dps.setry.feature.account.impl

import com.dps.setry.feature.account.api.EmailCodeDestination
import com.dps.setry.core.datastore.api.AppearanceSettings
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import com.dps.setry.feature.subscription.api.ProDestination
import com.dps.setry.feature.subscription.api.ProReason
import com.dps.setry.core.auth.api.CustomTokenAuthenticator
import com.dps.setry.data.account.api.EmailCodeRepository
import android.app.Activity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.ui.NavDisplay
import com.dps.setry.core.auth.api.AuthConfiguration
import com.dps.setry.core.auth.api.AuthStateObserver
import com.dps.setry.core.auth.api.AuthenticationProvider
import com.dps.setry.core.auth.api.ReauthenticationManager
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.core.navigation.api.TopLevelDestination
import com.dps.setry.data.account.api.PendingAuthActionRepository
import com.dps.setry.data.account.api.LegalAcceptanceRepository
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.domain.account.api.ActivateAccountUseCase
import com.dps.setry.domain.account.api.CancelAccountDeletionUseCase
import com.dps.setry.domain.account.api.ImportGooglePhotoUseCase
import com.dps.setry.domain.account.api.RequestAccountDeletionUseCase
import com.dps.setry.domain.account.api.ResolveAccountSessionUseCase
import com.dps.setry.domain.account.api.UpdateProfileUseCase
import com.dps.setry.domain.account.api.ProtectedAuthActionType
import com.dps.setry.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.setry.domain.account.api.SignOutUseCase
import com.dps.setry.feature.account.api.AccountDestination
import com.dps.setry.feature.account.api.AccountActivationReason
import com.dps.setry.feature.account.api.AccountSetupDestination
import com.dps.setry.feature.account.api.OnboardingDestination
import com.dps.setry.feature.account.api.SignUpDestination
import com.dps.setry.feature.account.api.AuthenticationReason
import com.dps.setry.feature.account.api.DeleteAccountDestination
import com.dps.setry.feature.account.api.EditAccountProfileDestination
import com.dps.setry.feature.account.api.ContextualGoogleSignInDestination
import com.dps.setry.feature.expenseflow.api.DescribeExpenseDestination
import com.dps.setry.feature.expenseflow.api.NewExpenseDestination
import com.dps.setry.feature.expenseflow.api.ReceiptScanDestination
import com.dps.setry.core.model.UserId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.social.api.ObserveFriendRequestsUseCase
import com.dps.setry.feature.friends.api.BlockedUsersDestination
import com.dps.setry.feature.friends.api.FriendRequestsDestination
import com.dps.setry.feature.friends.api.FriendsDestination
import com.dps.setry.core.push.api.PushNotificationSwitch
import com.dps.setry.data.expenseinput.api.AiExpensePreferencesRepository
import com.dps.setry.domain.account.api.FirstRunRules
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@Module
@InstallIn(ActivityRetainedComponent::class)
object AccountNavigationModule {
    @Provides
    @IntoSet
    fun provideAccountEntryProviderInstaller(
        navigator: SetryNavigator,
        authenticationProvider: AuthenticationProvider,
        appearanceSettings: AppearanceSettings,
        entitlements: EntitlementRepository,
        resolveFeatureAccess: ResolveFeatureAccessUseCase,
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
        observeFriendRequests: ObserveFriendRequestsUseCase,
        firstRunRules: FirstRunRules,
        pushSwitch: PushNotificationSwitch,
        expensePreferences: AiExpensePreferencesRepository,
        emailCodes: EmailCodeRepository,
        customTokenAuthenticator: CustomTokenAuthenticator,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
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
                firstRunRules = firstRunRules,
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
                        model.authenticate(activity) { accountState ->
                            when (accountState) {
                                AccountSessionState.ActivationRequired -> if (
                                    destination.reason == AuthenticationReason.Friends ||
                                    destination.reason == AuthenticationReason.FriendInvite
                                ) {
                                    navigator.navigate(AccountSetupDestination(AccountActivationReason.Friends))
                                } else {
                                    continuePendingAction(
                                        navigator,
                                        pendingActions,
                                        resumePendingAction,
                                    )
                                }
                                is AccountSessionState.Ready,
                                is AccountSessionState.Offline,
                                -> continuePendingAction(
                                    navigator,
                                    pendingActions,
                                    resumePendingAction,
                                )
                                is AccountSessionState.Failed,
                                is AccountSessionState.DeletionPending,
                                AccountSessionState.GoogleOnly,
                                AccountSessionState.SignedOut,
                                AccountSessionState.Resolving,
                                -> if (
                                    destination.reason == AuthenticationReason.Friends ||
                                    destination.reason == AuthenticationReason.FriendInvite
                                ) navigator.navigateBack()
                            }
                        }
                    },
                    onCancel = cancelAuthentication,
                )
            }
            // Onboarding opens over Home at first start: no fade, so Home never shows through.
            entry<OnboardingDestination>(
                metadata = NavDisplay.transitionSpec { EnterTransition.None togetherWith ExitTransition.None },
            ) {
                OnboardingScreen(
                    // Figma: Skip and Get started both lead to Log in or sign up; Not now there goes Home.
                    onSkip = {
                        navigator.navigateBack()
                        navigator.navigate(SignUpDestination)
                    },
                    onGetStarted = {
                        navigator.navigateBack()
                        navigator.navigate(SignUpDestination)
                    },
                )
            }
            entry<SignUpDestination> {
                val model: AuthenticationViewModel = viewModel(factory = accountViewModelFactory())
                val state by model.state.collectAsStateWithLifecycle()
                val activity = LocalContext.current as Activity
                val emailModel: EmailCodeViewModel = viewModel(
                    factory = EmailCodeViewModel.factory(emailCodes, customTokenAuthenticator, resolveAccount),
                )
                val emailState by emailModel.state.collectAsStateWithLifecycle()
                SignUpScreen(
                    state = state,
                    email = emailState,
                    emailSignInEnabled = configuration.emailSignInEnabled,
                    onEmailChange = emailModel::setEmail,
                    onSendCode = {
                        emailModel.sendCode { email, resendAfterSeconds ->
                            navigator.navigate(EmailCodeDestination(email, resendAfterSeconds))
                        }
                    },
                    termsUrl = legal.termsUrl,
                    privacyUrl = legal.privacyUrl,
                    onGoogle = {
                        model.authenticate(activity) { accountState ->
                            navigator.navigateBack()
                            // New to Split Pay: set up the profile. Anyone else lands on Home.
                            if (accountState == AccountSessionState.ActivationRequired) {
                                navigator.navigate(AccountSetupDestination(termsShown = true))
                            }
                        }
                    },
                    onNotNow = { navigator.navigateBack() },
                )
            }
            entry<EmailCodeDestination> { destination ->
                val model: EmailCodeViewModel = viewModel(
                    factory = EmailCodeViewModel.factory(
                        emailCodes,
                        customTokenAuthenticator,
                        resolveAccount,
                        initialEmail = destination.email,
                        initialResendInSeconds = destination.resendAfterSeconds,
                    ),
                )
                val state by model.state.collectAsStateWithLifecycle()
                EmailCodeScreen(
                    state = state,
                    onDigit = { digit ->
                        model.typeDigit(digit) { accountState ->
                            // Leave Check your email and Log in or sign up.
                            navigator.navigateBack()
                            navigator.navigateBack()
                            // New to Split Pay: set up the profile. Anyone else lands on Home.
                            if (accountState == AccountSessionState.ActivationRequired) {
                                navigator.navigate(AccountSetupDestination(termsShown = true))
                            }
                        }
                    },
                    onDelete = model::deleteDigit,
                    onResend = model::resendCode,
                    onBack = { navigator.navigateBack() },
                )
            }
            entry<AccountDestination> {
                val model: AuthenticationViewModel = viewModel(
                    factory = accountViewModelFactory(),
                )
                val state by model.state.collectAsStateWithLifecycle()
                val activity = LocalContext.current as Activity
                val socialOwner = when (val account = state.accountSession) {
                    is AccountSessionState.Ready -> UserId(account.account.id.value)
                    is AccountSessionState.Offline -> UserId(account.account.id.value)
                    else -> null
                }
                val settingsModel: ProfileSettingsViewModel = viewModel(
                    factory = ProfileSettingsViewModel.factory(
                        profileRepository,
                        pushSwitch,
                        expensePreferences,
                        appearanceSettings,
                        socialOwner?.let { owner ->
                            entitlements.observe(owner).map { resolveFeatureAccess(it, PaidFeature.DarkTheme) }
                        } ?: flowOf(FeatureAccess.Unlimited),
                    ),
                )
                val settings by settingsModel.state.collectAsStateWithLifecycle()
                val incomingCount by remember(socialOwner) {
                    socialOwner?.let(observeFriendRequests::observeIncomingCount) ?: flowOf(0)
                }.collectAsStateWithLifecycle(initialValue = 0)
                AccountScreen(
                    state = state,
                    onSignIn = {
                        model.authenticate(activity) { accountState ->
                            if (accountState is AccountSessionState.ActivationRequired) {
                                navigator.navigate(AccountSetupDestination())
                            }
                        }
                    },
                    onSignOut = {
                        model.signOut { Unit }
                    },
                    onSetUpProfile = { navigator.navigate(AccountSetupDestination()) },
                    onEditProfile = { navigator.navigate(EditAccountProfileDestination) },
                    onDeleteAccount = { navigator.navigate(DeleteAccountDestination) },
                    onCancelDeletion = { model.cancelDeletion(activity) },
                    onRetry = { model.resolveAccountState(forceRefresh = true) },
                    friendsAvailable = socialOwner != null,
                    incomingRequestCount = incomingCount,
                    onFriends = { navigator.navigate(FriendsDestination) },
                    onRequests = { navigator.navigate(FriendRequestsDestination) },
                    onBlockedUsers = { navigator.navigate(BlockedUsersDestination) },
                    termsUrl = legal.termsUrl,
                    privacyUrl = legal.privacyUrl,
                    settings = settings,
                    onPickCharacter = { key, onSaved ->
                        settingsModel.pickCharacter(key) { profile ->
                            model.profileSaved(profile)
                            onSaved()
                        }
                    },
                    onNotifications = settingsModel::setNotificationsEnabled,
                    onCurrency = settingsModel::setCurrency,
                    onPro = { navigator.navigate(ProDestination()) },
                    onDarkTheme = { dark ->
                        settingsModel.setDarkTheme(dark) { navigator.navigate(ProDestination(ProReason.DarkTheme)) }
                    },
                    onBack = navigator::navigateBack,
                )
            }
            entry<AccountSetupDestination> { destination ->
                val model: AuthenticationViewModel = viewModel(factory = accountViewModelFactory())
                val state by model.state.collectAsStateWithLifecycle()
                PickCharacterScreen(
                    state = state,
                    showTerms = !destination.termsShown,
                    termsUrl = legal.termsUrl,
                    privacyUrl = legal.privacyUrl,
                    onNameChange = model::setDisplayName,
                    onStart = { character -> model.startSplitting(character) { navigator.navigateBack() } },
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
                            navigator.resetExpenseFlow(NewExpenseDestination.fresh())
                        }
                    },
                    onBack = navigator::navigateBack,
                )
            }
        }
    }
}

private suspend fun continuePendingAction(
    navigator: SetryNavigator,
    pendingActions: PendingAuthActionRepository,
    resumePendingAction: ResumePendingAuthActionUseCase,
) {
    val pending = pendingActions.get()
    when (pending?.type) {
        ProtectedAuthActionType.OpenReceiptScan -> {
            val claimed = resumePendingAction.claim(pending.id)
            if (claimed != null) resumePendingAction.complete(claimed.id)
            navigator.resetExpenseFlow(NewExpenseDestination.fresh())
            navigator.navigate(ReceiptScanDestination)
        }
        ProtectedAuthActionType.SubmitAiDescription,
        ProtectedAuthActionType.SubmitAiClarification,
        -> {
            // Describe it resumes the pending request; it sits on top of the Amount screen.
            navigator.resetExpenseFlow(NewExpenseDestination.fresh())
            navigator.navigate(DescribeExpenseDestination)
        }
        null -> navigator.navigateBack()
    }
}
