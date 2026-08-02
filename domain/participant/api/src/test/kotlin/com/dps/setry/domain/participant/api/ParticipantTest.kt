package com.dps.setry.domain.participant.api

import com.dps.setry.core.model.UserId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class ParticipantTest {
    @Test
    fun `participant preserves creation order`() {
        val participant = Participant(
            id = ParticipantId("participant-1"),
            displayNameSnapshot = "Anna",
            creationOrder = 2,
        )

        assertEquals(2, participant.creationOrder)
        assertEquals("Anna", participant.name)
        assertFalse(participant.isSavedLocalName)
    }

    @Test
    fun `friend requires linked identity and preserves display name snapshot`() {
        val participant = Participant(
            id = ParticipantId("friend-1"),
            displayNameSnapshot = "Dana at save time",
            creationOrder = 1,
            linkedUserId = UserId("11111111-1111-4111-8111-111111111111"),
            source = ParticipantSource.FRIEND,
        )

        assertEquals("Dana at save time", participant.name)
        assertEquals(ParticipantSource.FRIEND, participant.source)
    }

    @Test
    fun `guest cannot retain linked identity`() {
        assertThrows(IllegalArgumentException::class.java) {
            Participant(
                id = ParticipantId("guest-1"),
                displayNameSnapshot = "Guest",
                creationOrder = 1,
                linkedUserId = UserId("11111111-1111-4111-8111-111111111111"),
                source = ParticipantSource.REGISTERED_GUEST,
            )
        }
    }
}
