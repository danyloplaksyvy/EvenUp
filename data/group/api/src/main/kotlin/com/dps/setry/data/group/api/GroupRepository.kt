package com.dps.setry.data.group.api

import com.dps.setry.core.model.UserId
import com.dps.setry.domain.group.api.CreateGroupCommand
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupResult
import com.dps.setry.domain.group.api.GroupsOverview
import kotlinx.coroutines.flow.Flow

/** The user's groups (Redesign v2 Phase 4). */
interface GroupRepository {
    /** The last loaded list for [owner], or null before the first refresh. */
    fun observeGroups(owner: UserId): Flow<GroupsOverview?>

    suspend fun refresh(owner: UserId, displayCurrency: String): GroupResult<GroupsOverview>

    suspend fun detail(owner: UserId, groupId: GroupId, displayCurrency: String): GroupResult<GroupDetail>

    suspend fun create(owner: UserId, command: CreateGroupCommand, displayCurrency: String): GroupResult<GroupDetail>

    suspend fun addMembers(owner: UserId, groupId: GroupId, userIds: List<UserId>, displayCurrency: String): GroupResult<GroupDetail>

    suspend fun leave(owner: UserId, groupId: GroupId): GroupResult<Unit>

    /** The group the user last added an expense to, kept on this device per account. */
    suspend fun lastUsedGroup(owner: UserId): GroupId?

    suspend fun setLastUsedGroup(owner: UserId, groupId: GroupId?)

    /** Drops cached groups, for sign-out and account switches. */
    fun clear()
}
