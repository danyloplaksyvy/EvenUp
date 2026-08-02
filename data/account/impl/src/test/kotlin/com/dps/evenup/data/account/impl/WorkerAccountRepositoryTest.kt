package com.dps.evenup.data.account.impl

import com.dps.evenup.core.auth.api.AuthIdentity
import com.dps.evenup.core.auth.api.AuthProviderType
import com.dps.evenup.core.auth.api.AuthSessionManager
import com.dps.evenup.core.database.api.AccountProfileCache
import com.dps.evenup.core.database.api.AccountScopedCacheManager
import com.dps.evenup.core.database.api.CachedProfileRecord
import com.dps.evenup.core.network.api.AuthenticatedWorkerApiClient
import com.dps.evenup.core.network.api.WorkerApiResponse
import com.dps.evenup.core.network.api.WorkerApiResult
import com.dps.evenup.data.account.api.LegalAcceptanceRepository
import com.dps.evenup.domain.account.api.AccountSessionState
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
}

private fun repository(
    response: String,
    cache: FakeCache = FakeCache(),
    signedIn: Boolean = true,
) = WorkerAccountRepository(
    client = FakeClient(response),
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
    override suspend fun get(path: String): WorkerApiResult = success()
    override suspend fun sendJson(method: String, path: String, body: String?, headers: Map<String, String>) = success()
    override suspend fun sendBytes(method: String, path: String, body: ByteArray, contentType: String, headers: Map<String, String>) = success()
    private fun success() = WorkerApiResult.Success(WorkerApiResponse(200, response))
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
