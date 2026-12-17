package com.dps.setry.core.network.impl

import com.dps.setry.core.auth.api.AppAttestationFailureReason
import com.dps.setry.core.auth.api.AppAttestationResult
import com.dps.setry.core.auth.api.AppAttestationTokenProvider
import com.dps.setry.core.auth.api.AuthTokenProvider
import com.dps.setry.core.network.api.WorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthenticatedWorkerApiClientTest {
    @Test
    fun `protected request adds identity app check and request id headers`() = runBlocking {
        val delegate = RecordingWorkerClient(
            mutableListOf(WorkerApiResult.Success(WorkerApiResponse(200, "{}"))),
        )
        val client = DefaultAuthenticatedWorkerApiClient(
            delegate,
            RecordingAuthTokens(),
            FixedAppAttestation(AppAttestationResult.Available("app-check")),
        )

        client.sendJson("POST", "/v2/ai/jobs", "{}")

        val headers = delegate.requests.single().headers
        assertEquals("Bearer id-token", headers["Authorization"])
        assertEquals("app-check", headers["X-Firebase-AppCheck"])
        assertTrue(headers["X-Request-Id"]?.startsWith("android-") == true)
    }

    @Test
    fun `401 forces exactly one refresh and reuses request id`() = runBlocking {
        val tokens = RecordingAuthTokens()
        val delegate = RecordingWorkerClient(
            mutableListOf(
                WorkerApiResult.Failure(
                    WorkerNetworkError.HttpFailure(
                        401,
                        """{"error":{"code":"INVALID_TOKEN"},"requestId":"worker-one"}""",
                    ),
                ),
                WorkerApiResult.Success(WorkerApiResponse(200, "{}")),
            ),
        )
        val client = DefaultAuthenticatedWorkerApiClient(
            delegate,
            tokens,
            FixedAppAttestation(AppAttestationResult.Available("app-check")),
        )

        val result = client.sendJson("POST", "/v2/ai/jobs", "{}")

        assertTrue(result is WorkerApiResult.Success)
        assertEquals(listOf(false, true), tokens.refreshes)
        assertEquals(
            delegate.requests[0].headers["X-Request-Id"],
            delegate.requests[1].headers["X-Request-Id"],
        )
    }

    @Test
    fun `403 is not retried`() = runBlocking {
        val tokens = RecordingAuthTokens()
        val delegate = RecordingWorkerClient(
            mutableListOf(
                WorkerApiResult.Failure(
                    WorkerNetworkError.HttpFailure(
                        403,
                        """{"error":{"code":"INVALID_APP_CHECK_TOKEN"},"requestId":"worker-one"}""",
                    ),
                ),
            ),
        )
        val client = DefaultAuthenticatedWorkerApiClient(
            delegate,
            tokens,
            FixedAppAttestation(
                AppAttestationResult.Unavailable(AppAttestationFailureReason.MissingRegistration),
            ),
        )

        client.sendJson("POST", "/v2/receipts/parse", "{}")

        assertEquals(listOf(false), tokens.refreshes)
        assertEquals(1, delegate.requests.size)
        assertFalse(delegate.requests.single().headers.containsKey("X-Firebase-AppCheck"))
    }

    @Test
    fun `forced account get refreshes identity and app check credentials`() = runBlocking {
        val tokens = RecordingAuthTokens()
        val attestation = FixedAppAttestation(AppAttestationResult.Available("app-check"))
        val delegate = RecordingWorkerClient(
            mutableListOf(WorkerApiResult.Success(WorkerApiResponse(200, "{}"))),
        )
        val client = DefaultAuthenticatedWorkerApiClient(delegate, tokens, attestation)

        client.get("/v2/account", forceCredentialRefresh = true)

        assertEquals(listOf(true), tokens.refreshes)
        assertEquals(listOf(true), attestation.refreshes)
    }

    @Test
    fun `v2 adapter protects only AI and receipt routes`() = runBlocking {
        val delegate = RecordingAuthenticatedClient()
        val client = AuthenticatedV2WorkerApiClient(delegate)

        client.postJson("/v1/expenses/interpret", "{}")
        client.postJson("/v1/receipts/parse", "{}")
        client.postJson("/v1/expenses", "{}")

        assertEquals(
            listOf("/v2/ai/jobs", "/v2/receipts/parse", "/v1/expenses"),
            delegate.paths,
        )
    }
}

private class RecordingAuthTokens : AuthTokenProvider {
    val refreshes = mutableListOf<Boolean>()

    override suspend fun getIdToken(forceRefresh: Boolean): String {
        refreshes += forceRefresh
        return "id-token"
    }
}

private class FixedAppAttestation(
    private val result: AppAttestationResult,
) : AppAttestationTokenProvider {
    val refreshes = mutableListOf<Boolean>()

    override suspend fun getToken(forceRefresh: Boolean): AppAttestationResult {
        refreshes += forceRefresh
        return result
    }
}

private data class RecordedRequest(val path: String, val headers: Map<String, String>)

private class RecordingWorkerClient(
    private val results: MutableList<WorkerApiResult>,
) : WorkerApiClient {
    val requests = mutableListOf<RecordedRequest>()

    override suspend fun get(path: String): WorkerApiResult = error("Not used")

    override suspend fun postJson(
        path: String,
        body: String,
        headers: Map<String, String>,
    ): WorkerApiResult = requestJson("POST", path, body, headers)

    override suspend fun requestJson(
        method: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
    ): WorkerApiResult {
        requests += RecordedRequest(path, headers)
        return results.removeFirst()
    }
}

private class RecordingAuthenticatedClient : com.dps.setry.core.network.api.AuthenticatedWorkerApiClient {
    val paths = mutableListOf<String>()

    override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult = error("Not used")

    override suspend fun sendJson(
        method: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
    ): WorkerApiResult {
        paths += path
        return WorkerApiResult.Success(WorkerApiResponse(200, "{}"))
    }

    override suspend fun sendBytes(
        method: String,
        path: String,
        body: ByteArray,
        contentType: String,
        headers: Map<String, String>,
    ): WorkerApiResult = error("Not used")
}
