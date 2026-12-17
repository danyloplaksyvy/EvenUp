package com.dps.setry.data.balance.impl

import com.dps.setry.core.model.PickedCharacterDirectory
import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.data.balance.api.ContactDiscoveryRepository
import com.dps.setry.data.balance.api.PushDeviceRepository
import com.dps.setry.domain.balance.api.BalanceFailure
import com.dps.setry.domain.balance.api.BalanceFriend
import com.dps.setry.domain.balance.api.BalanceResult
import com.dps.setry.domain.balance.api.BalancesOverview
import com.dps.setry.domain.balance.api.ContactMatch
import com.dps.setry.domain.balance.api.ConvertedTotal
import com.dps.setry.domain.balance.api.CurrencyAmount
import com.dps.setry.domain.balance.api.FriendBalance
import com.dps.setry.domain.balance.api.FriendLedger
import com.dps.setry.domain.balance.api.LedgerEntry
import com.dps.setry.domain.balance.api.OverallBalance
import com.dps.setry.domain.balance.api.PaymentAction
import com.dps.setry.domain.balance.api.PaymentDirection
import com.dps.setry.domain.balance.api.PaymentMethod
import com.dps.setry.domain.balance.api.PaymentStatus
import com.dps.setry.domain.balance.api.RecordPaymentCommand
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
 * Talks to `/v2/balances`, `/v2/payments` and contacts discovery. The overview is cached in memory
 * per account so Home and Friends share one copy; it refreshes on open and after each payment.
 */
