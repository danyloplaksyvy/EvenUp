package com.dps.setry.feature.friends.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.AvatarState
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileAvatar
import com.dps.setry.domain.account.api.ProfileVersion
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.CreateFriendInviteUseCase
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.LoadNextFriendsUseCase
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.SearchFriendsLocallyUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.social.api.SocialResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FriendsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `remote search is debounced and stale work is cancelled`() = runTest(dispatcher.scheduler) {
        val localFriend = friend("localfriend", "Local Friend")
        val model = createModel(localFriend) { username ->
            if (username == "alice") delay(2_000)
            SocialResult.Success(profile(username, username.replaceFirstChar(Char::uppercase)))
        }
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }

        model.setQuery("alice")
        advanceTimeBy(600)
        model.setQuery("bob")
        advanceTimeBy(500)
        runCurrent()

        assertEquals("bob", model.state.value.remoteResult?.username?.value)
        assertEquals(localFriend, model.state.value.localFriends.single())
        collection.cancel()
    }

    @Test
    fun `remote failure retains cached local results`() = runTest(dispatcher.scheduler) {
        val localFriend = friend("cachedfriend", "Cached Friend")
        val model = createModel(localFriend) { SocialResult.Failure(SocialFailure.Offline) }
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }

        model.setQuery("missing")
        advanceTimeBy(500)
        runCurrent()

        assertSame(SocialFailure.Offline, model.state.value.error)
        assertEquals(localFriend, model.state.value.localFriends.single())
        collection.cancel()
    }

    @Test
    fun `offline mutations are blocked before repository invocation`() = runTest(dispatcher.scheduler) {
        var sendCalls = 0
        val localFriend = friend("cachedfriend", "Cached Friend")
        val model = createModel(
            localFriend = localFriend,
            remote = { SocialResult.Success(null) },
            accountRepository = FakeAccountRepository(offline = true),
            send = {
                sendCalls++
                SocialResult.Success(Unit)
            },
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()

        model.sendRequest(profile("remoteuser", "Remote User"))
        runCurrent()

        assertEquals(0, sendCalls)
        assertSame(SocialFailure.Offline, model.state.value.error)
        collection.cancel()
    }

    @Test
    fun `invalid query cancels searching indicator`() = runTest(dispatcher.scheduler) {
        val localFriend = friend("cachedfriend", "Cached Friend")
        val model = createModel(localFriend) {
            delay(2_000)
            SocialResult.Success(null)
        }
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }

        model.setQuery("alice")
        advanceTimeBy(500)
        runCurrent()
        assertTrue(model.state.value.isSearching)
        model.setQuery("x")
        advanceTimeBy(500)
        runCurrent()

        assertEquals(false, model.state.value.isSearching)
        collection.cancel()
    }

    private fun createModel(
        localFriend: Friend,
        accountRepository: AccountRepository = FakeAccountRepository(),
        send: suspend (UserId) -> SocialResult<Unit> = { SocialResult.Success(Unit) },
        remote: suspend (String) -> SocialResult<PublicUserProfile?>,
    ) = FriendsViewModel(
        accountRepository = accountRepository,
        searchLocal = object : SearchFriendsLocallyUseCase {
            override fun invoke(ownerUserId: UserId, query: String): Flow<List<Friend>> =
                MutableStateFlow(listOf(localFriend))
        },
        searchRemote = object : SearchUserByUsernameUseCase {
            override suspend fun invoke(username: String) = remote(username)
        },
        refreshFriends = object : RefreshFriendsUseCase {
            override suspend fun invoke(ownerUserId: UserId) = SocialResult.Success(Unit)
        },
        sendRequest = object : SendFriendRequestUseCase {
            override suspend fun invoke(userId: UserId) = send(userId)
        },
        createInvite = object : CreateFriendInviteUseCase {
            override suspend fun invoke() = SocialResult.Failure(SocialFailure.Unknown)
        },
        loadNextFriends = object : LoadNextFriendsUseCase {
            override suspend fun invoke(ownerUserId: UserId) =
                SocialResult.Success(com.dps.setry.domain.social.api.SocialPage<Friend>(emptyList(), null))
        },
        analytics = SocialAnalytics { },
    )

    private fun friend(username: String, name: String) = Friend(
        profile = profile(username, name).copy(relationshipState = RelationshipState.FRIEND),
        friendshipCreatedAtEpochMillis = 1,
        lastUsedAtEpochMillis = null,
    )

    private fun profile(username: String, name: String) = PublicUserProfile(
        userId = UserId("user-$username"),
        username = requireNotNull(Username.parse(username)),
        displayName = name,
        avatarUrl = null,
        relationshipState = RelationshipState.NONE,
    )
}

private class FakeAccountRepository(offline: Boolean = false) : AccountRepository {
    private val ownerId = AccountId("owner")
    private val account = Account(
        id = ownerId,
        state = AccountState.Active,
        profile = Profile(
            ownerAccountId = ownerId,
            username = requireNotNull(Username.parse("owner")),
            displayName = "Owner",
            version = ProfileVersion(1),
            avatar = ProfileAvatar(AvatarState.None, available = false, revision = 0),
            updatedAt = "2026-08-02T00:00:00Z",
        ),
    )
    private val session = MutableStateFlow<AccountSessionState>(
        if (offline) AccountSessionState.Offline(account) else AccountSessionState.Ready(account),
    )

    override fun observeSession(): Flow<AccountSessionState> = session
    override suspend fun resolve(forceRefresh: Boolean): AccountSessionState = session.value
    override suspend fun activate(command: com.dps.setry.domain.account.api.ActivateAccountCommand) = session.value
    override suspend fun requestDeletion() = session.value
    override suspend fun cancelDeletion() = session.value
    override suspend fun lock() = Unit
}
