package com.dps.setry.data.account.impl

import com.dps.setry.core.auth.api.AuthIdentity
import com.dps.setry.core.auth.api.AuthProviderType
import com.dps.setry.core.auth.api.AuthSessionManager
import com.dps.setry.core.database.api.AccountProfileCache
import com.dps.setry.core.database.api.AccountScopedCacheManager
import com.dps.setry.core.database.api.CachedProfileRecord
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.account.api.LegalAcceptanceRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountSessionFailureReason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerAccountRepositoryTest {
    @Test
    fun signedInFirebaseIdentityCanRemainUnregistered() = runBlocking {
        val repository = repository(
            response = """{"state":"ACTIVATION_REQUIRED","profile":null}""",
        )

        assertEquals(AccountSessionState.ActivationRequired, repository.resolve())
    }

    @Test
    fun readyAccountActivatesAndOwnsCachedProfile() = runBlocking {
        val cache = FakeCache()
        val repository = repository(
            response = readyResponse("account-a", "dana_user"),
            cache = cache,
        )

        val state = repository.resolve()

        assertTrue(state is AccountSessionState.Ready)
        assertEquals("account-a", cache.activeAccountId())
        assertEquals("account-a", cache.read("account-a")?.ownerAccountId)
        assertEquals("dana_user", cache.read("account-a")?.username)
    }

    @Test
    fun signedOutResolutionLocksServerCache() = runBlocking {
        val cache = FakeCache().apply { replaceActiveAccount("account-a") }
        val repository = repository(response = "{}", cache = cache, signedIn = false)

        assertEquals(AccountSessionState.SignedOut, repository.resolve())
        assertFalse(cache.activeAccountId() != null)
    }

    @Test
    fun `missing app check remains authenticated and exposes attestation failure`() = runBlocking {
        val repository = repository(
            client = ResultClient(
                WorkerApiResult.Failure(
                    WorkerNetworkError.HttpFailure(
                        403,
                        """{"error":{"code":"APP_CHECK_REQUIRED"}}""",
                    ),
                ),
            ),
        )

        val state = repository.resolve()

        assertEquals(
            AccountSessionState.Failed(AccountSessionFailureReason.AppAttestation),
            state,
        )
    }

    @Test
    fun `real unauthorized response becomes signed out`() = runBlocking {
        val cache = FakeCache().apply { replaceActiveAccount("account-a") }
        val repository = repository(
            cache = cache,
            client = ResultClient(
                WorkerApiResult.Failure(
                    WorkerNetworkError.HttpFailure(401, """{"error":{"code":"AUTH_REQUIRED"}}"""),
                ),
            ),
        )

        assertEquals(AccountSessionState.SignedOut, repository.resolve())
        assertEquals(null, cache.activeAccountId())
    }

    @Test
    fun `concurrent resolutions share one protected account request`() = runBlocking {
        val client = BlockingClient(readyResponse("account-a", "dana_user"))
        val repository = repository(client = client)

        coroutineScope {
            val first = async { repository.resolve() }
            client.started.await()
            val second = async { repository.resolve() }
            client.release.complete(Unit)
            assertTrue(first.await() is AccountSessionState.Ready)
            assertTrue(second.await() is AccountSessionState.Ready)
        }

        assertEquals(1, client.calls)
    }

    @Test
    fun `forced resolution refreshes both credentials`() = runBlocking {
        val client = ResultClient(
            WorkerApiResult.Success(WorkerApiResponse(200, readyResponse("account-a", "dana_user"))),
        )

        repository(client = client).resolve(forceRefresh = true)

        assertEquals(listOf(true), client.forceRefreshes)
    }
}

private fun repository(
    response: String = "{}",
    cache: FakeCache = FakeCache(),
    signedIn: Boolean = true,
    client: AuthenticatedWorkerApiClient = FakeClient(response),
) = WorkerAccountRepository(
    client = client,
    authSessionManager = object : AuthSessionManager {
        override fun currentIdentity(): AuthIdentity? = if (signedIn) AuthIdentity(
            AuthProviderType.Google, "Dana", "private@example.test", null, true,
        ) else null
        override suspend fun signOut() = Unit
    },
    profileCache = cache,
    cacheManager = cache,
    legal = object : LegalAcceptanceRepository {
        override val termsUrl = "https://example.test/terms"
        override val privacyUrl = "https://example.test/privacy"
        override val termsVersion = "terms-v1"
        override val privacyVersion = "privacy-v1"
    },
    enabled = true,
)

private class FakeClient(private val response: String) : AuthenticatedWorkerApiClient {
    override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult = success()
    override suspend fun sendJson(method: String, path: String, body: String?, headers: Map<String, String>) = success()
    override suspend fun sendBytes(method: String, path: String, body: ByteArray, contentType: String, headers: Map<String, String>) = success()
    private fun success() = WorkerApiResult.Success(WorkerApiResponse(200, response))
}

private class ResultClient(private val result: WorkerApiResult) : AuthenticatedWorkerApiClient {
    val forceRefreshes = mutableListOf<Boolean>()

    override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult {
        forceRefreshes += forceCredentialRefresh
        return result
    }

    override suspend fun sendJson(method: String, path: String, body: String?, headers: Map<String, String>) = result
    override suspend fun sendBytes(method: String, path: String, body: ByteArray, contentType: String, headers: Map<String, String>) = result
}

private class BlockingClient(private val response: String) : AuthenticatedWorkerApiClient {
    val started = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    var calls = 0

    override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult {
        calls++
        started.complete(Unit)
        release.await()
        return WorkerApiResult.Success(WorkerApiResponse(200, response))
    }

    override suspend fun sendJson(method: String, path: String, body: String?, headers: Map<String, String>) = error("unused")
    override suspend fun sendBytes(method: String, path: String, body: ByteArray, contentType: String, headers: Map<String, String>) = error("unused")
}

private class FakeCache : AccountProfileCache, AccountScopedCacheManager {
    private val profiles = mutableMapOf<String, CachedProfileRecord>()
    private var active: String? = null
    private var last: String? = null
    override fun observe(ownerAccountId: String): Flow<CachedProfileRecord?> = flowOf(profiles[ownerAccountId])
    override suspend fun read(ownerAccountId: String) = profiles[ownerAccountId]
    override suspend fun write(profile: CachedProfileRecord) { profiles[profile.ownerAccountId] = profile }
    override suspend fun replaceActiveAccount(accountId: String) {
        if (last != null && last != accountId) profiles.remove(last)
        active = accountId
        last = accountId
    }
    override suspend fun lock() { active = null }
    override suspend fun activeAccountId() = active
    override suspend fun lastAccountId() = last
    override suspend fun clearAccount(accountId: String) { profiles.remove(accountId) }
}

private fun readyResponse(accountId: String, username: String) = """
    {
      "state":"READY",
      "accountId":"$accountId",
      "profile":{
        "username":"$username",
        "displayName":"Dana",
        "version":1,
        "avatar":{"state":"NONE","available":false,"revision":0},
        "updatedAt":"2026-08-02T00:00:00Z"
      }
    }
""".trimIndent()
