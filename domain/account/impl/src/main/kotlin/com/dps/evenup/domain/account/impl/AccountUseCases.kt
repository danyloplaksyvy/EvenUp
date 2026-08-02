package com.dps.evenup.domain.account.impl

import com.dps.evenup.data.account.api.PendingAuthActionRepository
import com.dps.evenup.data.account.api.AccountRepository
import com.dps.evenup.data.account.api.ProfileRepository
import com.dps.evenup.domain.account.api.AccountSessionState
import com.dps.evenup.domain.account.api.ActivateAccountCommand
import com.dps.evenup.domain.account.api.ActivateAccountUseCase
import com.dps.evenup.domain.account.api.CancelAccountDeletionUseCase
import com.dps.evenup.domain.account.api.IdentitySession
import com.dps.evenup.domain.account.api.PendingActionState
import com.dps.evenup.domain.account.api.PendingAuthAction
import com.dps.evenup.domain.account.api.ProtectedActionDecision
import com.dps.evenup.domain.account.api.RequireAuthenticationUseCase
import com.dps.evenup.domain.account.api.RequireRegisteredAccountUseCase
import com.dps.evenup.domain.account.api.RegisteredAccountDecision
import com.dps.evenup.domain.account.api.RequestAccountDeletionUseCase
import com.dps.evenup.domain.account.api.ResolveAccountSessionUseCase
import com.dps.evenup.domain.account.api.ResumePendingAuthActionUseCase
import com.dps.evenup.domain.account.api.SignOutUseCase
import com.dps.evenup.domain.account.api.UpdateProfileCommand
import com.dps.evenup.domain.account.api.UpdateProfileUseCase
import com.dps.evenup.domain.account.api.ImportGooglePhotoUseCase
import com.dps.evenup.domain.account.api.Profile
import com.dps.evenup.domain.account.api.Username

class DefaultResolveAccountSessionUseCase(
    private val repository: AccountRepository,
) : ResolveAccountSessionUseCase {
    override suspend fun resolve(forceRefresh: Boolean): AccountSessionState =
        repository.resolve(forceRefresh)
}

class DefaultActivateAccountUseCase(
    private val repository: AccountRepository,
) : ActivateAccountUseCase {
    override suspend fun activate(command: ActivateAccountCommand): AccountSessionState {
        require(command.acceptedTerms) { "Terms and Privacy must be accepted." }
        validateDisplayName(command.displayName)
        requireNotNull(Username.parse(command.username)) { "Username is invalid." }
        return repository.activate(command)
    }
}

class DefaultRequireRegisteredAccountUseCase(
    private val identitySession: IdentitySession,
    private val repository: AccountRepository,
) : RequireRegisteredAccountUseCase {
    override suspend fun require(): RegisteredAccountDecision {
        if (!identitySession.hasIdentity()) return RegisteredAccountDecision.AuthenticationRequired
        return when (val state = repository.resolve()) {
            is AccountSessionState.Ready -> RegisteredAccountDecision.Allowed(state.account)
            AccountSessionState.ActivationRequired, AccountSessionState.GoogleOnly ->
                RegisteredAccountDecision.ActivationRequired
            else -> RegisteredAccountDecision.Unavailable
        }
    }
}

class DefaultUpdateProfileUseCase(
    private val repository: ProfileRepository,
) : UpdateProfileUseCase {
    override suspend fun update(command: UpdateProfileCommand): Profile {
        validateDisplayName(command.displayName)
        val username = requireNotNull(Username.parse(command.username)) { "Username is invalid." }
        return repository.updateProfile(command.displayName.trim(), username.value, command.expectedVersion)
    }
}

class DefaultImportGooglePhotoUseCase(
    private val repository: ProfileRepository,
) : ImportGooglePhotoUseCase {
    override suspend fun import(): Profile = repository.importGooglePhoto()
    override suspend fun remove(): Profile = repository.removePhoto()
}

class DefaultRequestAccountDeletionUseCase(
    private val repository: AccountRepository,
) : RequestAccountDeletionUseCase {
    override suspend fun request(): AccountSessionState = repository.requestDeletion()
}

class DefaultCancelAccountDeletionUseCase(
    private val repository: AccountRepository,
) : CancelAccountDeletionUseCase {
    override suspend fun cancel(): AccountSessionState = repository.cancelDeletion()
}

class DefaultRequireAuthenticationUseCase(
    private val identitySession: IdentitySession,
    private val pendingActions: PendingAuthActionRepository,
) : RequireAuthenticationUseCase {
    override suspend fun require(action: PendingAuthAction): ProtectedActionDecision {
        if (identitySession.hasIdentity()) return ProtectedActionDecision.Allowed
        pendingActions.replace(action)
        return ProtectedActionDecision.AuthenticationRequired(action)
    }
}

class DefaultResumePendingAuthActionUseCase(
    private val repository: PendingAuthActionRepository,
) : ResumePendingAuthActionUseCase {
    override suspend fun claim(actionId: String): PendingAuthAction? = repository.claim(actionId)

    override suspend fun retry(actionId: String): PendingAuthAction? = repository.retry(actionId)

    override suspend fun complete(actionId: String) {
        val current = repository.get() ?: return
        if (current.id == actionId) {
            repository.update(current.copy(state = PendingActionState.Consumed))
            repository.clear()
        }
    }

    override suspend fun markRetryRequired(actionId: String) {
        val current = repository.get() ?: return
        if (current.id == actionId) {
            repository.update(current.copy(state = PendingActionState.RetryRequired))
        }
    }
}

class DefaultSignOutUseCase(
    private val identitySession: IdentitySession,
    private val pendingActions: PendingAuthActionRepository,
    private val accountRepository: AccountRepository? = null,
) : SignOutUseCase {
    override suspend fun signOut() {
        pendingActions.clear()
        accountRepository?.lock()
        identitySession.signOut()
    }
}

private fun validateDisplayName(value: String) {
    val cleaned = value.trim()
    require(cleaned.isNotEmpty() && cleaned.length <= 80) { "Display name is invalid." }
    require(cleaned.none { it.code < 32 || it.code == 127 }) { "Display name is invalid." }
}
