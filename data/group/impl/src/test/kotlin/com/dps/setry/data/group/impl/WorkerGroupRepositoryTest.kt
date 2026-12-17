package com.dps.setry.data.group.impl

import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.CreateGroupCommand
import com.dps.setry.domain.group.api.GroupFailure
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupResult
import com.dps.setry.domain.group.api.Involvement
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerGroupRepositoryTest {
    private val owner = UserId("owner")
    private val groupId = "11111111-1111-4111-8111-111111111111"
    private val friendId = "22222222-2222-4222-8222-222222222222"

    @Test
    fun `refresh decodes groups and shares them through the cache`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """
            {"displayCurrency":"USD","rateDate":"2026-12-15","groups":[
              {"id":"$groupId","name":"Trip to Paris","kind":"TRIP","memberCount":5,"updatedAt":"2026-12-17T10:00:00Z",
               "balances":[{"currency":"USD","amountMinor":8650}],"total":{"currency":"USD","amountMinor":8650,"approximate":false}},
              {"id":"$friendId","name":"Birthday","kind":"PARTY","memberCount":8,"updatedAt":"2026-06-01T10:00:00Z"}],
             "overall":{"currency":"USD","owedToYouMinor":8650,"youOweMinor":0,"approximate":false}}
            """,
        )
        val repository = WorkerGroupRepository(client, FakeStore(), enabled = true)

        val result = repository.refresh(owner, "USD")

        assertEquals("/v2/groups?currency=USD", client.paths.single())
        val overview = (result as GroupResult.Success).value
        assertEquals(GroupKind.Trip, overview.groups[0].kind)
        assertEquals(listOf(CurrencyAmount("USD", 8650)), overview.groups[0].balances)
        // An unknown type from a newer server reads as Other, and no balances means settled.
        assertEquals(GroupKind.Other, overview.groups[1].kind)
        assertTrue(overview.groups[1].settled)
        assertEquals(overview, repository.observeGroups(owner).first())
    }

    @Test
    fun `detail decodes members, balances and each expense's involvement`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """
            {"displayCurrency":"USD","group":{"id":"$groupId","name":"Trip","kind":"TRIP","createdAt":"2026-12-01T00:00:00Z",
              "spent":[{"currency":"USD","amountMinor":29900}],
              "members":[{"userId":"owner","displayName":"Dan","username":"dan","isYou":true,"isFriend":false},
                         {"userId":"$friendId","displayName":"Ervin","username":"ervin","avatarAvailable":true,"isFriend":false}]},
             "yourBalances":[{"currency":"USD","amountMinor":8650}],
             "yourTotal":{"currency":"USD","amountMinor":8650,"approximate":false},
             "withMembers":[{"userId":"$friendId","displayName":"Ervin","balances":[{"currency":"USD","amountMinor":8650}],
                             "total":{"currency":"USD","amountMinor":8650,"approximate":false}}],
             "betweenOthers":[{"debtorUserId":"a","debtorName":"Ervin","creditorUserId":"b","creditorName":"Adrienne","currency":"USD","amountMinor":1500}],
             "expenses":[{"id":"e1","title":"Groceries","occurredAt":"2026-12-17T09:00:00Z","currency":"USD","totalMinor":3000,
                          "paidBy":{"userId":"b","displayName":"Adrienne","isYou":false},"you":{"kind":"NOT_INVOLVED","amountMinor":0}},
                         {"id":"e2","title":"Louvre tickets","occurredAt":"2026-12-17T08:00:00Z","currency":"USD","totalMinor":12400,
                          "paidBy":{"userId":"owner","displayName":"Dan","isYou":true},"you":{"kind":"LENT","amountMinor":6200}}]}
            """,
        )
        val repository = WorkerGroupRepository(client, FakeStore(), enabled = true)

        val detail = (repository.detail(owner, GroupId(groupId), "USD") as GroupResult.Success).value

        assertEquals("/v2/groups/$groupId?currency=USD", client.paths.single())
        assertEquals(2, detail.members.size)
        assertTrue(detail.members[0].isYou)
        assertEquals(ConvertedTotal("USD", 8650, false), detail.yourTotal)
        assertEquals("Adrienne", detail.betweenOthers.single().creditorName)
        assertEquals(listOf(Involvement.NotInvolved, Involvement.Lent), detail.expenses.map { it.involvement })
        assertEquals(6200, detail.expenses[1].involvementMinor)
    }

    @Test
    fun `create sends a trimmed name, the wire kind and members with an idempotency key`() = runTest {
        val client = FakeClient()
        client.results += ok("""{"displayCurrency":"EUR","group":{"id":"$groupId","name":"Flat","kind":"FLAT"}}""")
        val repository = WorkerGroupRepository(client, FakeStore(), enabled = true, idempotencyKey = { "key-1" })

        val result = repository.create(owner, CreateGroupCommand("  Flat ", GroupKind.Flat, listOf(UserId(friendId))), "EUR")

        assertTrue(result is GroupResult.Success)
        assertEquals("POST /v2/groups?currency=EUR", client.sent.single().first)
        assertEquals("""{"name":"Flat","kind":"FLAT","memberUserIds":["$friendId"]}""", client.sent.single().second)
        assertEquals("key-1", client.headers.single()["Idempotency-Key"])
    }

    @Test
    fun `server refusals become group failures`() = runTest {
        val client = FakeClient()
        client.results += failure(409, """{"error":{"code":"GROUP_BALANCE_NOT_SETTLED"}}""")
        client.results += failure(409, """{"error":{"code":"GROUP_MEMBER_NOT_ELIGIBLE"}}""")
        client.results += failure(404, """{"error":{"code":"GROUP_NOT_FOUND"}}""")
        client.results += WorkerApiResult.Failure(WorkerNetworkError.ConnectionFailed)
        val repository = WorkerGroupRepository(client, FakeStore(), enabled = true)

        assertEquals(GroupResult.Failure(GroupFailure.BalanceNotSettled), repository.leave(owner, GroupId(groupId)))
        assertEquals(
            GroupResult.Failure(GroupFailure.MemberNotEligible),
            repository.addMembers(owner, GroupId(groupId), listOf(UserId(friendId)), "USD"),
        )
        assertEquals(GroupResult.Failure(GroupFailure.NotFound), repository.detail(owner, GroupId(groupId), "USD"))
        assertEquals(GroupResult.Failure(GroupFailure.Offline), repository.refresh(owner, "USD"))
    }

    @Test
    fun `leaving drops the group from the cache and forgets it as the last used group`() = runTest {
        val client = FakeClient()
        client.results += ok(
            """{"displayCurrency":"USD","groups":[{"id":"$groupId","name":"Trip","kind":"TRIP","memberCount":2,"updatedAt":"2026-12-17T10:00:00Z"}]}""",
        )
        client.results += ok("""{"left":true,"groupDeleted":false}""")
        val store = FakeStore()
        val repository = WorkerGroupRepository(client, store, enabled = true)
        repository.refresh(owner, "USD")
        repository.setLastUsedGroup(owner, GroupId(groupId))
        assertEquals(GroupId(groupId), repository.lastUsedGroup(owner))

        repository.leave(owner, GroupId(groupId))

        assertTrue(repository.observeGroups(owner).first()!!.groups.isEmpty())
        assertNull(repository.lastUsedGroup(owner))
    }

    @Test
    fun `nothing is sent when groups are turned off`() = runTest {
        val client = FakeClient()
        val repository = WorkerGroupRepository(client, FakeStore(), enabled = false)
        assertEquals(GroupResult.Failure(GroupFailure.Unavailable), repository.refresh(owner, "USD"))
        assertTrue(client.paths.isEmpty())
    }

    private fun ok(body: String) = WorkerApiResult.Success(WorkerApiResponse(200, body.trimIndent()))

    private fun failure(status: Int, body: String) =
        WorkerApiResult.Failure(WorkerNetworkError.HttpFailure(status, body))

    private class FakeStore : StringDataStore {
        val values = mutableMapOf<String, String>()
        override suspend fun read(key: String): String? = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
    }

    private class FakeClient : AuthenticatedWorkerApiClient {
        val results = ArrayDeque<WorkerApiResult>()
        val paths = mutableListOf<String>()
        val sent = mutableListOf<Pair<String, String?>>()
        val headers = mutableListOf<Map<String, String>>()

        override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult {
            paths += path
            return results.removeFirst()
        }

        override suspend fun sendJson(method: String, path: String, body: String?, headers: Map<String, String>): WorkerApiResult {
            sent += "$method $path" to body
            this.headers += headers
            return results.removeFirst()
        }

        override suspend fun sendBytes(
            method: String,
            path: String,
            body: ByteArray,
            contentType: String,
            headers: Map<String, String>,
        ): WorkerApiResult = error("not used")
    }
}
