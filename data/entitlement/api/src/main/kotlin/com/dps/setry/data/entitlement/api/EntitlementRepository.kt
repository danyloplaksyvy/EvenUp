package com.dps.setry.data.entitlement.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.entitlement.api.EntitlementResult
import com.dps.setry.domain.entitlement.api.Entitlements
import kotlinx.coroutines.flow.Flow

/** PRO status and the free Describe it allowance, from the Worker (Redesign v2 Phase 7). */
interface EntitlementRepository {
    /** The last loaded entitlements for [owner], or null before the first refresh. Display only. */
    fun observe(owner: UserId): Flow<Entitlements?>

    suspend fun refresh(owner: UserId): EntitlementResult<Entitlements>

    /** Drops cached entitlements, for sign-out and account switches. */
    fun clear()
}
