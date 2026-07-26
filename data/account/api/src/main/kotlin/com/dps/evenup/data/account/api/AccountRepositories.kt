package com.dps.evenup.data.account.api

import com.dps.evenup.domain.account.api.PendingAuthAction
import kotlinx.coroutines.flow.Flow

interface PendingAuthActionRepository {
    fun observe(): Flow<PendingAuthAction?>
    suspend fun get(): PendingAuthAction?
    suspend fun replace(action: PendingAuthAction)
    suspend fun claim(actionId: String): PendingAuthAction?
    suspend fun retry(actionId: String): PendingAuthAction?
    suspend fun update(action: PendingAuthAction)
    suspend fun clear()
}
