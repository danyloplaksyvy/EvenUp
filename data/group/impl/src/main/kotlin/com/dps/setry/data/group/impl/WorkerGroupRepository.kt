package com.dps.setry.data.group.impl

import com.dps.setry.core.model.PickedCharacterDirectory
import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.group.api.CreateGroupCommand
import com.dps.setry.domain.group.api.GroupDetail
import com.dps.setry.domain.group.api.GroupExpense
import com.dps.setry.domain.group.api.GroupFailure
import com.dps.setry.domain.group.api.GroupId
import com.dps.setry.domain.group.api.GroupKind
import com.dps.setry.domain.group.api.GroupMember
import com.dps.setry.domain.group.api.GroupResult
import com.dps.setry.domain.group.api.GroupSummary
import com.dps.setry.domain.group.api.GroupsOverall
import com.dps.setry.domain.group.api.GroupsOverview
import com.dps.setry.domain.group.api.Involvement
import com.dps.setry.domain.group.api.MemberBalance
import com.dps.setry.domain.group.api.OtherDebt
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Talks to `/v2/groups`. The list is cached in memory per account so the Groups tab and the
 * Amount screen's group chip share one copy; it refreshes on open and after each change.
 */
class WorkerGroupRepository(
    private val client: AuthenticatedWorkerApiClient,
    private val store: StringDataStore,
    private val enabled: Boolean,
    private val idempotencyKey: () -> String = { "android-${UUID.randomUUID()}" },
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    private val characters: PickedCharacterDirectory = PickedCharacterDirectory.None,
) : GroupRepository {
    private val overviews = MutableStateFlow<Map<String, GroupsOverview>>(emptyMap())

    private fun recordCharacters(detail: DetailDto) =
        detail.group.members.forEach { characters.record(it.userId, it.character) }

    override fun observeGroups(owner: UserId): Flow<GroupsOverview?> = overviews.map { it[owner.value] }

    override suspend fun refresh(owner: UserId, displayCurrency: String): GroupResult<GroupsOverview> =
        get("/v2/groups?currency=${displayCurrency.code()}") { body ->
            json.decodeFromString<GroupsDto>(body).toDomain()
        }.also { result ->
            if (result is GroupResult.Success) overviews.update { it + (owner.value to result.value) }
        }

    override suspend fun detail(owner: UserId, groupId: GroupId, displayCurrency: String): GroupResult<GroupDetail> =
        get("/v2/groups/${groupId.path()}?currency=${displayCurrency.code()}") { body ->
            json.decodeFromString<DetailDto>(body).also(::recordCharacters).toDomain()
        }

    override suspend fun create(owner: UserId, command: CreateGroupCommand, displayCurrency: String): GroupResult<GroupDetail> =
        send(
            "POST",
            "/v2/groups?currency=${displayCurrency.code()}",
            json.encodeToString(
                CreateGroupDto(
                    name = command.name.trim(),
                    kind = command.kind.wire(),
                    memberUserIds = command.memberUserIds.map { it.value },
                ),
            ),
        ) { body -> json.decodeFromString<DetailDto>(body).also(::recordCharacters).toDomain() }

    override suspend fun addMembers(
        owner: UserId,
        groupId: GroupId,
        userIds: List<UserId>,
        displayCurrency: String,
    ): GroupResult<GroupDetail> = send(
        "POST",
        "/v2/groups/${groupId.path()}/members?currency=${displayCurrency.code()}",
        json.encodeToString(AddMembersDto(userIds.map { it.value })),
    ) { body -> json.decodeFromString<DetailDto>(body).also(::recordCharacters).toDomain() }

    override suspend fun leave(owner: UserId, groupId: GroupId): GroupResult<Unit> =
        send("POST", "/v2/groups/${groupId.path()}/leave", null) { }.also { result ->
            if (result is GroupResult.Success) {
                overviews.update { cached ->
                    val overview = cached[owner.value] ?: return@update cached
                    cached + (owner.value to overview.copy(groups = overview.groups.filterNot { it.id == groupId }))
                }
                if (lastUsedGroup(owner) == groupId) setLastUsedGroup(owner, null)
            }
        }

    override suspend fun lastUsedGroup(owner: UserId): GroupId? =
        store.read(lastGroupKey(owner))?.takeIf { it.isNotBlank() }?.let(::GroupId)

    override suspend fun setLastUsedGroup(owner: UserId, groupId: GroupId?) {
        if (groupId == null) store.remove(lastGroupKey(owner)) else store.write(lastGroupKey(owner), groupId.value)
    }

    override fun clear() {
        overviews.value = emptyMap()
    }

    private suspend fun <T> get(path: String, decode: (String) -> T): GroupResult<T> {
        if (!enabled) return GroupResult.Failure(GroupFailure.Unavailable)
        return client.get(path).toResult(decode)
    }

    private suspend fun <T> send(method: String, path: String, body: String?, decode: (String) -> T): GroupResult<T> {
        if (!enabled) return GroupResult.Failure(GroupFailure.Unavailable)
        return client.sendJson(method, path, body, mapOf("Idempotency-Key" to idempotencyKey())).toResult(decode)
    }

    private fun <T> WorkerApiResult.toResult(decode: (String) -> T): GroupResult<T> = when (this) {
        is WorkerApiResult.Failure -> GroupResult.Failure(error.toFailure())
        is WorkerApiResult.Success -> runCatching { decode(response.body) }.fold(
            onSuccess = { GroupResult.Success(it) },
            onFailure = { GroupResult.Failure(GroupFailure.Unknown) },
        )
    }

    private fun String.code(): String {
        require(CURRENCY_PATTERN.matches(this)) { "Currency must be a three-letter ISO code." }
        return this
    }

    private fun GroupId.path(): String {
        require(UUID_PATTERN.matches(value)) { "Group ID must be a UUID." }
        return value
    }

    private fun lastGroupKey(owner: UserId) = "groups.last_used.${owner.value}"

    private companion object {
        val CURRENCY_PATTERN = Regex("^[A-Z]{3}$")
        val UUID_PATTERN = Regex("^[0-9a-fA-F-]{36}$")
    }
}