class WorkerBalanceRepository(
    private val client: AuthenticatedWorkerApiClient,
    private val enabled: Boolean,
    private val idempotencyKey: () -> String = { "android-${UUID.randomUUID()}" },
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    private val characters: PickedCharacterDirectory = PickedCharacterDirectory.None,
) : BalanceRepository, ContactDiscoveryRepository, PushDeviceRepository {
    private val overviews = MutableStateFlow<Map<String, BalancesOverview>>(emptyMap())

    override fun observeOverview(owner: UserId): Flow<BalancesOverview?> = overviews.map { it[owner.value] }

    override suspend fun refresh(owner: UserId, displayCurrency: String): BalanceResult<BalancesOverview> =
        get("/v2/balances?currency=${displayCurrency.code()}") { body ->
            json.decodeFromString<OverviewDto>(body)
                .also { dto -> dto.friends.forEach { characters.record(it.userId, it.character) } }
                .toDomain()
        }.also { result ->
            if (result is BalanceResult.Success) overviews.update { it + (owner.value to result.value) }
        }

    override suspend fun ledger(owner: UserId, friend: UserId, displayCurrency: String): BalanceResult<FriendLedger> =
        get("/v2/balances/${friend.value}?currency=${displayCurrency.code()}") { body ->
            json.decodeFromString<LedgerDto>(body)
                .also { dto -> characters.record(dto.friend.userId, dto.friend.character) }
                .toDomain()
        }

    override suspend fun recordPayment(owner: UserId, command: RecordPaymentCommand): BalanceResult<LedgerEntry.Payment> =
        send(
            "POST",
            "/v2/payments",
            json.encodeToString(
                RecordPaymentDto(
                    friendUserId = command.friendUserId.value,
                    direction = if (command.direction == PaymentDirection.YouPaid) "YOU_PAID" else "THEY_PAID",
                    amountMinor = command.amountMinor,
                    currency = command.currency.code(),
                    method = if (command.method == PaymentMethod.Cash) "CASH" else "BANK_TRANSFER",
                    displayCurrency = command.displayCurrency?.code(),
                    groupId = command.groupId?.also { require(UUID_PATTERN.matches(it)) { "Group ID must be a UUID." } },
                ),
            ),
        ) { body -> json.decodeFromString<PaymentEnvelopeDto>(body).payment.toDomain() }

    override suspend fun sendReminder(owner: UserId, friend: UserId): BalanceResult<Long> {
        require(UUID_PATTERN.matches(friend.value)) { "Friend ID must be a UUID." }
        return send("POST", "/v2/balances/${friend.value}/reminders", null) { body ->
            Instant.parse(json.decodeFromString<ReminderEnvelopeDto>(body).reminder.nextReminderAt).toEpochMilli()
        }
    }

    override suspend fun register(deviceId: String, token: String): BalanceResult<Unit> {
        require(UUID_PATTERN.matches(deviceId)) { "Device ID must be a UUID." }
        return send("PUT", "/v2/push-devices/$deviceId", json.encodeToString(PushDeviceDto(token))) { }
    }

    override suspend fun changePayment(owner: UserId, paymentId: String, action: PaymentAction): BalanceResult<LedgerEntry.Payment> {
        val segment = when (action) {
            PaymentAction.Undo -> "undo"
            PaymentAction.Confirm -> "confirm"
            PaymentAction.NotReceived -> "not-received"
        }
        require(UUID_PATTERN.matches(paymentId)) { "Payment ID must be a UUID." }
        return send("POST", "/v2/payments/$paymentId/$segment", null) { body ->
            json.decodeFromString<PaymentEnvelopeDto>(body).payment.toDomain()
        }
    }

    override fun clear() {
        overviews.value = emptyMap()
    }

    override suspend fun isDiscoverable(): BalanceResult<Boolean> =
        get("/v2/settings/discoverability") { body -> json.decodeFromString<DiscoverabilityDto>(body).enabled }

    override suspend fun setDiscoverable(enabled: Boolean): BalanceResult<Boolean> =
        send("PUT", "/v2/settings/discoverability", json.encodeToString(DiscoverabilityDto(enabled))) { body ->
            json.decodeFromString<DiscoverabilityDto>(body).enabled
        }

    override suspend fun match(emailHashes: List<String>): BalanceResult<List<ContactMatch>> {
        val hashes = emailHashes.filter { HASH_PATTERN.matches(it) }.distinct().take(MAX_HASHES)
        if (hashes.isEmpty()) return BalanceResult.Success(emptyList())
        return send("POST", "/v2/contacts/matches", json.encodeToString(MatchRequestDto(hashes))) { body ->
            json.decodeFromString<MatchResponseDto>(body).matches.map { match ->
                characters.record(match.userId, match.character)
                ContactMatch(
                    person = BalanceFriend(UserId(match.userId), match.displayName, match.username, match.avatarAvailable),
                    isFriend = match.isFriend,
                )
            }
        }
    }

    private suspend fun <T> get(path: String, decode: (String) -> T): BalanceResult<T> {
        if (!enabled) return BalanceResult.Failure(BalanceFailure.Unavailable)
        return client.get(path).toResult(decode)
    }

    private suspend fun <T> send(method: String, path: String, body: String?, decode: (String) -> T): BalanceResult<T> {
        if (!enabled) return BalanceResult.Failure(BalanceFailure.Unavailable)
        return client.sendJson(method, path, body, mapOf("Idempotency-Key" to idempotencyKey())).toResult(decode)
    }

    private fun <T> WorkerApiResult.toResult(decode: (String) -> T): BalanceResult<T> = when (this) {
        is WorkerApiResult.Failure -> BalanceResult.Failure(error.toFailure())
        is WorkerApiResult.Success -> runCatching { decode(response.body) }.fold(
            onSuccess = { BalanceResult.Success(it) },
            onFailure = { BalanceResult.Failure(BalanceFailure.Unknown) },
        )
    }

    private fun String.code(): String {
        require(CURRENCY_PATTERN.matches(this)) { "Currency must be a three-letter ISO code." }
        return this
    }

    private companion object {
        const val MAX_HASHES = 1000
        val CURRENCY_PATTERN = Regex("^[A-Z]{3}$")
        val HASH_PATTERN = Regex("^[0-9a-f]{64}$")
        val UUID_PATTERN = Regex("^[0-9a-fA-F-]{36}$")
    }
}

internal fun WorkerNetworkError.toFailure(): BalanceFailure = when (this) {
    WorkerNetworkError.ConnectionFailed, WorkerNetworkError.Timeout -> BalanceFailure.Offline
    is WorkerNetworkError.HttpFailure -> when {
        statusCode == 401 -> BalanceFailure.AuthenticationRequired
        body.contains("PAYMENT_EXCEEDS_BALANCE") -> BalanceFailure.ExceedsBalance
        body.contains("PAYMENT_ALREADY_RESOLVED") -> BalanceFailure.AlreadyResolved
        body.contains("PAYMENT_ACTION_NOT_ALLOWED") -> BalanceFailure.NotAllowed
        body.contains("RELATIONSHIP_NOT_FOUND") -> BalanceFailure.NotFriends
        body.contains("NOTHING_OWED") -> BalanceFailure.NothingOwed
        statusCode == 429 -> BalanceFailure.RateLimited
        statusCode == 503 -> BalanceFailure.Unavailable
        else -> BalanceFailure.Unknown
    }
    else -> BalanceFailure.Unknown
}

@Serializable
internal data class AmountDto(val currency: String, val amountMinor: Long)

@Serializable
internal data class TotalDto(val currency: String, val amountMinor: Long, val approximate: Boolean)

