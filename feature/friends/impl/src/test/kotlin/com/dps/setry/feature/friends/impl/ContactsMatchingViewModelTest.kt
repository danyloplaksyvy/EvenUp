package com.dps.setry.feature.friends.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.data.balance.api.ContactDiscoveryRepository
import com.dps.setry.data.balance.api.DeviceContactsReader
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.BalanceFriend
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.ContactMatch
import com.dps.setry.domain.balance.api.contactEmailHash
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.social.api.SocialResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ContactsMatchingViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `only normalized hashes leave the device and matches are listed`() = runTest(dispatcher) {
        val discovery = FakeDiscovery()
        val model = ContactsMatchingViewModel(
            discovery,
            FakeContacts(listOf("Alice@Example.com", " alice@example.com", "not an email", "bo@example.com")),
            FakeSendRequest(SocialResult.Success(Unit)),
        )
        model.scan()
        advanceUntilIdle()

        assertEquals(
            listOf(listOf(contactEmailHash("alice@example.com"), contactEmailHash("bo@example.com"))),
            discovery.sent,
        )
        assertTrue(discovery.sent.flatten().none { it!!.contains("@") })
        assertEquals(ContactsScan.Done, model.state.value.scan)
        assertEquals(listOf("alice"), model.state.value.matches.map { it.person.username })
    }

    @Test
    fun `a failed friend request lets the user try again`() = runTest(dispatcher) {
        val model = ContactsMatchingViewModel(
            FakeDiscovery(),
            FakeContacts(emptyList()),
            FakeSendRequest(SocialResult.Failure(SocialFailure.Offline)),
        )
        model.addFriend(UserId("u-alice"))
        advanceUntilIdle()

        assertTrue(model.state.value.requested.isEmpty())
        assertTrue(model.state.value.requestFailed)
    }

    @Test
    fun `the daily limit is reported and stops further batches`() = runTest(dispatcher) {
        val discovery = FakeDiscovery(result = BalanceResult.Failure(BalanceFailure.RateLimited))
        val emails = (1..2500).map { "person$it@example.com" }
        val model = ContactsMatchingViewModel(discovery, FakeContacts(emails), FakeSendRequest(SocialResult.Success(Unit)))
        model.scan()
        advanceUntilIdle()

        assertEquals(1, discovery.sent.size)
        assertEquals(1000, discovery.sent.single().size)
        assertEquals(BalanceFailure.RateLimited, model.state.value.failure)
    }

    private class FakeContacts(private val emails: List<String>) : DeviceContactsReader {
        override suspend fun emails() = emails
    }

    private class FakeSendRequest(private val result: SocialResult<Unit>) : SendFriendRequestUseCase {
        override suspend fun invoke(userId: UserId) = result
    }

    private class FakeDiscovery(
        private val result: BalanceResult<List<ContactMatch>> = BalanceResult.Success(
            listOf(ContactMatch(BalanceFriend(UserId("u-alice"), "Alice", "alice", false), isFriend = false)),
        ),
    ) : ContactDiscoveryRepository {
        val sent = mutableListOf<List<String?>>()
        override suspend fun isDiscoverable(): BalanceResult<Boolean> = BalanceResult.Success(false)
        override suspend fun setDiscoverable(enabled: Boolean): BalanceResult<Boolean> = BalanceResult.Success(enabled)
        override suspend fun match(emailHashes: List<String>): BalanceResult<List<ContactMatch>> {
            sent += emailHashes
            return result
        }
    }
}