internal fun WorkerNetworkError.toFailure(): GroupFailure = when (this) {
    WorkerNetworkError.ConnectionFailed, WorkerNetworkError.Timeout -> GroupFailure.Offline
    is WorkerNetworkError.HttpFailure -> when {
        statusCode == 401 -> GroupFailure.AuthenticationRequired
        body.contains("GROUP_MEMBER_NOT_ELIGIBLE") -> GroupFailure.MemberNotEligible
        body.contains("GROUP_BALANCE_NOT_SETTLED") -> GroupFailure.BalanceNotSettled
        body.contains("GROUP_FULL") -> GroupFailure.GroupFull
        statusCode == 404 -> GroupFailure.NotFound
        statusCode == 503 -> GroupFailure.Unavailable
        else -> GroupFailure.Unknown
    }
    else -> GroupFailure.Unknown
}

private fun GroupKind.wire(): String = name.uppercase()

private fun kind(value: String): GroupKind = GroupKind.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    ?: GroupKind.Other

@Serializable
internal data class AmountDto(val currency: String, val amountMinor: Long)

@Serializable
internal data class TotalDto(val currency: String, val amountMinor: Long, val approximate: Boolean)

@Serializable
internal data class GroupRowDto(
    val id: String,
    val name: String,
    val kind: String,
    val memberCount: Int,
    val updatedAt: String,
    val balances: List<AmountDto> = emptyList(),
    val total: TotalDto? = null,
)

@Serializable
internal data class OverallDto(val currency: String, val owedToYouMinor: Long, val youOweMinor: Long, val approximate: Boolean)

@Serializable
internal data class GroupsDto(
    val displayCurrency: String,
    val groups: List<GroupRowDto> = emptyList(),
    val overall: OverallDto? = null,
)

@Serializable
internal data class MemberDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarAvailable: Boolean = false,
    val isYou: Boolean = false,
    val isFriend: Boolean = false,
    val character: String? = null,
)

