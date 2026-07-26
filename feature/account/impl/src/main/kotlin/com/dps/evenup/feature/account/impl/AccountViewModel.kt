package com.dps.evenup.feature.account.impl

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.evenup.core.auth.api.AuthConfiguration
import com.dps.evenup.core.auth.api.AuthFailureReason
import com.dps.evenup.core.auth.api.AuthResult
import com.dps.evenup.core.auth.api.AuthSessionState
import com.dps.evenup.core.auth.api.AuthStateObserver
import com.dps.evenup.core.auth.api.AuthenticationProvider
import com.dps.evenup.domain.account.api.SignOutUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthenticationUiState(
    val session: AuthSessionState = AuthSessionState.Resolving,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
)

class AuthenticationViewModel(
    private val authenticationProvider: AuthenticationProvider,
    private val authStateObserver: AuthStateObserver,
    private val signOut: SignOutUseCase,
    private val configuration: AuthConfiguration,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AuthenticationUiState())
    val state: StateFlow<AuthenticationUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            authStateObserver.authSessionState.collect { session ->
                mutableState.value = mutableState.value.copy(session = session)
            }
        }
    }

    fun authenticate(activity: Activity, onSuccess: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(isBusy = true, errorMessage = null)
            when (val result = authenticationProvider.authenticateWithGoogle(activity)) {
                is AuthResult.Success -> onSuccess()
                AuthResult.Cancelled -> Unit
                is AuthResult.Failure -> {
                    mutableState.value = mutableState.value.copy(
                        errorMessage = result.reason.userMessage(configuration.debugDiagnostics),
                    )
                }
            }
            mutableState.value = mutableState.value.copy(isBusy = false)
        }
    }

    fun signOut(onComplete: () -> Unit) {
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(isBusy = true, errorMessage = null)
            runCatching { signOut.signOut() }
                .onSuccess { onComplete() }
                .onFailure {
                    mutableState.value = mutableState.value.copy(
                        errorMessage = if (configuration.debugDiagnostics) {
                            "Could not sign out. [SIGN_OUT_FAILED]"
                        } else {
                            "Could not sign out. Please try again."
                        },
                    )
                }
            mutableState.value = mutableState.value.copy(isBusy = false)
        }
    }

    companion object {
        fun factory(
            authenticationProvider: AuthenticationProvider,
            authStateObserver: AuthStateObserver,
            signOut: SignOutUseCase,
            configuration: AuthConfiguration,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                AuthenticationViewModel(
                    authenticationProvider,
                    authStateObserver,
                    signOut,
                    configuration,
                ) as T
        }
    }
}

private fun AuthFailureReason.userMessage(includeCode: Boolean): String {
    val message = when (this) {
        AuthFailureReason.ConfigurationMissing ->
            "Google sign-in is not configured for this build."
        AuthFailureReason.NoCredential ->
            "No Google account is available. Add an account on this device and try again."
        AuthFailureReason.InvalidCredential ->
            "Google could not verify that account. Please choose it again."
        AuthFailureReason.Network ->
            "Check your internet connection and try again."
        AuthFailureReason.Unknown ->
            "Google sign-in could not be completed."
    }
    return if (includeCode) "$message [${name.uppercase()}]" else message
}
