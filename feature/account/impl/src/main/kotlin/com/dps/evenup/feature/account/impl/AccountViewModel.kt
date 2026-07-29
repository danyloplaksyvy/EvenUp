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
    val busyOperation: AuthenticationOperation? = null,
    val error: AuthenticationUiError? = null,
)

enum class AuthenticationOperation {
    SignIn,
    SignOut,
}

data class AuthenticationUiError(
    val category: AuthenticationErrorCategory,
    val diagnosticCode: String?,
)

enum class AuthenticationErrorCategory {
    ConfigurationMissing,
    NoCredential,
    InvalidCredential,
    Network,
    Unknown,
    SignOutFailed,
}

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
        if (mutableState.value.isBusy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                isBusy = true,
                busyOperation = AuthenticationOperation.SignIn,
                error = null,
            )
            try {
                when (val result = authenticationProvider.authenticateWithGoogle(activity)) {
                    is AuthResult.Success -> onSuccess()
                    AuthResult.Cancelled -> Unit
                    is AuthResult.Failure -> {
                        mutableState.value = mutableState.value.copy(
                            error = result.reason.toUiError(configuration.debugDiagnostics),
                        )
                    }
                }
            } catch (_: Throwable) {
                mutableState.value = mutableState.value.copy(
                    error = AuthenticationUiError(
                        category = AuthenticationErrorCategory.Unknown,
                        diagnosticCode = "CONTINUATION_FAILED".takeIf {
                            configuration.debugDiagnostics
                        },
                    ),
                )
            } finally {
                mutableState.value = mutableState.value.copy(
                    isBusy = false,
                    busyOperation = null,
                )
            }
        }
    }

    fun signOut(onComplete: () -> Unit) {
        if (mutableState.value.isBusy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                isBusy = true,
                busyOperation = AuthenticationOperation.SignOut,
                error = null,
            )
            try {
                signOut.signOut()
                onComplete()
            } catch (_: Throwable) {
                mutableState.value = mutableState.value.copy(
                    error = AuthenticationUiError(
                        category = AuthenticationErrorCategory.SignOutFailed,
                        diagnosticCode = "SIGN_OUT_FAILED".takeIf {
                            configuration.debugDiagnostics
                        },
                    )
                )
            } finally {
                mutableState.value = mutableState.value.copy(
                    isBusy = false,
                    busyOperation = null,
                )
            }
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

private fun AuthFailureReason.toUiError(includeCode: Boolean): AuthenticationUiError =
    AuthenticationUiError(
        category = when (this) {
            AuthFailureReason.ConfigurationMissing ->
                AuthenticationErrorCategory.ConfigurationMissing
            AuthFailureReason.NoCredential ->
                AuthenticationErrorCategory.NoCredential
            AuthFailureReason.InvalidCredential ->
                AuthenticationErrorCategory.InvalidCredential
            AuthFailureReason.Network ->
                AuthenticationErrorCategory.Network
            AuthFailureReason.Unknown ->
                AuthenticationErrorCategory.Unknown
        },
        diagnosticCode = name.uppercase().takeIf { includeCode },
    )
