package com.dps.setry.feature.expenseflow.impl.choosepeople

import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.social.api.RelationshipState

data class ChoosePeopleUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val missingDraft: Boolean = false,
    val participantNameInput: String = "",
    val participants: List<ChoosePeopleParticipantUiState> = emptyList(),
    val payerId: String? = null,
    val selfSuggestion: SocialPersonSuggestionUiState? = null,
    val allFriendSuggestions: List<SocialPersonSuggestionUiState> = emptyList(),
    val recentFriendSuggestions: List<SocialPersonSuggestionUiState> = emptyList(),
    val otherFriendSuggestions: List<SocialPersonSuggestionUiState> = emptyList(),
    val remoteSuggestion: SocialPersonSuggestionUiState? = null,
    val isRemoteSearching: Boolean = false,
    val socialOffline: Boolean = false,
    val socialMessage: String? = null,
    val convertedFriendNames: List<String> = emptyList(),
    val savedSuggestions: List<SavedParticipantSuggestionUiState> = emptyList(),
    val fieldErrors: Map<String, String> = emptyMap(),
    val submitError: String? = null,
) {
    val selectedParticipants: List<SelectedParticipantUiState> = participants.map { participant ->
        val isPayer = participant.id == payerId
        SelectedParticipantUiState(
            id = participant.id,
            name = participant.name,
            colorIndex = participant.colorIndex,
            sourceLabel = participant.source.label,
            isPayer = isPayer,
            payerActionLabel = if (isPayer) "Payer" else "Set payer",
            removeContentDescription = "Remove ${participant.name}, ${participant.source.label}",
            setPayerContentDescription = if (isPayer) {
                "${participant.name}, ${participant.source.label}, involved, payer. Double tap to keep ${participant.name} as payer."
            } else {
                "${participant.name}, ${participant.source.label}, involved. Double tap to set ${participant.name} as payer."
            },
        )
    }
    val selectedCountLabel: String = participants.size.takeIf { count -> count > 0 }?.toString().orEmpty()
    val helperText: String = when {
        participants.size < 2 -> "Add at least two people for this expense."
        payerId == null || participants.none { participant -> participant.id == payerId } -> "Choose who paid for this expense."
        else -> "Tap a person to change who paid."
    }
    val shouldShowHelperText: Boolean = participants.size < 2 ||
        payerId == null ||
        participants.none { participant -> participant.id == payerId } ||
        participants.size > 1
    val canContinue: Boolean = !isLoading && !isSaving && participants.size >= 2 &&
        payerId != null && participants.any { participant -> participant.id == payerId }
    val footerPrimaryLabel: String = if (participants.size < 2) "Add person" else "Continue"
    val footerContentDescription: String = when {
        canContinue -> "Continue to assign items"
        participants.size < 2 -> "Add person disabled. Add at least two people for this expense."
        payerId == null || participants.none { participant -> participant.id == payerId } ->
            "Continue disabled. Choose who paid for this expense."
        else -> "Continue disabled."
    }
    val typedAddLabel: String? = participantNameInput.trim().takeIf { name ->
        name.isNotBlank() &&
            participants.none { participant ->
                participant.source == ParticipantSource.MANUAL_GUEST &&
                    participant.name.equals(name, ignoreCase = true)
            } &&
            name.length <= MAX_PARTICIPANT_NAME_LENGTH
    }?.let { name -> "Add guest “$name”" }
}

const val MAX_PARTICIPANT_NAME_LENGTH = 40

data class ChoosePeopleParticipantUiState(
    val id: String,
    val name: String,
    val colorIndex: Int,
    val linkedUserId: String? = null,
    val source: ParticipantSource = ParticipantSource.MANUAL_GUEST,
) {
    val isSavedLocalName: Boolean
        get() = source == ParticipantSource.SAVED_LOCAL_NAME
}

data class SelectedParticipantUiState(
    val id: String,
    val name: String,
    val colorIndex: Int,
    val sourceLabel: String,
    val isPayer: Boolean,
    val payerActionLabel: String,
    val removeContentDescription: String,
    val setPayerContentDescription: String,
)

data class SocialPersonSuggestionUiState(
    val userId: String,
    val name: String,
    val username: String,
    val avatarUrl: String?,
    val relationshipState: RelationshipState,
    val lastUsedAtEpochMillis: Long? = null,
) {
    val isFriend: Boolean
        get() = relationshipState == RelationshipState.FRIEND
}

data class SavedParticipantSuggestionUiState(
    val name: String,
    val colorIndex: Int,
)

internal val ParticipantSource.label: String
    get() = when (this) {
        ParticipantSource.SELF -> "You"
        ParticipantSource.FRIEND -> "Friend"
        ParticipantSource.REGISTERED_GUEST -> "Registered guest"
        ParticipantSource.SAVED_LOCAL_NAME -> "Saved name"
        ParticipantSource.MANUAL_GUEST -> "Guest"
        ParticipantSource.GROUP_MEMBER -> "Group member"
    }
