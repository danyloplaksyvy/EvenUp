package com.dps.setry.feature.friends.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.social.api.PendingFriendInviteRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountSessionFailureReason
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.AvatarState
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileAvatar
import com.dps.setry.domain.account.api.ProfileVersion
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.social.api.AcceptFriendInviteUseCase
import com.dps.setry.domain.social.api.AcceptFriendRequestUseCase
import com.dps.setry.domain.social.api.CancelFriendRequestUseCase
import com.dps.setry.domain.social.api.CreateFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendInviteUseCase
import com.dps.setry.domain.social.api.DeclineFriendRequestUseCase
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.FriendInvite
import com.dps.setry.domain.social.api.FriendRequestId
import com.dps.setry.domain.social.api.InviteToken
import com.dps.setry.domain.social.api.LoadNextFriendsUseCase
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RefreshFriendsUseCase
import com.dps.setry.domain.social.api.SocialRefresh
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.ResolvedFriendInvite
import com.dps.setry.domain.social.api.ResolveFriendInviteUseCase
import com.dps.setry.domain.social.api.SearchFriendsLocallyUseCase
import com.dps.setry.domain.social.api.SearchUserByUsernameUseCase
import com.dps.setry.domain.social.api.SendFriendRequestUseCase
import com.dps.setry.domain.social.api.SocialAnalytics
import com.dps.setry.domain.social.api.SocialAnalyticsEvent
import com.dps.setry.domain.social.api.SocialAnalyticsEventName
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
    fun `a search result for someone already in the friends list is not shown twice`() = runTest(dispatcher.scheduler) {
        val alice = friend("alice", "Alice")
        val model = createModel(alice) { SocialResult.Success(profile("alice", "Alice")) }
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }

        model.setQuery("alice")
        advanceTimeBy(600)
        runCurrent()

        assertEquals(null, model.state.value.remoteResult)
        assertEquals(alice, model.state.value.localFriends.single())
        collection.cancel()
    }

    @Test
    fun `Load more shows only when the refresh says another page exists`() = runTest(dispatcher.scheduler) {
        var more = false
        val model = createModel(
            localFriend = friend("cachedfriend", "Cached Friend"),
            refresh = { SocialResult.Success(SocialRefresh(hasMoreFriends = more)) },
            remote = { SocialResult.Success(null) },
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()

        model.refresh()
        runCurrent()
        assertEquals(false, model.state.value.hasMore)

        more = true
        model.refresh()
        runCurrent()
        assertEquals(true, model.state.value.hasMore)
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
    fun `clearing then retyping the same username reruns remote search`() = runTest(dispatcher.scheduler) {
        var searches = 0
        val model = createModel(friend("cachedfriend", "Cached Friend")) {
            searches++
            SocialResult.Success(profile(it, "Remote User"))
        }
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        model.setQuery("alice")
        advanceTimeBy(500)
        runCurrent()

        model.setQuery("")
        model.setQuery("alice")
        advanceTimeBy(500)
        runCurrent()

        assertEquals(2, searches)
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

    @Test
    fun `authenticated app check failure never presents signed out access`() = runTest(dispatcher.scheduler) {
        val model = createModel(
            localFriend = friend("cachedfriend", "Cached Friend"),
            accountRepository = FakeAccountRepository(
                initial = AccountSessionState.Failed(AccountSessionFailureReason.AppAttestation),
            ),
            remote = { SocialResult.Success(null) },
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()

        val access = model.state.value.access
        assertTrue(access is FriendsAccess.Unavailable)
        assertEquals(
            AccountSessionFailureReason.AppAttestation,
            (access as FriendsAccess.Unavailable).reason,
        )
        collection.cancel()
    }

    @Test
    fun `sign out and account switch clear owner scoped search presentation`() = runTest(dispatcher.scheduler) {
        val accountRepository = FakeAccountRepository()
        val model = createModel(
            localFriend = friend("cachedfriend", "Cached Friend"),
            accountRepository = accountRepository,
            remote = { SocialResult.Success(profile(it, "Remote User")) },
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        model.setQuery("alice")
        advanceTimeBy(500)
        runCurrent()
        assertEquals("alice", model.state.value.query)
        assertEquals("alice", model.state.value.remoteResult?.username?.value)

        accountRepository.signOut()
        runCurrent()
        assertEquals("", model.state.value.query)
        assertEquals(null, model.state.value.remoteResult)
        assertTrue(model.state.value.access is FriendsAccess.SignedOut)

        accountRepository.switchTo("other-owner")
        runCurrent()
        assertEquals("", model.state.value.query)
        assertEquals(null, model.state.value.remoteResult)
        collection.cancel()
    }

    @Test
    fun `incoming exact result can be accepted with authorized request id`() = runTest(dispatcher.scheduler) {
        val requestId = FriendRequestId("request-one")
        var accepted: FriendRequestId? = null
        val incoming = profile("alice", "Alice").copy(
            relationshipState = RelationshipState.INCOMING_PENDING,
            pendingRequestId = requestId,
        )
        val model = createModel(
            localFriend = friend("cachedfriend", "Cached Friend"),
            accept = {
                accepted = it
                SocialResult.Success(Unit)
            },
            remote = { SocialResult.Success(incoming) },
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        model.setQuery("alice")
        advanceTimeBy(500)
        runCurrent()

        model.acceptRemote(requireNotNull(model.state.value.remoteResult))
        runCurrent()

        assertEquals(requestId, accepted)
        assertEquals(RelationshipState.FRIEND, model.state.value.remoteResult?.relationshipState)
        assertEquals(null, model.state.value.remoteResult?.pendingRequestId)
        collection.cancel()
    }

    @Test
    fun `sent request re-resolves authorized id so cancel is immediately available`() = runTest(dispatcher.scheduler) {
        val requestId = FriendRequestId("request-outgoing")
        var searches = 0
        val initial = profile("alice", "Alice")
        val model = createModel(
            localFriend = friend("cachedfriend", "Cached Friend"),
            remote = {
                searches++
                SocialResult.Success(
                    if (searches == 1) initial else initial.copy(
                        relationshipState = RelationshipState.OUTGOING_PENDING,
                        pendingRequestId = requestId,
                    ),
                )
            },
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        model.setQuery("alice")
        advanceTimeBy(500)
        runCurrent()

        model.sendRequest(requireNotNull(model.state.value.remoteResult))
        runCurrent()

        assertEquals(RelationshipState.OUTGOING_PENDING, model.state.value.remoteResult?.relationshipState)
        assertEquals(requestId, model.state.value.remoteResult?.pendingRequestId)
        collection.cancel()
    }

    @Test
    fun `invalid invitation clears the pending token`() = runTest(dispatcher.scheduler) {
        val pending = FakePendingInviteRepository()
        val model = invitationModel(
            pending = pending,
            resolve = SocialResult.Failure(SocialFailure.InviteUnavailable),
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()

        assertEquals(InvitationUiState.Unavailable(SocialFailure.InviteUnavailable), model.state.value)
        assertEquals(null, pending.token)
        collection.cancel()
    }

    @Test
    fun `accepted invitation clears the pending token and completes`() = runTest(dispatcher.scheduler) {
        val pending = FakePendingInviteRepository()
        val model = invitationModel(
            pending = pending,
            resolve = SocialResult.Success(
                ResolvedFriendInvite(
                    inviter = profile("inviter", "Inviter"),
                    expiresAtEpochMillis = Long.MAX_VALUE,
                ),
            ),
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()
        assertTrue(model.state.value is InvitationUiState.Ready)

        model.accept()
        runCurrent()

        assertSame(InvitationUiState.Completed, model.state.value)
        assertEquals(null, pending.token)
        collection.cancel()
    }

    @Test
    fun `already connected invitation is consumed before showing complete`() = runTest(dispatcher.scheduler) {
        val pending = FakePendingInviteRepository()
        var acceptCalls = 0
        val model = FriendInvitationViewModel(
            accountRepository = FakeAccountRepository(),
            pending = pending,
            resolveInvite = object : ResolveFriendInviteUseCase {
                override suspend fun invoke(token: InviteToken) = SocialResult.Success(
                    ResolvedFriendInvite(
                        inviter = profile("inviter", "Inviter").copy(
                            relationshipState = RelationshipState.FRIEND,
                        ),
                        expiresAtEpochMillis = Long.MAX_VALUE,
                    ),
                )
            },
            acceptInvite = object : AcceptFriendInviteUseCase {
                override suspend fun invoke(token: InviteToken): SocialResult<Unit> {
                    acceptCalls++
                    return SocialResult.Success(Unit)
                }
            },
            declineInvite = object : DeclineFriendInviteUseCase {
                override suspend fun invoke(token: InviteToken) = SocialResult.Success(Unit)
            },
            analytics = SocialAnalytics { },
        )
        val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.state.collect {} }
        runCurrent()

        assertEquals(1, acceptCalls)
        assertSame(InvitationUiState.Completed, model.state.value)
        assertEquals(null, pending.token)
        collection.cancel()
    }

    @Test
    fun `invite share keeps its in-memory link after sharing and copying`() = runTest(dispatcher.scheduler) {
        val events = mutableListOf<SocialAnalyticsEvent>()
        val invite = FriendInvite(
            token = requireNotNull(InviteToken.parse("b".repeat(43))),
            inviteUrl = "https://setry-worker.danyaplaksyvy.workers.dev/i/${"b".repeat(43)}",
            expiresAtEpochMillis = Long.MAX_VALUE,
        )
        val model = FriendInviteShareViewModel(
            createInvite = object : CreateFriendInviteUseCase {
                override suspend fun invoke() = SocialResult.Success(invite)
            },
            analytics = SocialAnalytics(events::add),
        )
        runCurrent()

        assertEquals(FriendInviteShareUiState.Ready(invite), model.state.value)
        model.shared()
        model.copied()

        assertEquals(FriendInviteShareUiState.Ready(invite, copied = true), model.state.value)
        assertEquals(
            listOf(SocialAnalyticsEventName.INVITE_CREATED, SocialAnalyticsEventName.INVITE_SHARED),
            events.map { it.name },
        )
    }

    @Test
    fun `unrecoverable idempotent replay can explicitly create a fresh link`() = runTest(dispatcher.scheduler) {
        val invite = FriendInvite(
            token = requireNotNull(InviteToken.parse("c".repeat(43))),
            inviteUrl = "https://setry-worker.danyaplaksyvy.workers.dev/i/${"c".repeat(43)}",
            expiresAtEpochMillis = Long.MAX_VALUE,
        )
        var calls = 0
        val model = FriendInviteShareViewModel(
            createInvite = object : CreateFriendInviteUseCase {
                override suspend fun invoke(): SocialResult<FriendInvite> = if (calls++ == 0) {
                    SocialResult.Failure(SocialFailure.InviteLinkAlreadyCreated)
                } else {
                    SocialResult.Success(invite)
                }
            },
            analytics = SocialAnalytics { },
        )
        runCurrent()
        assertSame(FriendInviteShareUiState.LinkUnavailableAfterReplay, model.state.value)

        model.createLink()
        runCurrent()

        assertEquals(FriendInviteShareUiState.Ready(invite), model.state.value)
    }

    @Test
    fun `invalid invite presentation is distinct from retryable failure`() = runTest(dispatcher.scheduler) {
        val model = FriendInviteShareViewModel(
            createInvite = object : CreateFriendInviteUseCase {
                override suspend fun invoke() = SocialResult.Failure(SocialFailure.InviteUnavailable)
            },
            analytics = SocialAnalytics { },
        )
        runCurrent()

        assertSame(FriendInviteShareUiState.ExpiredOrInvalid, model.state.value)
    }

    private fun invitationModel(
        pending: FakePendingInviteRepository,
        resolve: SocialResult<ResolvedFriendInvite>,
    ) = FriendInvitationViewModel(
        accountRepository = FakeAccountRepository(),
        pending = pending,
        resolveInvite = object : ResolveFriendInviteUseCase {
            override suspend fun invoke(token: InviteToken) = resolve
        },
        acceptInvite = object : AcceptFriendInviteUseCase {
            override suspend fun invoke(token: InviteToken) = SocialResult.Success(Unit)
        },
        declineInvite = object : DeclineFriendInviteUseCase {
            override suspend fun invoke(token: InviteToken) = SocialResult.Success(Unit)
        },
        analytics = SocialAnalytics { },
    )

    private fun createModel(
        localFriend: Friend,
        accountRepository: AccountRepository = FakeAccountRepository(),
        send: suspend (UserId) -> SocialResult<Unit> = { SocialResult.Success(Unit) },
        accept: suspend (FriendRequestId) -> SocialResult<Unit> = { SocialResult.Success(Unit) },
        refresh: suspend () -> SocialResult<SocialRefresh> = { SocialResult.Success(SocialRefresh()) },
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
            override suspend fun invoke(ownerUserId: UserId) = refresh()
        },
        sendRequest = object : SendFriendRequestUseCase {
            override suspend fun invoke(userId: UserId) = send(userId)
        },
        acceptRequest = object : AcceptFriendRequestUseCase {
            override suspend fun invoke(requestId: FriendRequestId) = accept(requestId)
        },
        declineRequest = object : DeclineFriendRequestUseCase {
            override suspend fun invoke(requestId: FriendRequestId) = SocialResult.Success(Unit)
        },
        cancelRequest = object : CancelFriendRequestUseCase {
            override suspend fun invoke(requestId: FriendRequestId) = SocialResult.Success(Unit)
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

private class FakePendingInviteRepository : PendingFriendInviteRepository {
    var token: InviteToken? = requireNotNull(InviteToken.parse("a".repeat(43)))

    override suspend fun get(): InviteToken? = token
    override suspend fun save(token: InviteToken) { this.token = token }
    override suspend fun clear() { token = null }
    override suspend fun wasInstallReferrerChecked() = false
    override suspend fun markInstallReferrerChecked() = Unit
}

private class FakeAccountRepository(
    offline: Boolean = false,
    initial: AccountSessionState? = null,
) : AccountRepository {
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
        initial ?: if (offline) AccountSessionState.Offline(account) else AccountSessionState.Ready(account),
    )

    override fun observeSession(): Flow<AccountSessionState> = session
    override suspend fun resolve(forceRefresh: Boolean): AccountSessionState = session.value
    override suspend fun activate(command: com.dps.setry.domain.account.api.ActivateAccountCommand) = session.value
    override suspend fun requestDeletion() = session.value
    override suspend fun cancelDeletion() = session.value
    override suspend fun lock() = Unit

    fun signOut() {
        session.value = AccountSessionState.SignedOut
    }

    fun switchTo(id: String) {
        val nextId = AccountId(id)
        session.value = AccountSessionState.Ready(
            account.copy(
                id = nextId,
                profile = requireNotNull(account.profile).copy(ownerAccountId = nextId),
            ),
        )
    }
}
