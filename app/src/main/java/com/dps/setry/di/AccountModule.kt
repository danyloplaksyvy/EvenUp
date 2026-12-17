package com.dps.setry.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.dps.setry.BuildConfig
import com.dps.setry.core.auth.api.AppAttestationTokenProvider
import com.dps.setry.core.auth.api.CustomTokenAuthenticator
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.data.account.api.EmailCodeRepository
import com.dps.setry.data.account.impl.WorkerEmailCodeRepository
import com.dps.setry.core.auth.api.AuthAnalytics
import com.dps.setry.core.auth.api.AuthConfiguration
import com.dps.setry.core.auth.api.AuthSessionManager
import com.dps.setry.core.auth.api.AuthStateObserver
import com.dps.setry.core.auth.api.AuthTokenProvider
import com.dps.setry.core.auth.api.AuthenticationProvider
import com.dps.setry.core.auth.api.ReauthenticationManager
import com.dps.setry.core.database.api.AccountProfileCache
import com.dps.setry.core.database.api.AccountScopedCacheManager
import com.dps.setry.core.database.impl.DatabaseFactory
import com.dps.setry.core.database.impl.RoomAccountCache
import com.dps.setry.core.auth.impl.FirebaseAuthGateway
import com.dps.setry.core.auth.impl.NoOpAuthAnalytics
import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.core.datastore.impl.PreferencesStringDataStore
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.impl.AuthenticatedV2WorkerApiClient
import com.dps.setry.core.network.impl.DefaultAuthenticatedWorkerApiClient
import com.dps.setry.data.account.api.PendingAuthActionRepository
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.data.account.api.LegalAcceptanceRepository
import com.dps.setry.data.account.api.FirstRunRepository
import com.dps.setry.data.account.impl.DataStoreFirstRunRepository
import com.dps.setry.data.account.impl.DataStorePendingAuthActionRepository
import com.dps.setry.domain.account.api.FirstRunRules
import com.dps.setry.domain.account.impl.DefaultFirstRunRules
import com.dps.setry.data.account.impl.WorkerAccountRepository
import com.dps.setry.data.social.api.SocialCacheLifecycle
import com.dps.setry.data.social.impl.RoomSocialStore
import com.dps.setry.data.social.impl.SocialDatabaseFactory
import com.dps.setry.data.activity.api.ActivityCacheLifecycle
import com.dps.setry.data.activity.impl.RoomActivityStore
import com.dps.setry.domain.account.api.IdentitySession
import com.dps.setry.domain.account.api.RequireAuthenticationUseCase
import com.dps.setry.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.setry.domain.account.api.SignOutUseCase
import com.dps.setry.domain.account.api.ActivateAccountUseCase
import com.dps.setry.domain.account.api.CancelAccountDeletionUseCase
import com.dps.setry.domain.account.api.ImportGooglePhotoUseCase
import com.dps.setry.domain.account.api.RequestAccountDeletionUseCase
import com.dps.setry.domain.account.api.RequireRegisteredAccountUseCase
import com.dps.setry.domain.account.api.ResolveAccountSessionUseCase
import com.dps.setry.domain.account.api.UpdateProfileUseCase
import com.dps.setry.domain.account.impl.DefaultActivateAccountUseCase
import com.dps.setry.domain.account.impl.DefaultCancelAccountDeletionUseCase
import com.dps.setry.domain.account.impl.DefaultImportGooglePhotoUseCase
import com.dps.setry.domain.account.impl.DefaultRequestAccountDeletionUseCase
import com.dps.setry.domain.account.impl.DefaultRequireRegisteredAccountUseCase
import com.dps.setry.domain.account.impl.DefaultResolveAccountSessionUseCase
import com.dps.setry.domain.account.impl.DefaultUpdateProfileUseCase
import com.dps.setry.domain.account.impl.DefaultRequireAuthenticationUseCase
import com.dps.setry.domain.account.impl.DefaultResumePendingAuthActionUseCase
import com.dps.setry.domain.account.impl.DefaultSignOutUseCase
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

