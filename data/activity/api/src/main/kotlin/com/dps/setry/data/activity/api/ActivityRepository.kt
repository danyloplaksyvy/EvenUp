package com.dps.setry.data.activity.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.activity.api.ActivityFeed
import com.dps.setry.domain.activity.api.ActivityResult
import kotlinx.coroutines.flow.Flow

interface ActivityRepository {
    fun observeFeed(ownerUserId: UserId): Flow<ActivityFeed>
    fun observeUnreadCount(ownerUserId: UserId): Flow<Int>
    suspend fun refresh(ownerUserId: UserId): ActivityResult<Unit>
    suspend fun loadNextPage(ownerUserId: UserId): ActivityResult<Unit>
    suspend fun markSeen(ownerUserId: UserId): ActivityResult<Unit>
}

interface ActivityCacheLifecycle {
    suspend fun replaceActiveAccount(accountId: String)
    suspend fun lock()
    suspend fun clearAccount(accountId: String)
}
