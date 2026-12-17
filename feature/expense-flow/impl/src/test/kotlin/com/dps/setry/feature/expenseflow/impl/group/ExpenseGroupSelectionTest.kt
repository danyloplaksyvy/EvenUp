package com.dps.setry.feature.expenseflow.impl.group

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.domain.account.api.Account
import com.dps.setry.domain.account.api.AccountId
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.account.api.ActivateAccountCommand
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.CreateGroupCommand
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupFailure
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupMember
import com.dps.setry.domain.group.api.GroupNameError
import com.dps.setry.domain.group.api.GroupResult
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.group.api.GroupStanding
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.domain.group.api.GroupsOverview
import com.dps.setry.domain.group.api.MemberBalance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseGroupSelectionTest {
    @Test
    fun `a fresh expense preselects the last used group you are still in`() = runTest {
        val groups = FakeGroupRepository(lastUsed = GroupId("g-2"))
        val selection = selection(groups)

        selection.start("flow-1", explicitGroupId = null, forFriend = false)

        assertEquals("g-2", selection.selectedGroupId)
        assertTrue(selection.state.value.canChoose)
    }

    @Test
    fun `started from a group picks it, and for a friend picks none`() = runTest {
        val groups = FakeGroupRepository(lastUsed = GroupId("g-2"))
        val selection = selection(groups)

        selection.start("flow-1", explicitGroupId = "g-1", forFriend = false)
        assertEquals("g-1", selection.selectedGroupId)

        selection.start("flow-2", explicitGroupId = null, forFriend = true)
        assertNull(selection.selectedGroupId)
    }

    @Test
    fun `a group missing from the cached list is loaded before choosing it`() = runTest {
        val groups = FakeGroupRepository(cachedIds = listOf("g-2"))
        val selection = selection(groups)

        selection.start("flow-1", explicitGroupId = "g-1", forFriend = false)

        assertEquals("g-1", selection.selectedGroupId)
    }

    @Test
    fun `the same flow keeps a choice made on the chip`() = runTest {
        val selection = selection(FakeGroupRepository(lastUsed = GroupId("g-2")))
        selection.start("flow-1", explicitGroupId = null, forFriend = false)

        selection.select(null)
        selection.start("flow-1", explicitGroupId = null, forFriend = false)

        assertNull(selection.selectedGroupId)
    }

    @Test
    fun `signed out shows no chip`() = runTest {
        val selection = ExpenseGroupSelection(FakeAccounts(AccountSessionState.SignedOut), FakeGroupRepository(), FakeRules) { "USD" }

        selection.start("flow-1", explicitGroupId = null, forFriend = false)

        assertFalse(selection.state.value.canChoose)
        assertNull(selection.members())
    }

    @Test
    fun `members come from the chosen group and the choice is remembered`() = runTest {
        val groups = FakeGroupRepository()
        val selection = selection(groups)
        selection.start("flow-1", explicitGroupId = "g-1", forFriend = false)

        val members = selection.members().orEmpty()
        selection.rememberChoice("g-1")

        assertEquals(listOf("owner", "friend", "stranger"), members.map { it.userId })
        assertEquals(listOf(true, false, false), members.map { it.isYou })
        assertEquals(listOf(false, true, false), members.map { it.isFriend })
        assertEquals(GroupId("g-1"), groups.lastUsed)
    }

    private fun selection(groups: GroupRepository) =
        ExpenseGroupSelection(FakeAccounts(activeSession()), groups, FakeRules) { "USD" }
}

private fun activeSession(): AccountSessionState =
    AccountSessionState.Ready(Account(id = AccountId("owner"), state = AccountState.Active, profile = null))

private class FakeAccounts(private val state: AccountSessionState) : AccountRepository {
    override fun observeSession(): Flow<AccountSessionState> = flowOf(state)
    override suspend fun resolve(forceRefresh: Boolean): AccountSessionState = state
    override suspend fun activate(command: ActivateAccountCommand): AccountSessionState = state
    override suspend fun requestDeletion(): AccountSessionState = state
    override suspend fun cancelDeletion(): AccountSessionState = state
    override suspend fun lock() = Unit
}

private fun summary(id: String) = GroupSummary(GroupId(id), "Group $id", GroupKind.Trip, 3, 0, emptyList(), null)

internal class FakeGroupRepository(
    var lastUsed: GroupId? = null,
    cachedIds: List<String>? = null,
) : GroupRepository {
    private val overview = GroupsOverview("USD", listOf(summary("g-1"), summary("g-2")), null)
    private val cached = MutableStateFlow(cachedIds?.let { ids -> GroupsOverview("USD", ids.map(::summary), null) })

    override fun observeGroups(owner: UserId): Flow<GroupsOverview?> = cached

    override suspend fun refresh(owner: UserId, displayCurrency: String): GroupResult<GroupsOverview> {
        cached.value = overview
        return GroupResult.Success(overview)
    }

    override suspend fun detail(owner: UserId, groupId: GroupId, displayCurrency: String): GroupResult<GroupDetail> =
        GroupResult.Success(
            GroupDetail(
                id = groupId,
                name = "Group",
                kind = GroupKind.Trip,
                displayCurrency = "USD",
                members = listOf(
                    GroupMember(UserId("owner"), "Owner", "owner", false, isYou = true, isFriend = false),
                    GroupMember(UserId("friend"), "Friend", "friend", false, isYou = false, isFriend = true),
                    GroupMember(UserId("stranger"), "Stranger", "stranger", false, isYou = false, isFriend = false),
                ),
                spent = emptyList(),
                yourBalances = emptyList(),
                yourTotal = null,
                withMembers = emptyList(),
                betweenOthers = emptyList(),
                expenses = emptyList(),
            ),
        )

    override suspend fun create(owner: UserId, command: CreateGroupCommand, displayCurrency: String): GroupResult<GroupDetail> =
        GroupResult.Failure(GroupFailure.Unknown)

    override suspend fun addMembers(owner: UserId, groupId: GroupId, userIds: List<UserId>, displayCurrency: String): GroupResult<GroupDetail> =
        GroupResult.Failure(GroupFailure.Unknown)

    override suspend fun leave(owner: UserId, groupId: GroupId): GroupResult<Unit> = GroupResult.Success(Unit)

    override suspend fun lastUsedGroup(owner: UserId): GroupId? = lastUsed

    override suspend fun setLastUsedGroup(owner: UserId, groupId: GroupId?) {
        lastUsed = groupId
    }

    override fun clear() = Unit
}

private object FakeRules : GroupRules {
    override fun validateName(name: String): Pair<String?, GroupNameError?> = name to null
    override fun standing(balances: List<CurrencyAmount>, total: ConvertedTotal?): GroupStanding = GroupStanding.AllSquare
    override fun overallStanding(overview: GroupsOverview): GroupStanding = GroupStanding.AllSquare
    override fun orderMemberBalances(balances: List<MemberBalance>): List<MemberBalance> = balances
    override fun canLeave(detail: GroupDetail): Boolean = true
    override fun preselectGroup(lastUsed: GroupId?, groups: List<GroupSummary>): GroupSummary? =
        groups.firstOrNull { it.id == lastUsed }
}
