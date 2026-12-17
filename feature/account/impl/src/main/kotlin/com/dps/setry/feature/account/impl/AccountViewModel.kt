package com.dps.setry.feature.account.impl

import android.app.Activity
import androidx.lifecycle.ViewModel
import com.dps.setry.domain.account.api.FirstRunRules
import kotlin.random.Random
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.auth.api.AuthConfiguration
import com.dps.setry.core.auth.api.AuthFailureReason
import com.dps.setry.core.auth.api.AuthResult
import com.dps.setry.core.auth.api.AuthSessionState
import com.dps.setry.core.auth.api.AuthStateObserver
import com.dps.setry.core.auth.api.AuthenticationProvider
import com.dps.setry.core.auth.api.ReauthenticationManager
import com.dps.setry.data.account.api.AccountDataException
import com.dps.setry.data.account.api.AccountDataFailureReason
import com.dps.setry.data.account.api.LegalAcceptanceRepository
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.account.api.ActivateAccountUseCase
import com.dps.setry.domain.account.api.CancelAccountDeletionUseCase
import com.dps.setry.domain.account.api.ImportGooglePhotoUseCase
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.RequestAccountDeletionUseCase
import com.dps.setry.domain.account.api.ResolveAccountSessionUseCase
import com.dps.setry.domain.account.api.SignOutUseCase
import com.dps.setry.domain.account.api.UpdateProfileCommand
import com.dps.setry.domain.account.api.UpdateProfileUseCase
import com.dps.setry.domain.account.api.Username
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class AuthenticationUiState(
    val session: AuthSessionState = AuthSessionState.Resolving,
    val accountSession: AccountSessionState = AccountSessionState.Resolving,
    val isBusy: Boolean = false,
    val busyOperation: AuthenticationOperation? = null,
    val error: AuthenticationUiError? = null,
    val displayName: String = "",
    val username: String = "",
    val importGooglePhoto: Boolean = false,
    val acceptedTerms: Boolean = false,
    val usernameAvailable: Boolean? = null,
    val deletionConfirmation: String = "",
    val avatarBytes: ByteArray? = null,
)

enum class AuthenticationOperation {
    SignIn, SignOut, ResolveAccount, ActivateAccount, UpdateProfile,
    UpdatePhoto, DeleteAccount, CancelDeletion, CheckUsername,
}

data class AuthenticationUiError(
    val category: AuthenticationErrorCategory,
    val diagnosticCode: String?,
)

enum class AuthenticationErrorCategory {
    ConfigurationMissing, NoCredential, InvalidCredential, Network, Unknown, SignOutFailed,
    UsernameUnavailable, InvalidProfile, VersionConflict, AccountUnavailable,
    RecentAuthenticationRequired, RateLimited, LegalAcceptanceRequired, PhotoUnavailable,
}

