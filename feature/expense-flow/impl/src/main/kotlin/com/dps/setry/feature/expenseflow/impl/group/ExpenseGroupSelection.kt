package com.dps.setry.feature.expenseflow.impl.group

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.account.api.AccountState
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupResult
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.group.api.GroupSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** One member of the chosen group, as the people step needs them. */
data class ExpenseGroupPerson(
    val userId: String,
    val name: String,
    val isYou: Boolean,
    val isFriend: Boolean,
)

data class ExpenseGroupState(
    /** The expense flow this state belongs to; a fresh flow starts over. */
    val instanceId: String? = null,
    val available: List<GroupSummary> = emptyList(),
    val selected: GroupSummary? = null,
    val pickerVisible: Boolean = false,
) {
    /** The chip shows only to signed-in people with at least one group. */
    val canChoose: Boolean get() = available.isNotEmpty()
}

/**
 * The group a new expense goes into (Figma ui v2 › 10, the chip on Amount). Shared by every step
 * of one expense flow: Amount picks it, Split fills the people from its members, and the save
 * sends its id and remembers it as the last used group.
 */
class ExpenseGroupSelection(
    private val accounts: AccountRepository,
    private val groups: GroupRepository,
    private val rules: GroupRules,
    private val displayCurrency: suspend () -> String,
) {
    private val mutableState = MutableStateFlow(ExpenseGroupState())
    val state: StateFlow<ExpenseGroupState> = mutableState.asStateFlow()

    /**
     * Sets up the choice for the flow [instanceId] once: [explicitGroupId] when started from a
     * group, none when started for one friend, else the last used group you are still in.
     */
    suspend fun start(instanceId: String, explicitGroupId: String?, forFriend: Boolean) {
        if (mutableState.value.instanceId == instanceId) return
        mutableState.value = ExpenseGroupState(instanceId = instanceId)
        val owner = owner() ?: return
        // A group just made (here or on another phone) may be missing from the cached list: when
        // started from it, load the list first.
        val cached = groups.observeGroups(owner).first()?.groups
            ?.takeIf { list -> explicitGroupId == null || list.any { it.id.value == explicitGroupId } }
        val list = cached ?: (groups.refresh(owner, displayCurrency()) as? GroupResult.Success)?.value?.groups.orEmpty()
        val selected = when {
            explicitGroupId != null -> list.firstOrNull { it.id.value == explicitGroupId }
            forFriend -> null
            else -> rules.preselectGroup(groups.lastUsedGroup(owner), list)
        }
        mutableState.update { if (it.instanceId == instanceId) it.copy(available = list, selected = selected) else it }
        // The cached list may be stale: refresh in the background, keeping the choice.
        if (cached != null) {
            val fresh = (groups.refresh(owner, displayCurrency()) as? GroupResult.Success)?.value?.groups ?: return
            mutableState.update { state ->
                if (state.instanceId != instanceId) return@update state
                state.copy(available = fresh, selected = state.selected?.let { chosen -> fresh.firstOrNull { it.id == chosen.id } })
            }
        }
    }

    fun openPicker() = mutableState.update { it.copy(pickerVisible = true) }

    fun dismissPicker() = mutableState.update { it.copy(pickerVisible = false) }

    fun select(group: GroupSummary?) = mutableState.update { it.copy(selected = group, pickerVisible = false) }

    val selectedGroupId: String? get() = mutableState.value.selected?.id?.value

    /** The chosen group's current members, or null when no group is chosen or it can't load. */
    suspend fun members(): List<ExpenseGroupPerson>? {
        val group = mutableState.value.selected ?: return null
        val owner = owner() ?: return null
        val detail = (groups.detail(owner, group.id, displayCurrency()) as? GroupResult.Success)?.value ?: return null
        return detail.members.map { ExpenseGroupPerson(it.userId.value, it.displayName, it.isYou, it.isFriend) }
    }

    /** After a signed-in save: the group (or no group) becomes the default for the next expense. */
    suspend fun rememberChoice(groupId: String?) {
        val owner = owner() ?: return
        groups.setLastUsedGroup(owner, groupId?.let(::GroupId))
    }

    private suspend fun owner(): UserId? {
        val session = accounts.observeSession().first { it !is AccountSessionState.Resolving }
        val account = when (session) {
            is AccountSessionState.Ready -> session.account
            is AccountSessionState.Offline -> session.account
            else -> null
        }
        return account?.takeIf { it.state == AccountState.Active }?.let { UserId(it.id.value) }
    }
}