@Serializable
internal data class FriendDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarAvailable: Boolean = false,
    val character: String? = null,
    val lastExpenseTitle: String? = null,
    val balances: List<AmountDto> = emptyList(),
    val total: TotalDto? = null,
)

@Serializable
internal data class OverallDto(val currency: String, val owedToYouMinor: Long, val youOweMinor: Long, val approximate: Boolean)

@Serializable
internal data class OverviewDto(
    val displayCurrency: String,
    val rateDate: String? = null,
    val friends: List<FriendDto> = emptyList(),
    val overall: OverallDto? = null,
)

@Serializable
internal data class LedgerFriendDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarAvailable: Boolean = false,
    val character: String? = null,
)

@Serializable
internal data class EntryDto(
    val kind: String,
    val id: String,
    val occurredAt: String,
    val currency: String,
    val amountMinor: Long,
    val title: String? = null,
    val date: String? = null,
    val direction: String? = null,
    val recordedByYou: Boolean = false,
    val method: String? = null,
    val status: String? = null,
)

@Serializable
internal data class LedgerDto(
    val friend: LedgerFriendDto,
    val displayCurrency: String,
    val balances: List<AmountDto> = emptyList(),
    val total: TotalDto? = null,
    val entries: List<EntryDto> = emptyList(),
    val nextReminderAt: String? = null,
)

@Serializable
internal data class ReminderDto(val sentAt: String, val nextReminderAt: String)

@Serializable
internal data class ReminderEnvelopeDto(val reminder: ReminderDto)

@Serializable
internal data class PushDeviceDto(val fcmToken: String)

@Serializable
internal data class RecordPaymentDto(
    val friendUserId: String,
    val direction: String,
    val amountMinor: Long,
    val currency: String,
    val method: String,
    val displayCurrency: String? = null,
    val groupId: String? = null,
)

@Serializable
internal data class PaymentEnvelopeDto(val payment: EntryDto)

@Serializable
internal data class DiscoverabilityDto(val enabled: Boolean)

@Serializable
internal data class MatchRequestDto(val emailHashes: List<String>)

@Serializable
internal data class MatchDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarAvailable: Boolean = false,
    val isFriend: Boolean = false,
    val character: String? = null,
)

@Serializable
internal data class MatchResponseDto(val matches: List<MatchDto> = emptyList())

private fun AmountDto.toDomain() = CurrencyAmount(currency, amountMinor)

private fun TotalDto.toDomain() = ConvertedTotal(currency, amountMinor, approximate)

internal fun OverviewDto.toDomain() = BalancesOverview(
    displayCurrency = displayCurrency,
    rateDate = rateDate,
    friends = friends.map { friend ->
        FriendBalance(
            friend = BalanceFriend(UserId(friend.userId), friend.displayName, friend.username, friend.avatarAvailable),
            lastExpenseTitle = friend.lastExpenseTitle,
            balances = friend.balances.map { it.toDomain() },
            total = friend.total?.toDomain(),
        )
    },
    overall = overall?.let { OverallBalance(it.currency, it.owedToYouMinor, it.youOweMinor, it.approximate) },
)

internal fun LedgerDto.toDomain() = FriendLedger(
    friend = BalanceFriend(UserId(friend.userId), friend.displayName, friend.username, friend.avatarAvailable),
    displayCurrency = displayCurrency,
    balances = balances.map { it.toDomain() },
    total = total?.toDomain(),
    nextReminderAtEpochMillis = nextReminderAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
    entries = entries.mapNotNull { entry ->
        when (entry.kind) {
            "EXPENSE" -> LedgerEntry.Expense(
                id = entry.id,
                occurredAtEpochMillis = Instant.parse(entry.occurredAt).toEpochMilli(),
                currency = entry.currency,
                title = entry.title.orEmpty(),
                date = entry.date,
                amountMinor = entry.amountMinor,
            )
            "PAYMENT" -> entry.toDomain()
            else -> null
        }
    },
)

internal fun EntryDto.toDomain() = LedgerEntry.Payment(
    id = id,
    occurredAtEpochMillis = Instant.parse(occurredAt).toEpochMilli(),
    currency = currency,
    direction = if (direction == "YOU_PAID") PaymentDirection.YouPaid else PaymentDirection.TheyPaid,
    recordedByYou = recordedByYou,
    amountMinor = amountMinor,
    method = if (method == "CASH") PaymentMethod.Cash else PaymentMethod.BankTransfer,
    status = when (status) {
        "CONFIRMED" -> PaymentStatus.Confirmed
        "UNDONE" -> PaymentStatus.Undone
        "NOT_RECEIVED" -> PaymentStatus.NotReceived
        else -> PaymentStatus.Recorded
    },
)
