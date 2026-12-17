package com.dps.setry.feature.expenseflow.impl.choosepeople

sealed interface ChoosePeopleUiEvent {
    data class ParticipantNameInputChanged(val value: String) : ChoosePeopleUiEvent
    data object AddParticipantClick : ChoosePeopleUiEvent
    data class AddSavedParticipantClick(val name: String) : ChoosePeopleUiEvent
    data class DeleteSavedParticipantClick(val name: String) : ChoosePeopleUiEvent
    data class AddSelfClick(val userId: String) : ChoosePeopleUiEvent
    data class AddFriendClick(val userId: String) : ChoosePeopleUiEvent
    data class AddRegisteredGuestClick(val userId: String) : ChoosePeopleUiEvent
    data class SendGuestFriendRequestClick(val userId: String) : ChoosePeopleUiEvent
    data class RemoveParticipantClick(val participantId: String) : ChoosePeopleUiEvent
    data class PayerSelected(val participantId: String) : ChoosePeopleUiEvent
    data object ClearSocialMessage : ChoosePeopleUiEvent
    data object ContinueClick : ChoosePeopleUiEvent
    data object BackClick : ChoosePeopleUiEvent
}
