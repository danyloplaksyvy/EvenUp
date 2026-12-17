package com.dps.setry.data.account.api

import com.dps.setry.domain.account.api.PendingAuthAction
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.account.api.Profile
import com.dps.setry.domain.account.api.ProfileVersion
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    fun observeSession(): Flow<AccountSessionState>
    suspend fun resolve(forceRefresh: Boolean = false): AccountSessionState
    suspend fun activate(command: ActivateAccountCommand): AccountSessionState
    suspend fun requestDeletion(): AccountSessionState
    suspend fun cancelDeletion(): AccountSessionState
    suspend fun lock()
}

interface ProfileRepository {
    fun observeProfile(): Flow<Profile?>
    suspend fun updateProfile(displayName: String, username: String, expectedVersion: ProfileVersion): Profile
    suspend fun importGooglePhoto(): Profile
    suspend fun removePhoto(): Profile
    /** Saves the picked character (for example "CLOVER"), or null to go back to the derived one. */
    suspend fun updateCharacter(characterKey: String?): Profile
    suspend fun isUsernameAvailable(username: String): Boolean
    suspend fun loadAvatar(): ByteArray?
}

interface LegalAcceptanceRepository {
    val termsUrl: String
    val privacyUrl: String
    val termsVersion: String
    val privacyVersion: String
}

class AccountDataException(
    val reason: AccountDataFailureReason,
    message: String? = null,
) : RuntimeException(message)

enum class AccountDataFailureReason {
    AuthenticationRequired, ActivationRequired, DeletionPending, VersionConflict,
    UsernameUnavailable, RecentAuthenticationRequired, RateLimited, Connection,
    DependencyUnavailable, InvalidResponse, Unknown,
}

interface PendingAuthActionRepository {
    fun observe(): Flow<PendingAuthAction?>
    suspend fun get(): PendingAuthAction?
    suspend fun replace(action: PendingAuthAction)
    suspend fun claim(actionId: String): PendingAuthAction?
    suspend fun retry(actionId: String): PendingAuthAction?
    suspend fun update(action: PendingAuthAction)
    suspend fun clear()
}

/** Whether this install has been through the first run (onboarding). Kept on the device. */
interface FirstRunRepository {
    suspend fun isSeen(): Boolean
    suspend fun markSeen()
}
