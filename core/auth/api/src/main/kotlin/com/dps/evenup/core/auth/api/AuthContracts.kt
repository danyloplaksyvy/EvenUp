package com.dps.evenup.core.auth.api

import android.app.Activity
import kotlinx.coroutines.flow.StateFlow

interface AuthStateObserver {
    val authSessionState: StateFlow<AuthSessionState>
}

interface AuthenticationProvider {
    suspend fun authenticateWithGoogle(activity: Activity): AuthResult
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