private val Context.authPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "setry_auth_state",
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
        emailSignInEnabled = BuildConfig.EMAIL_SIGN_IN_ENABLED,
    )

    @Provides
    @Singleton
    fun provideFirebaseAuthGateway(
        @ApplicationContext context: Context,
        configuration: AuthConfiguration,
    ): FirebaseAuthGateway = FirebaseAuthGateway(context, configuration)

    @Provides fun provideAuthenticationProvider(gateway: FirebaseAuthGateway): AuthenticationProvider = gateway
    @Provides fun provideReauthenticationManager(gateway: FirebaseAuthGateway): ReauthenticationManager = gateway
    @Provides fun provideAuthSessionManager(gateway: FirebaseAuthGateway): AuthSessionManager = gateway
    @Provides fun provideAuthStateObserver(gateway: FirebaseAuthGateway): AuthStateObserver = gateway
    @Provides fun provideAuthTokenProvider(gateway: FirebaseAuthGateway): AuthTokenProvider = gateway
    @Provides fun provideAppAttestation(gateway: FirebaseAuthGateway): AppAttestationTokenProvider = gateway

    @Provides fun provideCustomTokenAuthenticator(gateway: FirebaseAuthGateway): CustomTokenAuthenticator = gateway

    @Provides
    @Singleton
    fun provideEmailCodeRepository(
        client: WorkerApiClient,
        appAttestation: AppAttestationTokenProvider,
    ): EmailCodeRepository = WorkerEmailCodeRepository(client, appAttestation)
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
    fun provideFirstRunRepository(store: StringDataStore): FirstRunRepository = DataStoreFirstRunRepository(store)

    @Provides fun provideFirstRunRules(): FirstRunRules = DefaultFirstRunRules()

    @Provides
    @Singleton
    fun provideRoomAccountCache(@ApplicationContext context: Context): RoomAccountCache =
        DatabaseFactory.create(context)

    @Provides
    @Singleton
    fun provideRoomSocialStore(@ApplicationContext context: Context): RoomSocialStore =
        SocialDatabaseFactory.create(context)

    @Provides
    @Singleton
    fun provideRoomActivityStore(@ApplicationContext context: Context): RoomActivityStore =
        RoomActivityStore.create(context)

    @Provides fun provideAccountProfileCache(cache: RoomAccountCache): AccountProfileCache = cache
    @Provides fun provideSocialCacheLifecycle(cache: RoomSocialStore): SocialCacheLifecycle = cache

    @Provides
    fun provideAccountCacheManager(
        cache: RoomAccountCache,
        socialCache: SocialCacheLifecycle,
        activityCache: ActivityCacheLifecycle,
    ): AccountScopedCacheManager = CompositeAccountScopedCacheManager(cache, socialCache, activityCache)

    @Provides
    @Singleton
    fun provideLegalAcceptance(): LegalAcceptanceRepository = object : LegalAcceptanceRepository {
        override val termsUrl: String = BuildConfig.TERMS_URL
        override val privacyUrl: String = BuildConfig.PRIVACY_URL
        override val termsVersion: String = BuildConfig.TERMS_VERSION
        override val privacyVersion: String = BuildConfig.PRIVACY_VERSION
    }

    @Provides
    @Singleton
    fun provideWorkerAccountRepository(
        authenticatedClient: AuthenticatedWorkerApiClient,
        authSessionManager: AuthSessionManager,
        profileCache: AccountProfileCache,
        cacheManager: AccountScopedCacheManager,
        legal: LegalAcceptanceRepository,
    ): WorkerAccountRepository = WorkerAccountRepository(
        client = authenticatedClient,
        authSessionManager = authSessionManager,
        profileCache = profileCache,
        cacheManager = cacheManager,
        legal = legal,
        enabled = BuildConfig.ACCOUNT_FOUNDATION_ENABLED,
    )

    @Provides
    @Singleton
    fun provideAccountRepository(
        repository: WorkerAccountRepository,
        draftRepository: ExpenseDraftRepository,
        convertLinkedParticipants: ConvertLinkedParticipantsToGuestsUseCase,
    ): AccountRepository = DraftSafeAccountRepository(
        delegate = repository,
        draftRepository = draftRepository,
        convertLinkedParticipants = convertLinkedParticipants,
    )
    @Provides fun provideProfileRepository(repository: WorkerAccountRepository): ProfileRepository = repository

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
        accountRepository: AccountRepository,
    ): SignOutUseCase = DefaultSignOutUseCase(identitySession, pendingActions, accountRepository)

    @Provides fun provideResolveAccount(repository: AccountRepository): ResolveAccountSessionUseCase =
        DefaultResolveAccountSessionUseCase(repository)

    @Provides fun provideActivateAccount(repository: AccountRepository): ActivateAccountUseCase =
        DefaultActivateAccountUseCase(repository)

    @Provides fun provideRequireRegisteredAccount(
        identitySession: IdentitySession,
        repository: AccountRepository,
    ): RequireRegisteredAccountUseCase = DefaultRequireRegisteredAccountUseCase(identitySession, repository)

    @Provides fun provideUpdateProfile(repository: ProfileRepository): UpdateProfileUseCase =
        DefaultUpdateProfileUseCase(repository)

    @Provides fun provideImportGooglePhoto(repository: ProfileRepository): ImportGooglePhotoUseCase =
        DefaultImportGooglePhotoUseCase(repository)

    @Provides fun provideRequestDeletion(repository: AccountRepository): RequestAccountDeletionUseCase =
        DefaultRequestAccountDeletionUseCase(repository)

    @Provides fun provideCancelDeletion(repository: AccountRepository): CancelAccountDeletionUseCase =
        DefaultCancelAccountDeletionUseCase(repository)
}
