package com.dps.setry.feature.account.impl

import com.dps.setry.core.auth.api.AuthFailureReason
import com.dps.setry.core.auth.api.AuthIdentity
import com.dps.setry.core.auth.api.AuthProviderType
import com.dps.setry.core.auth.api.AuthResult
import com.dps.setry.core.auth.api.CustomTokenAuthenticator
import com.dps.setry.data.account.api.EmailCodeRepository
import com.dps.setry.data.account.api.EmailCodeSendResult
import com.dps.setry.data.account.api.EmailCodeVerifyResult
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.ResolveAccountSessionUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EmailCodeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private class FakeRepository : EmailCodeRepository {
        var sendResult: EmailCodeSendResult = EmailCodeSendResult.Sent(60)
        var verifyResult: EmailCodeVerifyResult = EmailCodeVerifyResult.Verified("token")
        val sentTo = mutableListOf<String>()
        val verified = mutableListOf<Pair<String, String>>()

        override suspend fun sendCode(email: String): EmailCodeSendResult = sendResult.also { sentTo += email }

        override suspend fun verifyCode(email: String, code: String): EmailCodeVerifyResult =
            verifyResult.also { verified += email to code }
    }

    private val identity = AuthIdentity(AuthProviderType.Email, null, "olha@example.com", null, true)
    private var authResult: AuthResult = AuthResult.Success(identity)
    private val signedInWith = mutableListOf<String>()
    private val authenticator = object : CustomTokenAuthenticator {
        override suspend fun authenticateWithCustomToken(token: String): AuthResult = authResult.also { signedInWith += token }
    }
    private val resolve = object : ResolveAccountSessionUseCase {
        override suspend fun resolve(forceRefresh: Boolean) = AccountSessionState.ActivationRequired
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun model(repository: FakeRepository, email: String = "olha@example.com", resendIn: Int = 0) =
        EmailCodeViewModel(repository, authenticator, resolve, email, resendIn)

    @Test
    fun `send code trims and lowercases the address and reports the wait`() = runTest(dispatcher.scheduler) {
        val repository = FakeRepository()
        val model = model(repository, email = "")
        model.setEmail("  Olha@Example.com ")
        var sent: Pair<String, Int>? = null

        model.sendCode { email, wait -> sent = email to wait }
        advanceUntilIdle()

        assertEquals(listOf("olha@example.com"), repository.sentTo)
        assertEquals("olha@example.com" to 60, sent)
    }

    @Test
    fun `a refused address shows the problem and stays on the screen`() = runTest(dispatcher.scheduler) {
        val repository = FakeRepository().apply { sendResult = EmailCodeSendResult.InvalidEmail }
        val model = model(repository)
        var sent = false

        model.sendCode { _, _ -> sent = true }
        advanceUntilIdle()

        assertFalse(sent)
        assertEquals(EmailCodeProblem.InvalidEmail, model.state.value.problem)
    }

    @Test
    fun `the sixth digit verifies and signs in with the custom token`() = runTest(dispatcher.scheduler) {
        val repository = FakeRepository()
        val model = model(repository)
        var account: AccountSessionState? = null

        "482017".forEach { model.typeDigit(it.digitToInt()) { state -> account = state } }
        advanceUntilIdle()

        assertEquals(listOf("olha@example.com" to "482017"), repository.verified)
        assertEquals(listOf("token"), signedInWith)
        assertEquals(AccountSessionState.ActivationRequired, account)
    }

    @Test
    fun `a wrong code is marked and the next key starts again`() = runTest(dispatcher.scheduler) {
        val repository = FakeRepository().apply { verifyResult = EmailCodeVerifyResult.WrongCode(attemptsLeft = 4) }
        val model = model(repository)

        "482017".forEach { model.typeDigit(it.digitToInt()) {} }
        advanceUntilIdle()
        assertEquals(EmailCodeProblem.WrongCode, model.state.value.problem)
        assertEquals("482017", model.state.value.code)
        assertTrue(model.state.value.codeIsWrong)

        model.typeDigit(5) {}
        assertEquals("5", model.state.value.code)
        assertNull(model.state.value.problem)
    }

    @Test
    fun `a failed Firebase sign-in clears the code and says so`() = runTest(dispatcher.scheduler) {
        authResult = AuthResult.Failure(AuthFailureReason.Network)
        val model = model(FakeRepository())

        "123456".forEach { model.typeDigit(it.digitToInt()) {} }
        advanceUntilIdle()

        assertEquals(EmailCodeProblem.SignInFailed, model.state.value.problem)
        assertEquals("", model.state.value.code)
    }

    @Test
    fun `a new code waits for the countdown`() = runTest(dispatcher.scheduler) {
        val repository = FakeRepository()
        val model = model(repository, resendIn = 2)
        assertFalse(model.state.value.canResend)

        model.resendCode()
        runCurrent()
        assertTrue(repository.sentTo.isEmpty())

        advanceTimeBy(2_001)
        assertEquals(0, model.state.value.resendInSeconds)
        model.resendCode()
        runCurrent()
        assertEquals(listOf("olha@example.com"), repository.sentTo)
        assertEquals(60, model.state.value.resendInSeconds)
    }
}
