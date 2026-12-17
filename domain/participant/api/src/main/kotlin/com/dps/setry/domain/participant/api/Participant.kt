package com.dps.setry.domain.participant.api

import com.dps.setry.core.model.UserId

enum class ParticipantSource {
    SELF,
    FRIEND,
    REGISTERED_GUEST,
    SAVED_LOCAL_NAME,
    MANUAL_GUEST,
    /** Another member of the expense's group who is not the saver's friend (Redesign v2 Phase 4). */
    GROUP_MEMBER,
}

data class Participant(
    val id: ParticipantId,
    val displayNameSnapshot: String,
    val creationOrder: Int,
    val linkedUserId: UserId? = null,
    val source: ParticipantSource = ParticipantSource.MANUAL_GUEST,
) {
    init {
        require(displayNameSnapshot.isNotBlank()) { "Participant display name must not be blank." }
        require(creationOrder >= 0) { "Participant creation order must not be negative." }
        require(linkedUserId != null || source !in linkedSources) {
            "Linked participant sources require a user ID."
        }
        require(linkedUserId == null || source in linkedSources) {
            "Only linked participant sources may contain a user ID."
        }
    }

    val name: String
        get() = displayNameSnapshot

    val isSavedLocalName: Boolean
        get() = source == ParticipantSource.SAVED_LOCAL_NAME

    constructor(
        id: ParticipantId,
        name: String,
        creationOrder: Int,
        isSavedLocalName: Boolean,
    ) : this(
        id = id,
        displayNameSnapshot = name,
        creationOrder = creationOrder,
        source = if (isSavedLocalName) ParticipantSource.SAVED_LOCAL_NAME else ParticipantSource.MANUAL_GUEST,
    )

    private companion object {
        val linkedSources = setOf(
            ParticipantSource.SELF,
            ParticipantSource.FRIEND,
            ParticipantSource.GROUP_MEMBER,
        )
    }
}
