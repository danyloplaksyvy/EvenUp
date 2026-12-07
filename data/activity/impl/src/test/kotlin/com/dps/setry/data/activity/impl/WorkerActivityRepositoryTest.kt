package com.dps.setry.data.activity.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResponse
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerBinaryResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.domain.activity.api.ActivityResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
