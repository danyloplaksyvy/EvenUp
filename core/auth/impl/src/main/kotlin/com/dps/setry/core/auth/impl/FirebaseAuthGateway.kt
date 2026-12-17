package com.dps.setry.core.auth.impl

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.dps.setry.core.auth.api.AppAttestationFailureReason
import com.dps.setry.core.auth.api.AppAttestationResult
import com.dps.setry.core.auth.api.AppAttestationTokenProvider
import com.dps.setry.core.auth.api.AuthConfiguration
import com.dps.setry.core.auth.api.AuthFailureReason
import com.dps.setry.core.auth.api.AuthIdentity
import com.dps.setry.core.auth.api.AuthProviderType
import com.dps.setry.core.auth.api.AuthResult
import com.dps.setry.core.auth.api.AuthSessionManager
import com.dps.setry.core.auth.api.AuthSessionState
import com.dps.setry.core.auth.api.AuthStateObserver
import com.dps.setry.core.auth.api.AuthTokenProvider
import com.dps.setry.core.auth.api.AuthenticationProvider
import com.dps.setry.core.auth.api.CustomTokenAuthenticator
import com.dps.setry.core.auth.api.ReauthenticationManager
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import java.net.URI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await

class FirebaseAuthGateway(
    context: Context,
    private val configuration: AuthConfiguration,
) : AuthenticationProvider,
    CustomTokenAuthenticator,
    ReauthenticationManager,
    AuthSessionManager,
    AuthTokenProvider,
    AuthStateObserver,
    AppAttestationTokenProvider {
    private val appContext = context.applicationContext
    private val credentialManager = CredentialManager.create(appContext)
    private val mutableAuthSessionState = MutableStateFlow<AuthSessionState>(AuthSessionState.Resolving)
    override val authSessionState: StateFlow<AuthSessionState> = mutableAuthSessionState

    private val firebaseAuth: FirebaseAuth?
        get() = if (configuration.configured && FirebaseApp.getApps(appContext).isNotEmpty()) {
            FirebaseAuth.getInstance()
        } else {
            null
        }

    init {
        val auth = firebaseAuth
        if (auth == null) {
            mutableAuthSessionState.value = AuthSessionState.SignedOut
        } else {
            installAppCheck()
            auth.addAuthStateListener { source ->
                mutableAuthSessionState.value = source.currentUser
                    ?.toIdentityOrNull()
                    ?.let(AuthSessionState::Authenticated)
                    ?: AuthSessionState.SignedOut
            }
        }
    }

    override suspend fun authenticateWithGoogle(activity: Activity): AuthResult {
        val auth = firebaseAuth ?: return AuthResult.Failure(AuthFailureReason.ConfigurationMissing)
        if (configuration.webClientId.isBlank()) {
            return AuthResult.Failure(AuthFailureReason.ConfigurationMissing)
        }
        val credential = try {
            getGoogleCredential(activity)
        } catch (_: GetCredentialCancellationException) {
            return AuthResult.Cancelled
        } catch (error: Throwable) {
            return AuthResult.Failure(error.toFailureReason())
        }
        return try {
            val identity = auth.signInWithCredential(credential).await().user.requireIdentity()
            logIdentityDiagnostics(identity)
            AuthResult.Success(identity)
        } catch (error: Throwable) {
            AuthResult.Failure(error.toFailureReason())
        }
    }

    override suspend fun authenticateWithCustomToken(token: String): AuthResult {
        val auth = firebaseAuth ?: return AuthResult.Failure(AuthFailureReason.ConfigurationMissing)
        return try {
            val identity = auth.signInWithCustomToken(token).await().user.requireIdentity()
            logIdentityDiagnostics(identity)
            AuthResult.Success(identity)
        } catch (error: Throwable) {
            AuthResult.Failure(error.toFailureReason())
        }
    }

    override fun currentIdentity(): AuthIdentity? = firebaseAuth?.currentUser?.toIdentityOrNull()

    override suspend fun reauthenticateWithGoogle(activity: Activity): AuthResult {
        val auth = firebaseAuth ?: return AuthResult.Failure(AuthFailureReason.ConfigurationMissing)
        val user = auth.currentUser ?: return AuthResult.Failure(AuthFailureReason.InvalidCredential)
        if (configuration.webClientId.isBlank()) {
            return AuthResult.Failure(AuthFailureReason.ConfigurationMissing)
        }
        val credential = try {
            getGoogleCredential(activity)
        } catch (_: GetCredentialCancellationException) {
            return AuthResult.Cancelled
        } catch (error: Throwable) {
            return AuthResult.Failure(error.toFailureReason())
        }
        return try {
            user.reauthenticate(credential).await()
            user.getIdToken(true).await()
            AuthResult.Success(user.requireIdentity())
        } catch (error: Throwable) {
            AuthResult.Failure(error.toFailureReason())
        }
    }

    override suspend fun signOut() {
        firebaseAuth?.signOut()
        runCatching { credentialManager.clearCredentialState(ClearCredentialStateRequest()) }
        mutableAuthSessionState.value = AuthSessionState.SignedOut
    }

    override suspend fun getIdToken(forceRefresh: Boolean): String? =
        firebaseAuth?.currentUser
            ?.takeIf { it.toIdentityOrNull() != null }
            ?.getIdToken(forceRefresh)
            ?.await()
            ?.token

    override suspend fun getToken(forceRefresh: Boolean): AppAttestationResult {
        if (firebaseAuth == null) {
            return AppAttestationResult.Unavailable(AppAttestationFailureReason.ConfigurationMissing)
        }
        return try {
            val token = FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh).await().token
            if (token.isBlank()) {
                AppAttestationResult.Unavailable(AppAttestationFailureReason.MissingRegistration)
            } else {
                AppAttestationResult.Available(token)
            }
        } catch (_: FirebaseNetworkException) {
            AppAttestationResult.Unavailable(AppAttestationFailureReason.Network)
        } catch (_: Throwable) {
            AppAttestationResult.Unavailable(
                if (configuration.appCheckDebug) {
                    AppAttestationFailureReason.MissingRegistration
                } else {
                    AppAttestationFailureReason.Unknown
                },
            )
        }
    }

    private suspend fun getGoogleCredential(activity: Activity): com.google.firebase.auth.AuthCredential {
        val googleIdOption = GetGoogleIdOption.Builder()
            .setServerClientId(configuration.webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        val response = credentialManager.getCredential(
            context = activity,
            request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build(),
        )
        val customCredential = response.credential as? CustomCredential
            ?: throw IllegalArgumentException("Unexpected credential type.")
        if (customCredential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw IllegalArgumentException("Unexpected credential type.")
        }
        val googleCredential = try {
            GoogleIdTokenCredential.createFrom(customCredential.data)
        } catch (error: GoogleIdTokenParsingException) {
            throw FirebaseAuthInvalidCredentialsException(
                "invalid-google-id-token",
                error.message ?: "Google ID token could not be parsed.",
            )
        }
        return GoogleAuthProvider.getCredential(googleCredential.idToken, null)
    }

    private fun installAppCheck() {
        val appCheck = FirebaseAppCheck.getInstance()
        if (configuration.appCheckDebug) {
            appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        } else {
            appCheck.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
        }
    }

    private fun logIdentityDiagnostics(identity: AuthIdentity) {
        if (!configuration.debugDiagnostics) return
        Log.i(
            TAG,
            "firebase_auth provider=${identity.provider.name} emailVerified=${identity.isEmailVerified}",
        )
    }

    private companion object {
        const val TAG = "SetryAuth"
    }
}

