package com.dps.setry.data.entitlement.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.domain.entitlement.api.DescribeAllowance
import com.dps.setry.domain.entitlement.api.EntitlementFailure
import com.dps.setry.domain.entitlement.api.EntitlementResult
import com.dps.setry.domain.entitlement.api.Entitlements
import com.dps.setry.domain.entitlement.api.ProSource
import com.dps.setry.domain.entitlement.api.ProStatus
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkerEntitlementRepositoryTest {
    private val owner = UserId("owner")
    private val other = UserId("other")

    @Test
    fun `refresh decodes a free account and caches it for that account only`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """
            {"gatingEnabled":true,
             "pro":{"active":false,"source":null,"productId":null,"expiresAt":null},
             "scan":{"allowed":false},
             "describe":{"freePerMonth":5,"usedThisMonth":2,"remaining":3,"resetsAt":"2027-01-01T00:00:00.000Z"}}
            """,
        )
        val repository = WorkerEntitlementRepository(client, enabled = true)

        val result = repository.refresh(owner)

        val expected = Entitlements(
            gatingEnabled = true,
            pro = ProStatus.None,
            scanAllowed = false,
            describe = DescribeAllowance(5, 2, 3, Instant.parse("2027-01-01T00:00:00Z").toEpochMilli()),
        )
        assertEquals(EntitlementResult.Success(expected), result)
        assertEquals(listOf("/v2/entitlements"), client.paths)
        assertEquals(expected, repository.observe(owner).first())
        assertNull(repository.observe(other).first())

        repository.clear()
        assertNull(repository.observe(owner).first())
    }

    @Test
    fun `refresh decodes PRO with no limit and ignores unknown fields`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """
            {"gatingEnabled":true,"future":1,
             "pro":{"active":true,"source":"REVENUECAT","productId":"pro_yearly","expiresAt":"2027-12-18T10:00:00Z"},
             "scan":{"allowed":true},
             "describe":{"freePerMonth":5,"usedThisMonth":0,"remaining":null,"resetsAt":"2027-01-01T00:00:00.000Z"}}
            """,
        )

        val value = (WorkerEntitlementRepository(client, enabled = true).refresh(owner) as EntitlementResult.Success).value

        assertEquals(
            ProStatus(true, ProSource.RevenueCat, "pro_yearly", Instant.parse("2027-12-18T10:00:00Z").toEpochMilli()),
            value.pro,
        )
        assertNull(value.describe.remaining)
    }

    @Test
    fun `failures are mapped and keep the last good value`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """
            {"gatingEnabled":false,"pro":{"active":false},"scan":{"allowed":true},
             "describe":{"freePerMonth":5,"usedThisMonth":0,"resetsAt":"2027-01-01T00:00:00Z"}}
            """,
        )
        client.results += WorkerApiResult.Failure(WorkerNetworkError.Timeout)
        client.results += WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(401, "{}"))
        client.results += WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(503, "{}"))
        client.results += ok("""{"gatingEnabled":"yes"}""")
        val repository = WorkerEntitlementRepository(client, enabled = true)

        val first = (repository.refresh(owner) as EntitlementResult.Success).value
        assertEquals(EntitlementResult.Failure(EntitlementFailure.Offline), repository.refresh(owner))
        assertEquals(EntitlementResult.Failure(EntitlementFailure.AuthenticationRequired), repository.refresh(owner))
        assertEquals(EntitlementResult.Failure(EntitlementFailure.Unavailable), repository.refresh(owner))
        assertEquals(EntitlementResult.Failure(EntitlementFailure.Unknown), repository.refresh(owner))
        assertEquals(first, repository.observe(owner).first())
    }

    @Test
    fun `nothing is requested while the account foundation is off`() = runTest {
        val client = FakeClient()
        assertEquals(
            EntitlementResult.Failure(EntitlementFailure.Unavailable),
            WorkerEntitlementRepository(client, enabled = false).refresh(owner),
        )
        assertEquals(emptyList<String>(), client.paths)
    }

    private fun ok(body: String) = WorkerApiResult.Success(WorkerApiResponse(200, body.trimIndent()))

    private class FakeClient : AuthenticatedWorkerApiClient {
        val results = ArrayDeque<WorkerApiResult>()
        val paths = mutableListOf<String>()

        override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult {
            paths += path
            return results.removeFirst()
        }

        override suspend fun sendJson(method: String, path: String, body: String?, headers: Map<String, String>): WorkerApiResult =
            error("not used")

        override suspend fun sendBytes(
            method: String,
            path: String,
            body: ByteArray,
            contentType: String,
            headers: Map<String, String>,
        ): WorkerApiResult = error("not used")
    }
}