@Serializable
internal data class GroupDto(
    val id: String,
    val name: String,
    val kind: String,
    val spent: List<AmountDto> = emptyList(),
    val members: List<MemberDto> = emptyList(),
)

@Serializable
internal data class MemberBalanceDto(
    val userId: String,
    val displayName: String? = null,
    val balances: List<AmountDto> = emptyList(),
    val total: TotalDto? = null,
)

@Serializable
internal data class OtherDebtDto(
    val debtorUserId: String,
    val debtorName: String? = null,
    val creditorUserId: String,
    val creditorName: String? = null,
    val currency: String,
    val amountMinor: Long,
)

@Serializable
internal data class PaidByDto(val userId: String? = null, val displayName: String? = null, val isYou: Boolean = false)

@Serializable
internal data class InvolvementDto(val kind: String, val amountMinor: Long = 0)

@Serializable
internal data class ExpenseDto(
    val id: String,
    val title: String,
    val date: String? = null,
    val occurredAt: String,
    val currency: String,
    val totalMinor: Long,
    val paidBy: PaidByDto = PaidByDto(),
    val you: InvolvementDto = InvolvementDto("NOT_INVOLVED"),
)

@Serializable
internal data class DetailDto(
    val displayCurrency: String,
    val group: GroupDto,
    val yourBalances: List<AmountDto> = emptyList(),
    val yourTotal: TotalDto? = null,
    val withMembers: List<MemberBalanceDto> = emptyList(),
    val betweenOthers: List<OtherDebtDto> = emptyList(),
    val expenses: List<ExpenseDto> = emptyList(),
)

@Serializable
internal data class CreateGroupDto(val name: String, val kind: String, val memberUserIds: List<String>)

@Serializable
internal data class AddMembersDto(val userIds: List<String>)

private fun AmountDto.toDomain() = CurrencyAmount(currency, amountMinor)

private fun TotalDto.toDomain() = ConvertedTotal(currency, amountMinor, approximate)

internal fun GroupsDto.toDomain() = GroupsOverview(
    displayCurrency = displayCurrency,
    groups = groups.map { row ->
        GroupSummary(
            id = GroupId(row.id),
            name = row.name,
            kind = kind(row.kind),
            memberCount = row.memberCount,
            updatedAtEpochMillis = Instant.parse(row.updatedAt).toEpochMilli(),
            balances = row.balances.map { it.toDomain() },
            total = row.total?.toDomain(),
        )
    },
    overall = overall?.let { GroupsOverall(it.currency, it.owedToYouMinor, it.youOweMinor, it.approximate) },
)

internal fun DetailDto.toDomain() = GroupDetail(
    id = GroupId(group.id),
    name = group.name,
    kind = kind(group.kind),
    displayCurrency = displayCurrency,
    members = group.members.map { member ->
        GroupMember(UserId(member.userId), member.displayName, member.username, member.avatarAvailable, member.isYou, member.isFriend)
    },
    spent = group.spent.map { it.toDomain() },
    yourBalances = yourBalances.map { it.toDomain() },
    yourTotal = yourTotal?.toDomain(),
    withMembers = withMembers.map { row ->
        MemberBalance(UserId(row.userId), row.displayName, row.balances.map { it.toDomain() }, row.total?.toDomain())
    },
    betweenOthers = betweenOthers.map { row ->
        OtherDebt(UserId(row.debtorUserId), row.debtorName, UserId(row.creditorUserId), row.creditorName, row.currency, row.amountMinor)
    },
    expenses = expenses.map { row ->
        GroupExpense(
            id = row.id,
            title = row.title,
            date = row.date,
            occurredAtEpochMillis = Instant.parse(row.occurredAt).toEpochMilli(),
            currency = row.currency,
            totalMinor = row.totalMinor,
            paidByUserId = row.paidBy.userId?.let(::UserId),
            paidByName = row.paidBy.displayName,
            paidByYou = row.paidBy.isYou,
            involvement = when (row.you.kind) {
                "LENT" -> Involvement.Lent
                "BORROWED" -> Involvement.Borrowed
                else -> Involvement.NotInvolved
            },
            involvementMinor = row.you.amountMinor,
        )
    },
)