private fun FirebaseUser?.requireIdentity(): AuthIdentity =
    requireNotNull(this) { "Firebase returned no authenticated user." }
        .toIdentityOrNull()
        ?: error("Firebase session is not authenticated with Google or a verified email.")

/** A Google profile when there is one; otherwise a verified email from email-code sign-in. */
private fun FirebaseUser.toIdentityOrNull(): AuthIdentity? =
    toGoogleIdentityOrNull() ?: mapEmailIdentity(
        email = email,
        displayName = displayName,
        isEmailVerified = isEmailVerified,
    )

private fun FirebaseUser.toGoogleIdentityOrNull(): AuthIdentity? {
    val googleProfile = providerData.firstOrNull { provider ->
        provider.providerId == GoogleAuthProvider.PROVIDER_ID
    } ?: return null
    return mapGoogleIdentity(
        providerId = googleProfile.providerId,
        providerDisplayName = googleProfile.displayName,
        providerEmail = googleProfile.email,
        providerPhotoUrl = googleProfile.photoUrl?.toString(),
        fallbackDisplayName = displayName,
        fallbackEmail = email,
        fallbackPhotoUrl = photoUrl?.toString(),
        isEmailVerified = isEmailVerified,
    )
}

internal fun mapGoogleIdentity(
    providerId: String?,
    providerDisplayName: String?,
    providerEmail: String?,
    providerPhotoUrl: String?,
    fallbackDisplayName: String?,
    fallbackEmail: String?,
    fallbackPhotoUrl: String?,
    isEmailVerified: Boolean,
): AuthIdentity? {
    if (providerId != GoogleAuthProvider.PROVIDER_ID) return null
    return AuthIdentity(
        provider = AuthProviderType.Google,
        displayName = providerDisplayName.normalizedIdentityValue()
            ?: fallbackDisplayName.normalizedIdentityValue(),
        email = providerEmail.normalizedIdentityValue()
            ?: fallbackEmail.normalizedIdentityValue(),
        photoUrl = providerPhotoUrl.validHttpsUrl()
            ?: fallbackPhotoUrl.validHttpsUrl(),
        isEmailVerified = isEmailVerified,
    )
}

internal fun mapEmailIdentity(
    email: String?,
    displayName: String?,
    isEmailVerified: Boolean,
): AuthIdentity? {
    val address = email.normalizedIdentityValue() ?: return null
    if (!isEmailVerified) return null
    return AuthIdentity(
        provider = AuthProviderType.Email,
        displayName = displayName.normalizedIdentityValue(),
        email = address,
        photoUrl = null,
        isEmailVerified = true,
    )
}

private fun String?.normalizedIdentityValue(): String? = this?.trim()?.takeIf(String::isNotEmpty)

private fun String?.validHttpsUrl(): String? {
    val value = normalizedIdentityValue() ?: return null
    return runCatching {
        URI(value).takeIf { uri ->
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }?.toString()
    }.getOrNull()
}

private fun Throwable.toFailureReason(): AuthFailureReason = when (this) {
    is NoCredentialException -> AuthFailureReason.NoCredential
    is FirebaseNetworkException -> AuthFailureReason.Network
    is FirebaseAuthInvalidCredentialsException -> AuthFailureReason.InvalidCredential
    else -> AuthFailureReason.Unknown
}
