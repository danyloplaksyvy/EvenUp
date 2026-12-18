package com.dps.setry.feature.expenseflow.impl.pro

import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.entitlement.api.EntitlementResult
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Whether receipt scan and Describe it can be used now (Phase 7), for the Amount screen's chips and
 * taps. The rule is the domain's; this only joins the signed-in account with its entitlements.
 */
class ProGate(
    private val accounts: AccountRepository,
    private val entitlements: EntitlementRepository,
    private val resolve: ResolveFeatureAccessUseCase,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(feature: PaidFeature): Flow<FeatureAccess> = accounts.observeSession().flatMapLatest { session ->
        val owner = session.owner() ?: return@flatMapLatest flowOf(FeatureAccess.Unlimited)
        entitlements.observe(owner).map { resolve(it, feature) }
    }

    /** Reloads from the Worker (for example when Amount opens); failures keep the last answer. */
    suspend fun refresh() {
        currentOwner()?.let { entitlements.refresh(it) }
    }

    /** Fresh answer for a tap: asks the Worker, falling back to the last answer when offline. */
    suspend fun check(feature: PaidFeature): FeatureAccess {
        val owner = currentOwner() ?: return FeatureAccess.Unlimited
        val loaded = (entitlements.refresh(owner) as? EntitlementResult.Success)?.value
            ?: entitlements.observe(owner).first()
        return resolve(loaded, feature)
    }

    private suspend fun currentOwner(): UserId? =
        accounts.observeSession().first { it !is AccountSessionState.Resolving }.owner()

    private fun AccountSessionState.owner(): UserId? = when (this) {
        is AccountSessionState.Ready -> UserId(account.id.value)
        is AccountSessionState.Offline -> UserId(account.id.value)
        else -> null
    }
}
