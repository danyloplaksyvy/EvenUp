package com.dps.setry.feature.account.impl

import com.dps.setry.core.auth.api.AuthConfiguration
import com.dps.setry.core.auth.api.AuthIdentity
import com.dps.setry.core.auth.api.AuthProviderType
import com.dps.setry.core.auth.api.AuthResult
import com.dps.setry.core.auth.api.AuthSessionState
import com.dps.setry.core.auth.api.AuthStateObserver
import com.dps.setry.core.auth.api.AuthenticationProvider
import com.dps.setry.core.auth.api.ReauthenticationManager
import com.dps.setry.data.account.api.LegalAcceptanceRepository
import com.dps.setry.data.account.api.ProfileRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.account.api.ActivateAccountUseCase
import com.dps.setry.domain.account.api.CancelAccountDeletionUseCase
import com.dps.setry.domain.account.api.ImportGooglePhotoUseCase
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileVersion
import com.dps.setry.domain.account.api.RequestAccountDeletionUseCase
import com.dps.setry.domain.account.api.ResolveAccountSessionUseCase
import com.dps.setry.domain.account.api.SignOutUseCase
import com.dps.setry.domain.account.api.UpdateProfileCommand
import com.dps.setry.domain.account.api.UpdateProfileUseCase
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticationViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = kotlinx.coroutines.Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = kotlinx.coroutines.Dispatchers.resetMain()

    @Test
    fun `authenticated emission resolves account even while another operation is busy`() = runTest(dispatcher.scheduler) {
        val authState = MutableStateFlow<AuthSessionState>(AuthSessionState.SignedOut)
        val firstResolution = CompletableDeferred<AccountSessionState>()
        val calls = AtomicInteger()
        val model = model(
            authState = authState,
            resolve = object : ResolveAccountSessionUseCase {
                override suspend fun resolve(forceRefresh: Boolean): AccountSessionState = when (calls.incrementAndGet()) {
                    1 -> AccountSessionState.SignedOut
                    2 -> firstResolution.await()
                    else -> AccountSessionState.ActivationRequired
                }
            },
        )
        runCurrent()

        model.resolveAccountState()
        runCurrent()
        authState.value = AuthSessionState.Authenticated(identity)
        runCurrent()

        assertEquals(3, calls.get())
        assertEquals(AccountSessionState.ActivationRequired, model.state.value.accountSession)

        firstResolution.complete(AccountSessionState.ActivationRequired)
        runCurrent()
    }

    private fun model(
        authState: MutableStateFlow<AuthSessionState>,
        resolve: ResolveAccountSessionUseCase,
    ) = AuthenticationViewModel(
        authenticationProvider = object : AuthenticationProvider {
            override suspend fun authenticateWithGoogle(activity: android.app.Activity) = AuthResult.Success(identity)
        },
        reauthenticationManager = object : ReauthenticationManager {
            override suspend fun reauthenticateWithGoogle(activity: android.app.Activity) = AuthResult.Success(identity)
        },
        authStateObserver = object : AuthStateObserver { override val authSessionState = authState },
        resolveAccount = resolve,
        activateAccount = object : ActivateAccountUseCase {
            override suspend fun activate(command: ActivateAccountCommand) = AccountSessionState.ActivationRequired
        },
        profileRepository = unusedProfileRepository,
        updateProfile = object : UpdateProfileUseCase {
            override suspend fun update(command: UpdateProfileCommand): Profile = error("unused")
        },
        googlePhoto = object : ImportGooglePhotoUseCase {
            override suspend fun import(): Profile = error("unused")
            override suspend fun remove(): Profile = error("unused")
        },
        requestDeletion = object : RequestAccountDeletionUseCase {
            override suspend fun request() = AccountSessionState.ActivationRequired
        },
        cancelDeletion = object : CancelAccountDeletionUseCase {
            override suspend fun cancel() = AccountSessionState.ActivationRequired
        },
        signOut = object : SignOutUseCase { override suspend fun signOut() = Unit },
        legal = object : LegalAcceptanceRepository {
            override val termsUrl = "https://example.test/terms"
            override val privacyUrl = "https://example.test/privacy"
            override val termsVersion = "test"
            override val privacyVersion = "test"
        },
        configuration = AuthConfiguration(true, "client", true, true),
        firstRunRules = object : com.dps.setry.domain.account.api.FirstRunRules {
            override fun startScreen(firstRunSeen: Boolean, session: AccountSessionState) = null
            override fun usernameSuggestions(name: String, numbers: List<Int>) = emptyList<com.dps.setry.domain.account.api.Username>()
        },
    )

    private companion object {
        val identity = AuthIdentity(AuthProviderType.Google, "Test User", null, null, false)

        val unusedProfileRepository = object : ProfileRepository {
            override fun observeProfile() = kotlinx.coroutines.flow.flowOf<Profile?>(null)
            override suspend fun updateProfile(displayName: String, username: String, expectedVersion: ProfileVersion): Profile = error("unused")
            override suspend fun importGooglePhoto(): Profile = error("unused")
            override suspend fun removePhoto(): Profile = error("unused")
            override suspend fun updateCharacter(characterKey: String?): Profile = error("unused")
            override suspend fun isUsernameAvailable(username: String) = true
            override suspend fun loadAvatar(): ByteArray? = null
        }
    }
}
