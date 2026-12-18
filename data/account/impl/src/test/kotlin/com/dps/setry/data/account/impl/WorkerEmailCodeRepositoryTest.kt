package com.dps.setry.data.account.impl

import com.dps.setry.core.auth.api.AppAttestationResult
import com.dps.setry.core.auth.api.AppAttestationTokenProvider
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.account.api.EmailCodeSendResult
import com.dps.setry.data.account.api.EmailCodeVerifyResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkerEmailCodeRepositoryTest {
    private class FakeClient(private val result: WorkerApiResult) : WorkerApiClient {
        var path: String? = null
        var body: String? = null
        var headers: Map<String, String> = emptyMap()

        override suspend fun get(path: String): WorkerApiResult = result

        override suspend fun postJson(path: String, body: String, headers: Map<String, String>): WorkerApiResult {
            this.path = path
            this.body = body
            this.headers = headers
            return result
        }
    }

    private val appCheck = object : AppAttestationTokenProvider {
        override suspend fun getToken(forceRefresh: Boolean) = AppAttestationResult.Available("app-check")
    }

    private fun ok(status: Int, body: String) = WorkerApiResult.Success(WorkerApiResponse(status, body))

    private fun failure(status: Int, body: String) =
        WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(status, body))

    @Test
    fun `sending posts the address with App Check and reads the resend wait`(): Unit = runBlocking {
        val client = FakeClient(ok(202, """{"expiresInSeconds":600,"resendAfterSeconds":60}"""))
        val result = WorkerEmailCodeRepository(client, appCheck).sendCode("olha@example.com")

        assertEquals(EmailCodeSendResult.Sent(60), result)
        assertEquals("/v2/auth/email-code", client.path)
        assertEquals("""{"email":"olha@example.com"}""", client.body)
        assertEquals("app-check", client.headers["X-Firebase-AppCheck"])
    }

    @Test
    fun `send failures map to what the screen shows`(): Unit = runBlocking {
        suspend fun send(result: WorkerApiResult) = WorkerEmailCodeRepository(FakeClient(result), appCheck).sendCode("a@b.co")

        assertEquals(EmailCodeSendResult.InvalidEmail, send(failure(400, """{"error":{"code":"INVALID_EMAIL"}}""")))
        assertEquals(EmailCodeSendResult.TooManyRequests, send(failure(429, """{"error":{"code":"RATE_LIMITED"}}""")))
        assertEquals(EmailCodeSendResult.Unavailable, send(failure(503, """{"error":{"code":"EMAIL_SIGN_IN_DISABLED"}}""")))
        assertEquals(EmailCodeSendResult.Network, send(WorkerApiResult.Failure(WorkerNetworkError.Timeout)))
    }

    @Test
    fun `a right code returns the custom token`(): Unit = runBlocking {
        val client = FakeClient(ok(200, """{"customToken":"token-1"}"""))
        val result = WorkerEmailCodeRepository(client, appCheck).verifyCode("olha@example.com", "123456")

        assertEquals(EmailCodeVerifyResult.Verified("token-1"), result)
        assertEquals("/v2/auth/email-code/verify", client.path)
        assertEquals("""{"email":"olha@example.com","code":"123456"}""", client.body)
    }

    @Test
    fun `a wrong code keeps the tries left and an expired code asks for a new one`(): Unit = runBlocking {
        suspend fun verify(result: WorkerApiResult) =
            WorkerEmailCodeRepository(FakeClient(result), appCheck).verifyCode("a@b.co", "000000")

        assertEquals(
            EmailCodeVerifyResult.WrongCode(3),
            verify(failure(400, """{"error":{"code":"EMAIL_CODE_INVALID","details":{"attemptsLeft":3}}}""")),
        )
        assertEquals(EmailCodeVerifyResult.Expired, verify(failure(400, """{"error":{"code":"EMAIL_CODE_EXPIRED"}}""")))
        assertEquals(EmailCodeVerifyResult.Unavailable, verify(ok(200, "{}")))
    }
}
