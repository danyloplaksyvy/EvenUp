package com.dps.evenup.data.account.impl

import com.dps.evenup.core.auth.api.AuthSessionManager
import com.dps.evenup.core.database.api.AccountProfileCache
import com.dps.evenup.core.database.api.AccountScopedCacheManager
import com.dps.evenup.core.database.api.CachedProfileRecord
import com.dps.evenup.core.network.api.AuthenticatedWorkerApiClient
import com.dps.evenup.core.network.api.WorkerApiResult
import com.dps.evenup.core.network.api.WorkerBinaryResult
import com.dps.evenup.core.network.api.WorkerNetworkError
import com.dps.evenup.data.account.api.AccountDataException
import com.dps.evenup.data.account.api.AccountDataFailureReason
import com.dps.evenup.data.account.api.AccountRepository
import com.dps.evenup.data.account.api.LegalAcceptanceRepository
import com.dps.evenup.data.account.api.ProfileRepository
import com.dps.evenup.domain.account.api.Account
import com.dps.evenup.domain.account.api.AccountId
import com.dps.evenup.domain.account.api.AccountSessionState
import com.dps.evenup.domain.account.api.AccountState
import com.dps.evenup.domain.account.api.ActivateAccountCommand
import com.dps.evenup.domain.account.api.AvatarState
import com.dps.evenup.domain.account.api.Profile
import com.dps.evenup.domain.account.api.ProfileAvatar
import com.dps.evenup.domain.account.api.ProfileVersion
import com.dps.evenup.domain.account.api.Username
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WorkerAccountRepository(
    private val client: AuthenticatedWorkerApiClient,
    private val authSessionManager: AuthSessionManager,
    private val profileCache: AccountProfileCache,
    private val cacheManager: AccountScopedCacheManager,
    private val legal: LegalAcceptanceRepository,
    private val enabled: Boolean,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : AccountRepository, ProfileRepository {
    private val mutableSession = MutableStateFlow<AccountSessionState>(AccountSessionState.Resolving)

    override fun observeSession(): Flow<AccountSessionState> = mutableSession

    override fun observeProfile(): Flow<Profile?> = mutableSession.map { state ->
        (state as? AccountSessionState.Ready)?.account?.profile
            ?: (state as? AccountSessionState.Offline)?.account?.profile
    }

    override suspend fun resolve(forceRefresh: Boolean): AccountSessionState {
        if (authSessionManager.currentIdentity() == null) {
            cacheManager.lock()
            return publish(AccountSessionState.SignedOut)
        }
        if (!enabled) return publish(AccountSessionState.GoogleOnly)
        publish(AccountSessionState.Resolving)
        return when (val result = client.get("/v2/account")) {
            is WorkerApiResult.Success -> parseAccount(result.response.body).also { state ->
                if (state is AccountSessionState.Ready) cache(state.account)
                if (state is AccountSessionState.DeletionPending) cacheManager.lock()
                publish(state)
            }
            is WorkerApiResult.Failure -> recoverOffline(result.error)
        }
    }

    override suspend fun activate(command: ActivateAccountCommand): AccountSessionState {
        ensureEnabledAndSignedIn()
        val body = BootstrapRequest(
            displayName = command.displayName.trim(),
            username = requireNotNull(Username.parse(command.username)).value,
            importGooglePhoto = command.importGooglePhoto,
            legalAcceptance = LegalAcceptanceDto(legal.termsVersion, legal.privacyVersion),
        )
        val result = client.sendJson(
            method = "POST",
            path = "/v2/account/bootstrap",
            body = json.encodeToString(body),
            headers = mapOf("Idempotency-Key" to intentKey()),
        )
        return requireSuccess(result).let(::parseAccount).also { state ->
            if (state is AccountSessionState.Ready) cache(state.account)
            publish(state)
        }
    }

    override suspend fun updateProfile(
        displayName: String,
        username: String,
        expectedVersion: ProfileVersion,
    ): Profile {
        val result = client.sendJson(
            method = "PATCH",
            path = "/v2/profile",
            body = json.encodeToString(ProfilePatchRequest(displayName.trim(), username)),
            headers = mapOf("If-Match" to expectedVersion.value.toString()),
        )
        val profile = parseProfile(requireSuccess(result), activeAccountId())
        updateReadyProfile(profile)
        profileCache.write(profile.toCache())
        return profile
    }

    override suspend fun importGooglePhoto(): Profile {
        val body = requireSuccess(
            client.sendJson(
                method = "POST",
                path = "/v2/profile/avatar/google-import",
                body = "{}",
                headers = mapOf("Idempotency-Key" to intentKey()),
            ),
        )
        return parseProfile(body, activeAccountId()).also { profile ->
            updateReadyProfile(profile)
            profileCache.write(profile.toCache())
        }
    }

    override suspend fun removePhoto(): Profile {
        val body = requireSuccess(client.sendJson("DELETE", "/v2/profile/avatar"))
        return parseProfile(body, activeAccountId()).also { profile ->
            updateReadyProfile(profile)
            profileCache.write(profile.toCache())
        }
    }

    override suspend fun isUsernameAvailable(username: String): Boolean {
        val normalized = Username.parse(username)?.value ?: return false
        val body = requireSuccess(client.get("/v2/usernames/$normalized/availability"))
        return json.decodeFromString<UsernameAvailabilityDto>(body).available
    }

    override suspend fun loadAvatar(): ByteArray? = when (val result = client.getBinary("/v2/profile/avatar")) {
        is WorkerBinaryResult.Success -> result.response.body.takeIf { it.isNotEmpty() }
        is WorkerBinaryResult.Failure -> null
    }

    override suspend fun requestDeletion(): AccountSessionState {
        val accountId = activeAccountId()
        val body = requireSuccess(
            client.sendJson(
                method = "DELETE",
                path = "/v2/account",
                body = """{"confirmation":"DELETE"}""",
                headers = mapOf("Idempotency-Key" to intentKey()),
            ),
        )
        val dto = json.decodeFromString<DeletionDto>(body)
        cacheManager.lock()
        return publish(
            AccountSessionState.DeletionPending(
                accountId = AccountId(accountId),
                recoveryEndsAt = dto.recoveryEndsAt,
            ),
        )
    }

    override suspend fun cancelDeletion(): AccountSessionState {
        val state = parseAccount(requireSuccess(client.sendJson("POST", "/v2/account/deletion/cancel", "{}")))
        if (state is AccountSessionState.Ready) cache(state.account)
        return publish(state)
    }

    override suspend fun lock() {
        cacheManager.lock()
        publish(
            if (authSessionManager.currentIdentity() == null) AccountSessionState.SignedOut
            else AccountSessionState.GoogleOnly,
        )
    }

    private suspend fun recoverOffline(error: WorkerNetworkError): AccountSessionState {
        val isConnection = error is WorkerNetworkError.ConnectionFailed || error is WorkerNetworkError.Timeout
        if (isConnection) {
            val activeId = cacheManager.activeAccountId()
            val cached = activeId?.let { profileCache.read(it) }
            if (activeId != null && cached != null) {
                return publish(
                    AccountSessionState.Offline(
                        Account(AccountId(activeId), AccountState.Active, cached.toDomain()),
                    ),
                )
            }
        }
        return publish(AccountSessionState.Failed(retryable = true))
    }

    private fun parseAccount(body: String): AccountSessionState {
        val dto = runCatching { json.decodeFromString<AccountDto>(body) }
            .getOrElse { throw AccountDataException(AccountDataFailureReason.InvalidResponse) }
        return when (dto.state) {
            "ACTIVATION_REQUIRED" -> AccountSessionState.ActivationRequired
            "DELETION_PENDING" -> AccountSessionState.DeletionPending(
                accountId = AccountId(requireNotNull(dto.accountId)),
                recoveryEndsAt = dto.recoveryEndsAt,
            )
            "READY" -> {
                val id = AccountId(requireNotNull(dto.accountId))
                AccountSessionState.Ready(
                    Account(id, AccountState.Active, requireNotNull(dto.profile).toDomain(id)),
                )
            }
            else -> throw AccountDataException(AccountDataFailureReason.InvalidResponse)
        }
    }

    private fun parseProfile(body: String, accountId: String): Profile =
        runCatching { json.decodeFromString<ProfileDto>(body).toDomain(AccountId(accountId)) }
            .getOrElse { throw AccountDataException(AccountDataFailureReason.InvalidResponse) }

    private suspend fun cache(account: Account) {
        val profile = account.profile ?: return
        cacheManager.replaceActiveAccount(account.id.value)
        profileCache.write(profile.toCache())
    }

    private fun updateReadyProfile(profile: Profile) {
        val current = mutableSession.value
        if (current is AccountSessionState.Ready) {
            publish(current.copy(account = current.account.copy(profile = profile)))
        }
    }

    private suspend fun activeAccountId(): String = cacheManager.activeAccountId()
        ?: throw AccountDataException(AccountDataFailureReason.ActivationRequired)

    private fun ensureEnabledAndSignedIn() {
        if (!enabled) throw AccountDataException(AccountDataFailureReason.DependencyUnavailable)
        if (authSessionManager.currentIdentity() == null) {
            throw AccountDataException(AccountDataFailureReason.AuthenticationRequired)
        }
    }

    private fun requireSuccess(result: WorkerApiResult): String = when (result) {
        is WorkerApiResult.Success -> result.response.body
        is WorkerApiResult.Failure -> throw result.error.toAccountException()
    }

    private fun publish(state: AccountSessionState): AccountSessionState {
        mutableSession.value = state
        return state
    }

    private fun intentKey(): String = "android-${UUID.randomUUID()}"
}

private fun WorkerNetworkError.toAccountException(): AccountDataException {
    if (this !is WorkerNetworkError.HttpFailure) {
        return AccountDataException(
            if (this is WorkerNetworkError.ConnectionFailed || this is WorkerNetworkError.Timeout) {
                AccountDataFailureReason.Connection
            } else AccountDataFailureReason.Unknown,
        )
    }
    val code = Regex("\"code\"\\s*:\\s*\"([A-Z0-9_]+)\"").find(body)?.groupValues?.get(1)
    val reason = when (code) {
        "AUTH_REQUIRED", "TOKEN_REVOKED" -> AccountDataFailureReason.AuthenticationRequired
        "ACCOUNT_ACTIVATION_REQUIRED" -> AccountDataFailureReason.ActivationRequired
        "ACCOUNT_DELETION_PENDING" -> AccountDataFailureReason.DeletionPending
        "PROFILE_VERSION_CONFLICT" -> AccountDataFailureReason.VersionConflict
        "USERNAME_UNAVAILABLE" -> AccountDataFailureReason.UsernameUnavailable
        "RECENT_AUTHENTICATION_REQUIRED" -> AccountDataFailureReason.RecentAuthenticationRequired
        "RATE_LIMITED" -> AccountDataFailureReason.RateLimited
        "DATABASE_UNAVAILABLE", "AVATAR_STORAGE_UNAVAILABLE", "ACCOUNT_FOUNDATION_DISABLED" ->
            AccountDataFailureReason.DependencyUnavailable
        else -> AccountDataFailureReason.Unknown
    }
    return AccountDataException(reason, code)
}

private fun Profile.toCache(): CachedProfileRecord = CachedProfileRecord(
    ownerAccountId = ownerAccountId.value,
    username = username.value,
    displayName = displayName,
    avatarState = avatar.state.name.uppercase(),
    avatarAvailable = avatar.available,
    avatarRevision = avatar.revision,
    version = version.value,
    updatedAt = updatedAt,
)

private fun CachedProfileRecord.toDomain(): Profile = Profile(
    ownerAccountId = AccountId(ownerAccountId),
    username = requireNotNull(Username.parse(username)),
    displayName = displayName,
    version = ProfileVersion(version),
    avatar = ProfileAvatar(
        state = runCatching { AvatarState.valueOf(avatarState.lowercase().replaceFirstChar(Char::uppercase)) }
            .getOrDefault(AvatarState.None),
        available = avatarAvailable,
        revision = avatarRevision,
    ),
    updatedAt = updatedAt,
)

@Serializable
private data class BootstrapRequest(
    val displayName: String,
    val username: String,
    val importGooglePhoto: Boolean,
    val legalAcceptance: LegalAcceptanceDto,
)

@Serializable
private data class LegalAcceptanceDto(
    val termsVersion: String,
    val privacyVersion: String,
)

@Serializable
private data class ProfilePatchRequest(val displayName: String, val username: String)

@Serializable
private data class AccountDto(
    val state: String,
    val accountId: String? = null,
    val recoveryEndsAt: String? = null,
    val profile: ProfileDto? = null,
)

@Serializable
private data class ProfileDto(
    val username: String,
    val displayName: String,
    val version: Long,
    val avatar: AvatarDto,
    val updatedAt: String,
) {
    fun toDomain(accountId: AccountId): Profile = Profile(
        ownerAccountId = accountId,
        username = requireNotNull(Username.parse(username)),
        displayName = displayName,
        version = ProfileVersion(version),
        avatar = ProfileAvatar(
            state = when (avatar.state) {
                "PENDING" -> AvatarState.Pending
                "READY" -> AvatarState.Ready
                "FAILED" -> AvatarState.Failed
                else -> AvatarState.None
            },
            available = avatar.available,
            revision = avatar.revision,
        ),
        updatedAt = updatedAt,
    )
}

@Serializable
private data class AvatarDto(val state: String, val available: Boolean, val revision: Long)

@Serializable
private data class UsernameAvailabilityDto(val username: String, val available: Boolean)

@Serializable
private data class DeletionDto(
    val state: String,
    val recoveryEndsAt: String? = null,
)
