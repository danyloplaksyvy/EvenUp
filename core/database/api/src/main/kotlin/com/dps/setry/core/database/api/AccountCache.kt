package com.dps.setry.core.database.api

import kotlinx.coroutines.flow.Flow

data class CachedProfileRecord(
    val ownerAccountId: String,
    val username: String,
    val displayName: String,
    val avatarState: String,
    val avatarAvailable: Boolean,
    val avatarRevision: Long,
    val googleAvatarSyncEnabled: Boolean = true,
    val avatarSource: String = "NONE",
    val version: Long,
    val updatedAt: String,
    val characterKey: String? = null,
)

interface AccountProfileCache {
    fun observe(ownerAccountId: String): Flow<CachedProfileRecord?>

    suspend fun read(ownerAccountId: String): CachedProfileRecord?

    suspend fun write(profile: CachedProfileRecord)
}

interface AccountScopedCacheManager {
    suspend fun replaceActiveAccount(accountId: String)

    suspend fun lock()

    suspend fun activeAccountId(): String?

    suspend fun lastAccountId(): String?

    suspend fun clearAccount(accountId: String)
}
