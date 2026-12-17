package com.dps.setry.data.activity.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerBinaryResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.domain.activity.api.ActivityExpenseInvolvement
import com.dps.setry.domain.activity.api.ActivityExpenseRole
import com.dps.setry.domain.activity.api.ActivityPaymentStatus
import com.dps.setry.domain.activity.api.ActivityResult
import com.dps.setry.domain.activity.api.ActivityTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerActivityRepositoryTest {
    @Test
    fun `failed repeat refresh preserves cached account-scoped feed`() = runTest {
        val client = FakeClient().apply { getResults += successPage(unread = 2) }
        val store = RoomActivityStore(FakeDao())
        val repository = WorkerActivityRepository(client, store, enabled = true, nowEpochMillis = { 10L })
        val owner = UserId("owner-a")

        assertTrue(repository.refresh(owner) is ActivityResult.Success)
        client.getResults += WorkerApiResult.Failure(WorkerNetworkError.ConnectionFailed)
        repository.refresh(owner)

        val cached = repository.observeFeed(owner).first()
        assertEquals(listOf("event-1"), cached.events.map { it.id.value })
        assertEquals(2, cached.unreadCount)
        assertTrue(repository.observeFeed(UserId("owner-b")).first().events.isEmpty())
    }

    @Test
    fun `pagination appends using the cached opaque cursor`() = runTest {
        val client = FakeClient().apply {
            getResults += successPage(eventId = "event-1", nextCursor = "cursor/one")
            getResults += successPage(eventId = "event-2", nextCursor = null)
        }
        val repository = WorkerActivityRepository(client, RoomActivityStore(FakeDao()), enabled = true)
        val owner = UserId("owner")

        repository.refresh(owner)
        repository.loadNextPage(owner)

        assertEquals(2, repository.observeFeed(owner).first().events.size)
        assertTrue(client.getPaths.last().contains("cursor=cursor%2Fone"))
    }

    @Test
    fun `seen clears locally and failed cursor is coalesced for retry`() = runTest {
        val client = FakeClient().apply {
            getResults += successPage(unread = 5, markSeenCursor = "seen-5")
            seenResults += WorkerApiResult.Failure(WorkerNetworkError.ConnectionFailed)
        }
        val store = RoomActivityStore(FakeDao())
        val repository = WorkerActivityRepository(client, store, enabled = true, idempotencyKey = { "key" })
        val owner = UserId("owner")
        repository.refresh(owner)

        assertTrue(repository.markSeen(owner) is ActivityResult.Failure)
        assertEquals(0, repository.observeUnreadCount(owner).first())
        assertEquals("seen-5", store.state(owner)?.pendingSeenCursor)

        client.getResults += successPage(unread = 0, markSeenCursor = "seen-5")
        client.seenResults += WorkerApiResult.Success(WorkerApiResponse(200, "{}"))
        repository.refresh(owner)

        assertNull(store.state(owner)?.pendingSeenCursor)
        assertEquals(2, client.seenCalls)
    }

    @Test
    fun `payment notes map with their actions and unknown event types are skipped`() = runTest {
        val client = FakeClient().apply {
            getResults += WorkerApiResult.Success(
                WorkerApiResponse(
                    200,
                    """{
                      "events":[
                        {"id":"p-1","type":"PAYMENT_RECORDED",
                         "actor":{"userId":"friend-1","displayName":"Alice"},
                         "target":{"kind":"PAYMENT","id":"payment-1"},
                         "occurredAt":"2026-12-16T10:00:00Z",
                         "payment":{"amountMinor":2500,"currency":"EUR","method":"CASH","status":"RECORDED",
                                    "direction":"THEY_PAID","recordedByYou":false}},
                        {"id":"p-2","type":"PAYMENT_RECORDED",
                         "actor":{"userId":"friend-2","displayName":"Bo"},
                         "target":{"kind":"PAYMENT","id":"payment-2"},
                         "occurredAt":"2026-12-16T09:00:00Z",
                         "payment":{"amountMinor":900,"currency":"USD","method":"BANK_TRANSFER","status":"RECORDED",
                                    "direction":"YOU_PAID","recordedByYou":false}},
                        {"id":"x-1","type":"SOMETHING_NEW","target":{"kind":"OTHER"},"occurredAt":"2026-12-16T08:00:00Z"}
                      ],
                      "unreadCount":2
                    }""".trimIndent(),
                ),
            )
        }
        val repository = WorkerActivityRepository(client, RoomActivityStore(FakeDao()), enabled = true)
        val owner = UserId("owner")

        assertTrue(repository.refresh(owner) is ActivityResult.Success)

        val events = repository.observeFeed(owner).first().events.associateBy { it.id.value }
        assertEquals(setOf("p-1", "p-2"), events.keys)
        val theyPaid = events.getValue("p-1")
        assertEquals(ActivityTarget.Payment("payment-1", UserId("friend-1")), theyPaid.target)
        assertEquals(2500L, theyPaid.payment?.amountMinor)
        assertTrue(theyPaid.payment!!.canConfirm)
        assertTrue(theyPaid.payment!!.canMarkNotReceived)
        // When the friend recorded that you paid them, you can confirm but not reject it.
        val youPaid = events.getValue("p-2").payment!!
        assertTrue(youPaid.canConfirm)
        assertFalse(youPaid.canMarkNotReceived)
        assertEquals(ActivityPaymentStatus.RECORDED, youPaid.status)
    }

    @Test
    fun `group notes keep the group name and open the group, or nothing once you left`() = runTest {
        val client = FakeClient().apply {
            getResults += WorkerApiResult.Success(
                WorkerApiResponse(
                    200,
                    """{
                      "events":[
                        {"id":"g-1","type":"GROUP_MEMBER_ADDED",
                         "actor":{"userId":"friend-1","displayName":"Alice"},
                         "target":{"kind":"GROUP","id":"group-1"},
                         "occurredAt":"2026-12-16T10:00:00Z",
                         "group":{"id":"group-1","name":"Trip to Paris"}},
                        {"id":"g-2","type":"GROUP_MEMBER_ADDED",
                         "actor":{"userId":"friend-1","displayName":"Alice"},
                         "target":{"kind":"UNAVAILABLE"},
                         "occurredAt":"2026-12-15T10:00:00Z"}
                      ],
                      "unreadCount":1
                    }""".trimIndent(),
                ),
            )
        }
        val repository = WorkerActivityRepository(client, RoomActivityStore(FakeDao()), enabled = true)
        val owner = UserId("owner")

        assertTrue(repository.refresh(owner) is ActivityResult.Success)

        val events = repository.observeFeed(owner).first().events.associateBy { it.id.value }
        assertEquals(ActivityTarget.Group("group-1"), events.getValue("g-1").target)
        assertEquals("Trip to Paris", events.getValue("g-1").groupName)
        assertEquals(ActivityTarget.Unavailable, events.getValue("g-2").target)
        assertNull(events.getValue("g-2").groupName)
    }

    @Test
    fun `expense notes keep who paid, your part, the group and the actor's character`() = runTest {
        val client = FakeClient().apply {
            getResults += WorkerApiResult.Success(
                WorkerApiResponse(
                    200,
                    """{
                      "events":[
                        {"id":"e-1","type":"EXPENSE_CREATED",
                         "actor":{"userId":"friend-1","displayName":"Jaime","character":"TRI"},
                         "target":{"kind":"EXPENSE","id":"expense-1"},
                         "occurredAt":"2026-12-16T10:00:00Z",
                         "expense":{"title":"Taxi","amountMinor":2400,"currency":"USD","date":"2026-12-16",
                                    "groupName":"Trip to Paris",
                                    "paidBy":{"displayName":"Jaime","isYou":false},
                                    "you":{"kind":"BORROWED","amountMinor":1200}}},
                        {"id":"p-1","type":"PAYMENT_RECORDED",
                         "actor":{"userId":"friend-1","displayName":"Jaime"},
                         "target":{"kind":"PAYMENT","id":"payment-1"},
                         "occurredAt":"2026-12-15T10:00:00Z",
                         "payment":{"amountMinor":1800,"currency":"USD","method":"CASH","status":"RECORDED",
                                    "direction":"THEY_PAID","groupName":"Birthday party"}}
                      ],
                      "unreadCount":0
                    }""".trimIndent(),
                ),
            )
        }
        val repository = WorkerActivityRepository(client, RoomActivityStore(FakeDao()), enabled = true)
        val owner = UserId("owner")

        assertTrue(repository.refresh(owner) is ActivityResult.Success)

        val events = repository.observeFeed(owner).first().events.associateBy { it.id.value }
        val expense = events.getValue("e-1")
        assertEquals("TRI", expense.actor?.characterKey)
        assertEquals("Trip to Paris", expense.groupName)
        assertEquals(ActivityExpenseInvolvement(false, "Jaime", ActivityExpenseRole.BORROWED, 1200), expense.expenseInvolvement)
        val payment = events.getValue("p-1")
        assertEquals("Birthday party", payment.groupName)
        assertNull(payment.actor?.characterKey)
        assertNull(payment.expenseInvolvement)
    }

    private fun successPage(
        eventId: String = "event-1",
        unread: Int = 0,
        nextCursor: String? = null,
        markSeenCursor: String? = null,
    ) = WorkerApiResult.Success(
        WorkerApiResponse(
            200,
            """{
              "events":[{
                "id":"$eventId",
                "type":"EXPENSE_CREATED",
                "target":{"kind":"EXPENSE","id":"expense-1"},
                "occurredAt":"2026-08-13T10:00:00Z",
                "expense":{"title":"Lunch","amountMinor":1299,"currency":"EUR"}
              }],
              "nextCursor":${nextCursor?.let { "\"$it\"" } ?: "null"},
              "unreadCount":$unread,
              "markSeenCursor":${markSeenCursor?.let { "\"$it\"" } ?: "null"}
            }""".trimIndent(),
        ),
    )

    private class FakeClient : AuthenticatedWorkerApiClient {
        val getResults = ArrayDeque<WorkerApiResult>()
        val seenResults = ArrayDeque<WorkerApiResult>()
        val getPaths = mutableListOf<String>()
        var seenCalls = 0

        override suspend fun get(path: String, forceCredentialRefresh: Boolean): WorkerApiResult {
            getPaths += path
            return getResults.removeFirst()
        }

        override suspend fun sendJson(
            method: String,
            path: String,
            body: String?,
            headers: Map<String, String>,
        ): WorkerApiResult {
            seenCalls++
            return seenResults.removeFirst()
        }

        override suspend fun sendBytes(
            method: String,
            path: String,
            body: ByteArray,
            contentType: String,
            headers: Map<String, String>,
        ): WorkerApiResult = WorkerApiResult.Failure(WorkerNetworkError.Unknown)

        override suspend fun getBinary(path: String): WorkerBinaryResult =
            WorkerBinaryResult.Failure(WorkerNetworkError.Unknown)
    }

    private class FakeDao : ActivityDao {
        private val eventFlows = mutableMapOf<String, MutableStateFlow<List<ActivityEventEntity>>>()
        private val states = mutableMapOf<String, MutableStateFlow<ActivityFeedStateEntity?>>()
        private var session: ActivityCacheSessionEntity? = null

        override fun observeEvents(owner: String): Flow<List<ActivityEventEntity>> = events(owner)
        override fun observeState(owner: String): Flow<ActivityFeedStateEntity?> = state(owner)
        override suspend fun readState(owner: String): ActivityFeedStateEntity? = state(owner).value

        override suspend fun insertEvents(events: List<ActivityEventEntity>) {
            events.groupBy { it.ownerUserId }.forEach { (owner, incoming) ->
                val merged = (events(owner).value + incoming)
                    .associateBy { it.eventId }
                    .values
                    .toList()
                events(owner).value = merged
            }
        }

        override suspend fun writeState(state: ActivityFeedStateEntity) {
            this.state(state.ownerUserId).value = state
        }

        override suspend fun deleteEvents(owner: String) { events(owner).value = emptyList() }
        override suspend fun deleteState(owner: String) { state(owner).value = null }
        override suspend fun readSession(): ActivityCacheSessionEntity? = session
        override suspend fun writeSession(session: ActivityCacheSessionEntity) { this.session = session }

        private fun events(owner: String) = eventFlows.getOrPut(owner) { MutableStateFlow(emptyList()) }
        private fun state(owner: String) = states.getOrPut(owner) { MutableStateFlow(null) }
    }
}
