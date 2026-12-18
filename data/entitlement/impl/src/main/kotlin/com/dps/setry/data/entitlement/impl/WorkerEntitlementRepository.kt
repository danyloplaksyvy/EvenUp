package com.dps.setry.data.entitlement.impl

import com.dps.setry.core.model.UserId
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.core.network.api.WorkerApiResult
import com.dps.setry.core.network.api.WorkerNetworkError
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.entitlement.api.DescribeAllowance
import com.dps.setry.domain.entitlement.api.EntitlementFailure
import com.dps.setry.domain.entitlement.api.EntitlementResult
import com.dps.setry.domain.entitlement.api.Entitlements
import com.dps.setry.domain.entitlement.api.ProSource
import com.dps.setry.domain.entitlement.api.ProStatus
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Talks to `GET /v2/entitlements`. The answer is cached in memory per account, for display only:
 * the Worker checks PRO and the allowance again on every scan and Describe it call.
 */
class WorkerEntitlementRepository(
    private val client: AuthenticatedWorkerApiClient,
    private val enabled: Boolean,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
) : EntitlementRepository {
    private val cache = MutableStateFlow<Map<String, Entitlements>>(emptyMap())

    override fun observe(owner: UserId): Flow<Entitlements?> = cache.map { it[owner.value] }

    override suspend fun refresh(owner: UserId): EntitlementResult<Entitlements> {
        if (!enabled) return EntitlementResult.Failure(EntitlementFailure.Unavailable)
        val result = when (val response = client.get(PATH)) {
            is WorkerApiResult.Failure -> EntitlementResult.Failure(response.error.toFailure())
            is WorkerApiResult.Success -> runCatching {
                json.decodeFromString<EntitlementsDto>(response.response.body).toDomain()
            }.fold(
                onSuccess = { EntitlementResult.Success(it) },
                onFailure = { EntitlementResult.Failure(EntitlementFailure.Unknown) },
            )
        }
        if (result is EntitlementResult.Success) cache.update { it + (owner.value to result.value) }
        return result
    }

    override fun clear() {
        cache.value = emptyMap()
    }

    private companion object {
        const val PATH = "/v2/entitlements"
    }
}

internal fun WorkerNetworkError.toFailure(): EntitlementFailure = when (this) {
    WorkerNetworkError.ConnectionFailed, WorkerNetworkError.Timeout -> EntitlementFailure.Offline
    is WorkerNetworkError.HttpFailure -> when (statusCode) {
        401 -> EntitlementFailure.AuthenticationRequired
        503 -> EntitlementFailure.Unavailable
        else -> EntitlementFailure.Unknown
    }
    else -> EntitlementFailure.Unknown
}

@Serializable
internal data class EntitlementsDto(
    val gatingEnabled: Boolean,
    val pro: ProDto,
    val scan: ScanDto,
    val describe: DescribeDto,
) {
    fun toDomain() = Entitlements(
        gatingEnabled = gatingEnabled,
        pro = ProStatus(
            active = pro.active,
            source = when (pro.source) {
                "MANUAL" -> ProSource.Manual
                "REVENUECAT" -> ProSource.RevenueCat
                else -> null
            },
            productId = pro.productId,
            expiresAtEpochMillis = pro.expiresAt?.let { Instant.parse(it).toEpochMilli() },
        ),
        scanAllowed = scan.allowed,
        describe = DescribeAllowance(
            freePerMonth = describe.freePerMonth,
            usedThisMonth = describe.usedThisMonth,
            remaining = describe.remaining,
            resetsAtEpochMillis = Instant.parse(describe.resetsAt).toEpochMilli(),
        ),
    )
}

@Serializable
internal data class ProDto(
    val active: Boolean,
    val source: String? = null,
    val productId: String? = null,
    val expiresAt: String? = null,
)

@Serializable
internal data class ScanDto(val allowed: Boolean)

@Serializable
internal data class DescribeDto(
    val freePerMonth: Int,
    val usedThisMonth: Int,
    val remaining: Int? = null,
    val resetsAt: String,
)
