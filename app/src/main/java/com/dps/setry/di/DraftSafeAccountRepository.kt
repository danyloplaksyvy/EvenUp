package com.dps.setry.di

import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.expense.api.ExpenseDraftRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.social.api.ConvertLinkedParticipantsToGuestsUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DraftSafeAccountRepository(
    private val delegate: AccountRepository,
    private val draftRepository: ExpenseDraftRepository,
    private val convertLinkedParticipants: ConvertLinkedParticipantsToGuestsUseCase,
) : AccountRepository {
    private val ownerMutex = Mutex()
    private var ownerInitialized = false
    private var lastOwnerId: String? = null

    override fun observeSession(): Flow<AccountSessionState> = flow {
        delegate.observeSession().collect { state ->
            reconcileDraftBeforeOwnerExposure(state)
            emit(state)
        }
    }

    override suspend fun resolve(forceRefresh: Boolean): AccountSessionState =
        delegate.resolve(forceRefresh).also { reconcileDraftBeforeOwnerExposure(it) }

    override suspend fun activate(command: ActivateAccountCommand): AccountSessionState =
        delegate.activate(command).also { reconcileDraftBeforeOwnerExposure(it) }

    override suspend fun requestDeletion(): AccountSessionState =
        delegate.requestDeletion().also { reconcileDraftBeforeOwnerExposure(it) }

    override suspend fun cancelDeletion(): AccountSessionState =
        delegate.cancelDeletion().also { reconcileDraftBeforeOwnerExposure(it) }

    override suspend fun lock() {
        reconcileDraftBeforeOwnerExposure(AccountSessionState.SignedOut)
        delegate.lock()
    }

    private suspend fun reconcileDraftBeforeOwnerExposure(state: AccountSessionState) {
        val nextOwnerId = state.ownerId()
        ownerMutex.withLock {
            if (!ownerInitialized) {
                ownerInitialized = true
                lastOwnerId = nextOwnerId
                return
            }
            if (lastOwnerId == nextOwnerId) return
            if (lastOwnerId != null) convertOpenDraftToGuestSnapshots()
            lastOwnerId = nextOwnerId
        }
    }

    private suspend fun convertOpenDraftToGuestSnapshots() {
        val draft = draftRepository.getDraft() ?: return
        val linkedParticipantIds = draft.participants
            .filter { it.linkedUserId != null }
            .mapTo(mutableSetOf()) { it.id }
        if (linkedParticipantIds.isEmpty()) return
        draftRepository.saveDraft(
            draft.copy(
                participants = convertLinkedParticipants(
                    draft.participants,
                    linkedParticipantIds,
                ),
            ),
        )
    }
}

private fun AccountSessionState.ownerId(): String? = when (this) {
    is AccountSessionState.Ready -> account.id.value
    is AccountSessionState.Offline -> account.id.value
    else -> null
}
