package com.dps.setry.domain.social.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.data.social.api.UserDiscoveryRepository
import com.dps.setry.domain.account.api.Username
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.social.api.Friend
import com.dps.setry.domain.social.api.PublicUserProfile
import com.dps.setry.domain.social.api.RelationshipState
import com.dps.setry.domain.social.api.SelectFriendForExpenseCommand
import com.dps.setry.domain.social.api.SocialFailure
import com.dps.setry.domain.social.api.SocialResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialUseCasesTest {
    @Test
    fun `exact username search normalizes with account username rules`() = runBlocking {
        val repository = RecordingDiscoveryRepository()
        val useCase = DefaultSearchUserByUsernameUseCase(repository)

        val result = useCase("  Dana_User  ")

        assertTrue(result is SocialResult.Success)
        assertEquals("dana_user", repository.lastUsername?.value)
    }

    @Test
    fun `invalid username is rejected before repository call`() = runBlocking {
        val repository = RecordingDiscoveryRepository()
        val result = DefaultSearchUserByUsernameUseCase(repository)("not valid!")

        assertEquals(SocialResult.Failure(SocialFailure.InvalidInput), result)
        assertNull(repository.lastUsername)
    }

    @Test
    fun `friend expense selection snapshots display name and linked identity`() {
        val friend = Friend(
            profile = PublicUserProfile(
                userId = UserId("22222222-2222-4222-8222-222222222222"),
                username = requireNotNull(Username.parse("dana_user")),
                displayName = "Dana",
                avatarUrl = null,
                relationshipState = RelationshipState.FRIEND,
            ),
            friendshipCreatedAtEpochMillis = 1L,
            lastUsedAtEpochMillis = null,
        )

        val participant = DefaultSelectFriendForExpenseUseCase()(
            SelectFriendForExpenseCommand(ParticipantId("local-ref"), friend, creationOrder = 3),
        )

        assertEquals("Dana", participant.displayNameSnapshot)
        assertEquals(friend.profile.userId, participant.linkedUserId)
        assertEquals(ParticipantSource.FRIEND, participant.source)
        assertEquals(3, participant.creationOrder)
    }

    @Test
    fun `friend conversion preserves local identity and snapshot while removing linked identity`() {
        val friendParticipant = Participant(
            id = ParticipantId("local-ref"),
            displayNameSnapshot = "Dana",
            creationOrder = 2,
            linkedUserId = UserId("22222222-2222-4222-8222-222222222222"),
            source = ParticipantSource.FRIEND,
        )

        val converted = DefaultConvertLinkedParticipantsToGuestsUseCase()(
            participants = listOf(friendParticipant),
            participantIds = setOf(friendParticipant.id),
        ).single()

        assertEquals(friendParticipant.id, converted.id)
        assertEquals(friendParticipant.displayNameSnapshot, converted.displayNameSnapshot)
        assertEquals(friendParticipant.creationOrder, converted.creationOrder)
        assertNull(converted.linkedUserId)
        assertEquals(ParticipantSource.REGISTERED_GUEST, converted.source)
    }

    private class RecordingDiscoveryRepository : UserDiscoveryRepository {
        var lastUsername: Username? = null

        override suspend fun searchExactUsername(username: Username): SocialResult<PublicUserProfile?> {
            lastUsername = username
            return SocialResult.Success(null)
        }
    }
}
