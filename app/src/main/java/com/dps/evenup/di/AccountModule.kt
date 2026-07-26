package com.dps.evenup.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.dps.evenup.BuildConfig
import com.dps.evenup.core.auth.api.AppAttestationTokenProvider
import com.dps.evenup.core.auth.api.AuthAnalytics
import com.dps.evenup.core.auth.api.AuthConfiguration
import com.dps.evenup.core.auth.api.AuthSessionManager
import com.dps.evenup.core.auth.api.AuthStateObserver
import com.dps.evenup.core.auth.api.AuthTokenProvider
import com.dps.evenup.core.auth.api.AuthenticationProvider
import com.dps.evenup.core.auth.impl.FirebaseAuthGateway
import com.dps.evenup.core.auth.impl.NoOpAuthAnalytics
import com.dps.evenup.core.datastore.api.StringDataStore
import com.dps.evenup.core.datastore.impl.PreferencesStringDataStore
import com.dps.evenup.core.network.api.AuthenticatedWorkerApiClient
import com.dps.evenup.core.network.api.WorkerApiClient
import com.dps.evenup.core.network.impl.AuthenticatedV2WorkerApiClient
import com.dps.evenup.core.network.impl.DefaultAuthenticatedWorkerApiClient
import com.dps.evenup.data.account.api.PendingAuthActionRepository
import com.dps.evenup.data.account.impl.DataStorePendingAuthActionRepository
import com.dps.evenup.domain.account.api.IdentitySession
import com.dps.evenup.domain.account.api.RequireAuthenticationUseCase
import com.dps.evenup.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.evenup.domain.account.api.SignOutUseCase
import com.dps.evenup.domain.account.impl.DefaultRequireAuthenticationUseCase
import com.dps.evenup.domain.account.impl.DefaultResumePendingAuthActionUseCase
import com.dps.evenup.domain.account.impl.DefaultSignOutUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

private val Context.authPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "evenup_auth_state",
)

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthStateStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ProtectedWorkerClient

@Module
@InstallIn(SingletonComponent::class)
object AccountModule {
    @Provides
    @Singleton
    fun provideAuthConfiguration(): AuthConfiguration = AuthConfiguration(
        configured = BuildConfig.AUTH_CONFIGURED,
        webClientId = BuildConfig.AUTH_WEB_CLIENT_ID,
        appCheckDebug = BuildConfig.APP_CHECK_DEBUG,
        debugDiagnostics = BuildConfig.DEBUG,
    )

    @Provides
    @Singleton
    fun provideFirebaseAuthGateway(
        @ApplicationContext context: Context,
        configuration: AuthConfiguration,
    ): FirebaseAuthGateway = FirebaseAuthGateway(context, configuration)

    @Provides fun provideAuthenticationProvider(gateway: FirebaseAuthGateway): AuthenticationProvider = gateway
    @Provides fun provideAuthSessionManager(gateway: FirebaseAuthGateway): AuthSessionManager = gateway
    @Provides fun provideAuthStateObserver(gateway: FirebaseAuthGateway): AuthStateObserver = gateway
    @Provides fun provideAuthTokenProvider(gateway: FirebaseAuthGateway): AuthTokenProvider = gateway
    @Provides fun provideAppAttestation(gateway: FirebaseAuthGateway): AppAttestationTokenProvider = gateway
    @Provides @Singleton fun provideAuthAnalytics(): AuthAnalytics = NoOpAuthAnalytics()

    @Provides
    @Singleton
    @AuthStateStore
    fun provideAuthStringStore(@ApplicationContext context: Context): StringDataStore =
        PreferencesStringDataStore(context.authPreferencesDataStore)

    @Provides
    @Singleton
    fun providePendingActions(@AuthStateStore store: StringDataStore): PendingAuthActionRepository =
        DataStorePendingAuthActionRepository(store)

    @Provides
    @Singleton
    fun provideAuthenticatedClient(
        workerApiClient: WorkerApiClient,
        tokenProvider: AuthTokenProvider,
        appAttestation: AppAttestationTokenProvider,
    ): AuthenticatedWorkerApiClient =
        DefaultAuthenticatedWorkerApiClient(workerApiClient, tokenProvider, appAttestation)

    @Provides
    @Singleton
    @ProtectedWorkerClient
    fun provideProtectedWorkerClient(
        authenticatedClient: AuthenticatedWorkerApiClient,
    ): WorkerApiClient = AuthenticatedV2WorkerApiClient(authenticatedClient)

    @Provides
    fun provideIdentitySession(manager: AuthSessionManager): IdentitySession = object : IdentitySession {
        override fun hasIdentity(): Boolean = manager.currentIdentity() != null
        override suspend fun signOut() = manager.signOut()
    }

    @Provides
    fun provideRequireAuthentication(
        identitySession: IdentitySession,
        pendingActions: PendingAuthActionRepository,
    ): RequireAuthenticationUseCase =
        DefaultRequireAuthenticationUseCase(identitySession, pendingActions)

    @Provides
    fun provideResumePendingAction(
        repository: PendingAuthActionRepository,
    ): ResumePendingAuthActionUseCase = DefaultResumePendingAuthActionUseCase(repository)

    @Provides
    fun provideSignOut(
        identitySession: IdentitySession,
        pendingActions: PendingAuthActionRepository,
    ): SignOutUseCase = DefaultSignOutUseCase(identitySession, pendingActions)
}
