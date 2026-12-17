package com.dps.setry.feature.expenseflow.impl.split

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.data.expense.api.ExpenseRepository
import com.dps.setry.data.expense.api.ExpenseSaveResult
import com.dps.setry.data.expense.api.ExpenseSaveTarget
import com.dps.setry.data.expenseinput.api.AiExpenseSessionRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.expense.api.FinalExpenseValidationError
import com.dps.setry.domain.expense.api.FinalExpenseValidationResult
import com.dps.setry.domain.expense.api.ValidateExpenseBeforeSaveUseCase
import com.dps.setry.domain.participant.api.Participant
import com.dps.setry.domain.participant.api.ParticipantId
import com.dps.setry.domain.participant.api.ParticipantSource
import com.dps.setry.domain.sharing.api.GenerateGuestPasscodeUseCase
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import com.dps.setry.domain.social.api.ObserveFriendsUseCase
import com.dps.setry.feature.expenseflow.impl.group.ExpenseGroupSelection
import kotlinx.coroutines.flow.first

/**
 * Saves the draft Split wrote: validates it, picks the anonymous or signed-in save path,
 * generates the four-letter guest code, and asks to save former friends as guests.
 */
class ExpenseSaver(
    private val draftRepository: ExpenseDraftRepository,
    private val expenseRepository: ExpenseRepository,
    private val validateExpenseBeforeSave: ValidateExpenseBeforeSaveUseCase,
    private val generateGuestPasscode: GenerateGuestPasscodeUseCase,
    private val aiSessionRepository: AiExpenseSessionRepository? = null,
    private val accountRepository: AccountRepository? = null,
    private val observeFriends: ObserveFriendsUseCase? = null,
    private val convertLinkedParticipantsToGuests: ConvertLinkedParticipantsToGuestsUseCase? = null,
    private val groupSelection: ExpenseGroupSelection? = null,
) {
    private var pendingSavedResult: SaveExpenseResult.Saved? = null

    suspend fun saveDraft(): SaveExpenseResult {
        pendingSavedResult?.let { saved ->
            clearExpenseStateAfterSave()
            pendingSavedResult = null
            return saved
        }
        val draft = draftRepository.getDraft() ?: return SaveExpenseResult.MissingDraft
        val saveContext = resolveSaveContext()
        if (saveContext.target == ExpenseSaveTarget.AuthenticatedV2) {
            val eligibleFriendIds = saveContext.ownerUserId?.let { owner ->
                observeFriends?.invoke(owner)?.first()?.mapTo(mutableSetOf()) { it.profile.userId }
            }
            if (eligibleFriendIds != null) {
                val ineligible = draft.participants.filter { participant ->
                    participant.source == ParticipantSource.FRIEND && participant.linkedUserId !in eligibleFriendIds
                }
                if (ineligible.isNotEmpty()) {
                    return SaveExpenseResult.LinkedParticipantsRequireGuestConversion(ineligible)
                }
            }
        }
        return when (val result = validateExpenseBeforeSave.validateAndBuildPayload(draft)) {
            is FinalExpenseValidationResult.Valid -> {
                val guestPasscode = generateGuestPasscode.generate()
                val signedIn = saveContext.target == ExpenseSaveTarget.AuthenticatedV2
                val groupId = if (signedIn) groupSelection?.selectedGroupId else null
                when (val saveResult = expenseRepository.saveFinalizedExpense(
                    result.payload.copy(guestPasscode = guestPasscode, groupId = groupId),
                    saveContext.target,
                )) {
                    is ExpenseSaveResult.Saved -> {
                        // The group (or no group) becomes the default for the next expense.
                        if (signedIn) runCatching { groupSelection?.rememberChoice(groupId) }
                        val saved = SaveExpenseResult.Saved(
                            shareUrl = saveResult.share.shareLink.publicUrl,
                            guestPasscode = guestPasscode,
                            groupId = groupId,
                        )
                        pendingSavedResult = saved
                        clearExpenseStateAfterSave()
                        pendingSavedResult = null
                        saved
                    }
                    is ExpenseSaveResult.InvalidLinkedParticipants -> {
                        val invalid = draft.participants.filter { it.id in saveResult.participantIds }
                        if (invalid.isEmpty()) {
                            SaveExpenseResult.Invalid("Linked participants are no longer eligible for this expense.")
                        } else {
                            SaveExpenseResult.LinkedParticipantsRequireGuestConversion(invalid)
                        }
                    }
                }
            }
            is FinalExpenseValidationResult.Invalid -> SaveExpenseResult.Invalid(result.errors.toValidationMessage())
        }
    }

    suspend fun convertLinkedParticipantsToGuestsAndSave(
        participantIds: Set<ParticipantId>,
    ): SaveExpenseResult {
        val draft = draftRepository.getDraft() ?: return SaveExpenseResult.MissingDraft
        val convertibleIds = draft.participants
            .filter { it.id in participantIds && it.source == ParticipantSource.FRIEND }
            .mapTo(mutableSetOf()) { it.id }
        if (convertibleIds.isEmpty()) {
            return SaveExpenseResult.Invalid("The linked participants could not be converted to guests.")
        }
        val converted = convertLinkedParticipantsToGuests?.invoke(draft.participants, convertibleIds)
            ?: draft.participants.map { participant ->
                if (participant.id in convertibleIds) {
                    participant.copy(linkedUserId = null, source = ParticipantSource.REGISTERED_GUEST)
                } else {
                    participant
                }
            }
        draftRepository.saveDraft(draft.copy(participants = converted))
        return saveDraft()
    }

    private suspend fun resolveSaveContext(): ExpenseSaveContext {
        val session = accountRepository?.resolve(false) ?: return ExpenseSaveContext(ExpenseSaveTarget.AnonymousV1)
        val account = when (session) {
            is AccountSessionState.Ready -> session.account
            is AccountSessionState.Offline -> session.account
            else -> null
        }
        return if (account?.state == AccountState.Active) {
            ExpenseSaveContext(
                target = ExpenseSaveTarget.AuthenticatedV2,
                ownerUserId = UserId(account.id.value),
            )
        } else {
            ExpenseSaveContext(ExpenseSaveTarget.AnonymousV1)
        }
    }

    private suspend fun clearExpenseStateAfterSave() {
        aiSessionRepository?.clearSession()
        draftRepository.clearDraft()
    }

    private fun Set<FinalExpenseValidationError>.toValidationMessage(): String {
        return when {
            FinalExpenseValidationError.InvalidReceipt in this -> "Review the receipt before saving."
            FinalExpenseValidationError.InvalidParticipants in this -> "Review participants and payer before saving."
            FinalExpenseValidationError.InvalidItemAssignments in this -> "Assign every item before saving."
            FinalExpenseValidationError.InvalidFeeAllocations in this -> "Review fee allocations before saving."
            FinalExpenseValidationError.InvalidBaseAllocation in this -> "Review the overall total split before saving."
            FinalExpenseValidationError.ParticipantSharesDoNotEqualReceiptTotal in this -> {
                "Shares do not add up to the receipt total."
            }
            FinalExpenseValidationError.NetBalancesDoNotSumToZero in this -> {
                "Settlement transfers do not match participant balances."
            }
            else -> "This expense is not ready to save."
        }
    }
}

sealed interface SaveExpenseResult {
    data class Saved(
        val shareUrl: String,
        val guestPasscode: String,
        /** The group the expense went into, if any. */
        val groupId: String? = null,
    ) : SaveExpenseResult

    data object MissingDraft : SaveExpenseResult

    data class Invalid(val message: String) : SaveExpenseResult

    data class LinkedParticipantsRequireGuestConversion(
        val participants: List<Participant>,
    ) : SaveExpenseResult
}

private data class ExpenseSaveContext(
    val target: ExpenseSaveTarget,
    val ownerUserId: UserId? = null,
)
