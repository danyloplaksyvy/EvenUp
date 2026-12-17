package com.dps.setry.core.auth.api

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

interface AuthStateObserver {
    val authSessionState: StateFlow<AuthSessionState>
}

interface AuthenticationProvider {
    suspend fun authenticateWithGoogle(activity: Activity): AuthResult
}

/** Signs in with a Firebase custom token the Worker returned for a correct email code. */
interface CustomTokenAuthenticator {
    suspend fun authenticateWithCustomToken(token: String): AuthResult
}

interface ReauthenticationManager {
    suspend fun reauthenticateWithGoogle(activity: Activity): AuthResult
}

interface AuthSessionManager {
    fun currentIdentity(): AuthIdentity?
    suspend fun signOut()
}

interface AuthTokenProvider {
    suspend fun getIdToken(forceRefresh: Boolean = false): String?
}

interface AppAttestationTokenProvider {
    suspend fun getToken(forceRefresh: Boolean = false): AppAttestationResult
}