class AuthenticationViewModel(
    private val authenticationProvider: AuthenticationProvider,
    private val reauthenticationManager: ReauthenticationManager,
    private val authStateObserver: AuthStateObserver,
    private val resolveAccount: ResolveAccountSessionUseCase,
    private val activateAccount: ActivateAccountUseCase,
    private val profileRepository: ProfileRepository,
    private val updateProfile: UpdateProfileUseCase,
    private val googlePhoto: ImportGooglePhotoUseCase,
    private val requestDeletion: RequestAccountDeletionUseCase,
    private val cancelDeletion: CancelAccountDeletionUseCase,
    private val signOut: SignOutUseCase,
    val legal: LegalAcceptanceRepository,
    private val configuration: AuthConfiguration,
    private val firstRunRules: FirstRunRules,
    private val random: Random = Random.Default,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AuthenticationUiState())
    val state: StateFlow<AuthenticationUiState> = mutableState.asStateFlow()
    private var lastAuthenticated = false

    init {
        viewModelScope.launch {
            authStateObserver.authSessionState.collectLatest { session ->
                updateState { copy(session = session) }
                val authenticated = session is AuthSessionState.Authenticated
                if (authenticated && !lastAuthenticated) {
                    val identity = session.identity
                    updateState {
                        copy(
                            displayName = displayName.ifBlank { identity.displayName.orEmpty() },
                            username = username.ifBlank { identity.displayName.usernameSuggestion() },
                            importGooglePhoto = identity.photoUrl != null,
                        )
                    }
                    resolveAccountStateNow()
                } else if (!authenticated) {
                    updateState { copy(accountSession = AccountSessionState.SignedOut) }
                    runCatching { resolveAccount.resolve() }
                }
                lastAuthenticated = authenticated
            }
        }
    }

    fun authenticate(
        activity: Activity,
        onAccountResolved: suspend (AccountSessionState) -> Unit,
    ) {
        launchBusy(AuthenticationOperation.SignIn) {
            when (val result = authenticationProvider.authenticateWithGoogle(activity)) {
                is AuthResult.Success -> {
                    updateState { copy(session = AuthSessionState.Authenticated(result.identity)) }
                    resolveAccountStateNow(forceRefresh = true)?.let { onAccountResolved(it) }
                }
                AuthResult.Cancelled -> Unit
                is AuthResult.Failure -> showFailure(result.reason)
            }
        }
    }

    fun resolveAccountState(forceRefresh: Boolean = false) {
        launchBusy(AuthenticationOperation.ResolveAccount) {
            resolveAccountStateNow(forceRefresh)
        }
    }

    private suspend fun resolveAccountStateNow(forceRefresh: Boolean = false): AccountSessionState? {
        return try {
            resolveAccount.resolve(forceRefresh).also(::applyAccountState)
        } catch (_: IllegalArgumentException) {
            showUiError(AuthenticationErrorCategory.InvalidProfile, "INVALID_PROFILE")
            null
        } catch (error: AccountDataException) {
            showAccountFailure(error)
            null
        } catch (_: Throwable) {
            showUiError(AuthenticationErrorCategory.Unknown, "ACCOUNT_OPERATION_FAILED")
            null
        }
    }

    fun setDisplayName(value: String) = updateState { copy(displayName = value, error = null) }
    fun setUsername(value: String) = updateState {
        copy(username = value.lowercase().filter { it.isLetterOrDigit() || it == '_' }.take(24), usernameAvailable = null, error = null)
    }
    fun setImportGooglePhoto(value: Boolean) = updateState { copy(importGooglePhoto = value) }
    fun setAcceptedTerms(value: Boolean) = updateState { copy(acceptedTerms = value, error = null) }
    fun setDeletionConfirmation(value: String) = updateState { copy(deletionConfirmation = value, error = null) }

    fun checkUsername() {
        if (Username.parse(state.value.username) == null) {
            showUiError(AuthenticationErrorCategory.InvalidProfile, "INVALID_USERNAME")
            return
        }
        launchBusy(AuthenticationOperation.CheckUsername) {
            val available = profileRepository.isUsernameAvailable(state.value.username)
            updateState { copy(usernameAvailable = available) }
            if (!available) showUiError(AuthenticationErrorCategory.UsernameUnavailable, "USERNAME_UNAVAILABLE")
        }
    }

    fun activate(onReady: () -> Unit) {
        if (!state.value.acceptedTerms) {
            showUiError(AuthenticationErrorCategory.LegalAcceptanceRequired, "LEGAL_ACCEPTANCE_REQUIRED")
            return
        }
        launchBusy(AuthenticationOperation.ActivateAccount) {
            val accountState = activateAccount.activate(
                ActivateAccountCommand(
                    displayName = state.value.displayName,
                    username = state.value.username,
                    importGooglePhoto = state.value.importGooglePhoto,
                    acceptedTerms = state.value.acceptedTerms,
                ),
            )
            applyAccountState(accountState)
            if (accountState is AccountSessionState.Ready) onReady()
        }
    }

    /**
     * Pick your character: activates the account with a username made from the name (the first
     * free suggestion), no Google photo, and the terms accepted on the way in; then saves the
     * character. A character that fails to save leaves the derived one; it can be changed later.
     */
    fun startSplitting(characterKey: String, onReady: () -> Unit) {
        val name = state.value.displayName.trim()
        if (name.isEmpty()) {
            showUiError(AuthenticationErrorCategory.InvalidProfile, "NAME_REQUIRED")
            return
        }
        launchBusy(AuthenticationOperation.ActivateAccount) {
            val numbers = List(USERNAME_NUMBERS) { random.nextInt(10, 10_000) }
            val username = firstRunRules.usernameSuggestions(name, numbers)
                .firstOrNull { profileRepository.isUsernameAvailable(it.value) }
            if (username == null) {
                showUiError(AuthenticationErrorCategory.UsernameUnavailable, "USERNAME_UNAVAILABLE")
                return@launchBusy
            }
            val accountState = activateAccount.activate(
                ActivateAccountCommand(
                    displayName = name,
                    username = username.value,
                    importGooglePhoto = false,
                    acceptedTerms = true,
                ),
            )
            applyAccountState(accountState)
            if (accountState is AccountSessionState.Ready) {
                runCatching { profileRepository.updateCharacter(characterKey) }.onSuccess(::replaceProfile)
                onReady()
            }
        }
    }

    fun beginEdit(profile: Profile) {
        updateState { copy(displayName = profile.displayName, username = profile.username.value, error = null) }
    }

    fun saveProfile(onSaved: () -> Unit) {
        val profile = state.value.accountSession.profileOrNull() ?: return
        launchBusy(AuthenticationOperation.UpdateProfile) {
            val updated = updateProfile.update(
                UpdateProfileCommand(state.value.displayName, state.value.username, profile.version),
            )
            replaceProfile(updated)
            onSaved()
        }
    }

    fun importGooglePhoto() {
        launchBusy(AuthenticationOperation.UpdatePhoto) { replaceProfile(googlePhoto.import()) }
    }

    fun removePhoto() {
        launchBusy(AuthenticationOperation.UpdatePhoto) { replaceProfile(googlePhoto.remove()) }
    }

    fun deleteAccount(activity: Activity, onSignedOut: () -> Unit) {
        if (state.value.deletionConfirmation != "DELETE") {
            showUiError(AuthenticationErrorCategory.InvalidProfile, "DELETE_CONFIRMATION_REQUIRED")
            return
        }
        launchBusy(AuthenticationOperation.DeleteAccount) {
            when (val result = reauthenticationManager.reauthenticateWithGoogle(activity)) {
                is AuthResult.Success -> {
                    applyAccountState(requestDeletion.request())
                    signOut.signOut()
                    onSignedOut()
                }
                AuthResult.Cancelled -> Unit
                is AuthResult.Failure -> showFailure(result.reason)
            }
        }
    }

    fun cancelDeletion(activity: Activity) {
        launchBusy(AuthenticationOperation.CancelDeletion) {
            when (val result = reauthenticationManager.reauthenticateWithGoogle(activity)) {
                is AuthResult.Success -> applyAccountState(cancelDeletion.cancel())
                AuthResult.Cancelled -> Unit
                is AuthResult.Failure -> showFailure(result.reason)
            }
        }
    }

    fun signOut(onComplete: () -> Unit) {
        launchBusy(AuthenticationOperation.SignOut) {
            signOut.signOut()
            updateState { copy(accountSession = AccountSessionState.SignedOut) }
            onComplete()
        }
    }

    private fun applyAccountState(accountState: AccountSessionState) {
        updateState { copy(accountSession = accountState) }
        accountState.profileOrNull()?.let { profile ->
            beginEdit(profile)
            loadPrivateAvatar(profile)
        }
    }

    /** A profile saved elsewhere on this screen (the picked character). */
    fun profileSaved(profile: Profile) = replaceProfile(profile)

    private fun replaceProfile(profile: Profile) {
        val accountState = state.value.accountSession
        if (accountState is AccountSessionState.Ready) {
            updateState {
                copy(accountSession = accountState.copy(account = accountState.account.copy(profile = profile)))
            }
        }
        beginEdit(profile)
        loadPrivateAvatar(profile)
    }

    private fun loadPrivateAvatar(profile: Profile) {
        if (!profile.avatar.available) {
            updateState { copy(avatarBytes = null) }
            return
        }
        viewModelScope.launch {
            val bytes = runCatching { profileRepository.loadAvatar() }.getOrNull()
            updateState { copy(avatarBytes = bytes) }
        }
    }

    private fun launchBusy(operation: AuthenticationOperation, block: suspend () -> Unit) {
        if (mutableState.value.isBusy) return
        viewModelScope.launch {
            updateState { copy(isBusy = true, busyOperation = operation, error = null) }
            try {
                block()
            } catch (error: IllegalArgumentException) {
                showUiError(AuthenticationErrorCategory.InvalidProfile, "INVALID_PROFILE")
            } catch (error: AccountDataException) {
                showAccountFailure(error)
            } catch (_: Throwable) {
                showUiError(AuthenticationErrorCategory.Unknown, "ACCOUNT_OPERATION_FAILED")
            } finally {
                updateState { copy(isBusy = false, busyOperation = null) }
            }
        }
    }

    private fun showFailure(reason: AuthFailureReason) {
        val category = when (reason) {
            AuthFailureReason.ConfigurationMissing -> AuthenticationErrorCategory.ConfigurationMissing
            AuthFailureReason.NoCredential -> AuthenticationErrorCategory.NoCredential
            AuthFailureReason.InvalidCredential -> AuthenticationErrorCategory.InvalidCredential
            AuthFailureReason.Network -> AuthenticationErrorCategory.Network
            AuthFailureReason.Unknown -> AuthenticationErrorCategory.Unknown
        }
        showUiError(category, reason.name.uppercase())
    }

    private fun showAccountFailure(error: AccountDataException) {
        val category = when (error.reason) {
            AccountDataFailureReason.UsernameUnavailable -> AuthenticationErrorCategory.UsernameUnavailable
            AccountDataFailureReason.VersionConflict -> AuthenticationErrorCategory.VersionConflict
            AccountDataFailureReason.Connection -> AuthenticationErrorCategory.Network
            AccountDataFailureReason.RateLimited -> AuthenticationErrorCategory.RateLimited
            AccountDataFailureReason.RecentAuthenticationRequired -> AuthenticationErrorCategory.RecentAuthenticationRequired
            AccountDataFailureReason.DependencyUnavailable -> AuthenticationErrorCategory.AccountUnavailable
            else -> AuthenticationErrorCategory.Unknown
        }
        showUiError(category, error.message ?: error.reason.name.uppercase())
    }

    private fun showUiError(category: AuthenticationErrorCategory, code: String) {
        updateState {
            copy(error = AuthenticationUiError(category, code.takeIf { configuration.debugDiagnostics }))
        }
    }

    private fun updateState(block: AuthenticationUiState.() -> AuthenticationUiState) {
        mutableState.value = mutableState.value.block()
    }

    companion object {
        fun factory(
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
            firstRunRules: FirstRunRules,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AuthenticationViewModel(
                authenticationProvider, reauthenticationManager, authStateObserver, resolveAccount,
                activateAccount, profileRepository, updateProfile, googlePhoto, requestDeletion,
                cancelDeletion, signOut, legal, configuration, firstRunRules,
            ) as T
        }
    }
}

private fun AccountSessionState.profileOrNull(): Profile? = when (this) {
    is AccountSessionState.Ready -> account.profile
    is AccountSessionState.Offline -> account.profile
    else -> null
}

private fun String?.usernameSuggestion(): String {
    val base = orEmpty().lowercase().filter(Char::isLetterOrDigit).take(18)
    return (base.ifBlank { "setry" } + "_user").take(24)
}

/** Numbered usernames to try when the plain one is taken. */
private const val USERNAME_NUMBERS = 4
