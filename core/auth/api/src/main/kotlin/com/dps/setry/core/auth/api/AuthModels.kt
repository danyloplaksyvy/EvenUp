package com.dps.setry.core.auth.api

enum class AuthProviderType {
    Google,

    /** Email + 6-digit code: a Firebase custom token from the Worker for a verified address. */
    Email,
}

data class AuthIdentity(
    val provider: AuthProviderType,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
    val isEmailVerified: Boolean,
)

sealed interface AuthSessionState {
    data object SignedOut : AuthSessionState
    data object Resolving : AuthSessionState
    data class Authenticated(val identity: AuthIdentity) : AuthSessionState
    data class Failed(val reason: AuthFailureReason) : AuthSessionState
}

sealed interface AuthResult {
    data class Success(val identity: AuthIdentity) : AuthResult
    data object Cancelled : AuthResult
    data class Failure(val reason: AuthFailureReason) : AuthResult
}

enum class AuthFailureReason {
    ConfigurationMissing,
    NoCredential,
    InvalidCredential,
    Network,
    Unknown,
}

sealed interface AppAttestationResult {
    data class Available(val token: String) : AppAttestationResult
    data class Unavailable(val reason: AppAttestationFailureReason) : AppAttestationResult
}

enum class AppAttestationFailureReason {
    ConfigurationMissing,
    MissingRegistration,
    Network,
    Unknown,
}

data class AuthConfiguration(
    val configured: Boolean,
    val webClientId: String,
    val appCheckDebug: Boolean,
    val debugDiagnostics: Boolean,
    /** Shows the email + 6-digit code way in on Log in or sign up (Phase 6.1). */
    val emailSignInEnabled: Boolean = false,
)
