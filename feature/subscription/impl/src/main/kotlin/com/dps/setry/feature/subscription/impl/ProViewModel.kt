package com.dps.setry.feature.subscription.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.billing.api.ProOffer
import com.dps.setry.core.billing.api.ProOffersResult
import com.dps.setry.core.billing.api.ProPlan
import com.dps.setry.core.billing.api.ProStore
import com.dps.setry.core.billing.api.PurchaseOutcome
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.entitlement.api.EntitlementResult
import com.dps.setry.domain.entitlement.api.ProSource
import com.dps.setry.feature.subscription.api.ProReason
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the PRO screen says under the plans after something happened. */
enum class ProMessage { SignInFirst, NotOnSale, Offline, Failed, Pending, Processing, NothingToRestore, Welcome }

data class ProUiState(
    val reason: ProReason = ProReason.Browse,
    val loading: Boolean = true,
    val signedIn: Boolean = false,
    val proActive: Boolean = false,
    val proSource: ProSource? = null,
    val proExpiresAtEpochMillis: Long? = null,
    /** Free Describe it uses a month, for the "used them all" note. */
    val freeDescribesPerMonth: Int? = null,
    /** Yearly, Monthly, Trip pass as Play sells them; empty when PRO isn't on sale. */
    val offers: List<ProOffer> = emptyList(),
    val selected: ProPlan = ProPlan.Yearly,
    val busy: Boolean = false,
    val message: ProMessage? = null,
) {
    val selectedOffer: ProOffer? get() = offers.firstOrNull { it.plan == selected }
    val onSale: Boolean get() = offers.isNotEmpty()
}

/**
 * The PRO screen (Figma 26). Plans and prices come from [store]; whether the person has PRO comes
 * from the Worker through [entitlements], which also hears about each purchase from the store.
 */
class ProViewModel(
    private val reason: ProReason,
    private val accounts: AccountRepository,
    private val entitlements: EntitlementRepository,
    private val store: ProStore,
    private val confirmAttempts: Int = 6,
    private val confirmDelayMillis: Long = 2_000,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProUiState(reason = reason))
    val state: StateFlow<ProUiState> = mutableState.asStateFlow()

    private var owner: UserId? = null

    init {
        viewModelScope.launch { load() }
    }

    fun select(plan: ProPlan) {
        if (mutableState.value.offers.any { it.plan == plan }) mutableState.update { it.copy(selected = plan, message = null) }
    }

    /** [launch] runs Play's purchase sheet for a plan; the screen supplies it with its Activity. */
    fun buy(launch: suspend (ProPlan) -> PurchaseOutcome) {
        val current = mutableState.value
        if (current.busy || current.proActive) return
        val user = owner ?: return mutableState.update { it.copy(message = ProMessage.SignInFirst) }
        val plan = current.selectedOffer?.plan ?: return mutableState.update { it.copy(message = ProMessage.NotOnSale) }
        mutableState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch { finish(user, launch(plan)) }
    }

    fun restore() {
        if (mutableState.value.busy) return
        val user = owner ?: return mutableState.update { it.copy(message = ProMessage.SignInFirst) }
        mutableState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch { finish(user, store.restore()) }
    }

    private suspend fun load() {
        owner = when (val session = accounts.observeSession().first { it !is AccountSessionState.Resolving }) {
            is AccountSessionState.Ready -> UserId(session.account.id.value)
            is AccountSessionState.Offline -> UserId(session.account.id.value)
            else -> null
        }
        val user = owner
        if (user != null) {
            store.identify(user.value)
            entitlements.observe(user).first()?.let(::applyEntitlements)
            (entitlements.refresh(user) as? EntitlementResult.Success)?.value?.let(::applyEntitlements)
        }
        val offers = when (val result = store.offers()) {
            is ProOffersResult.Available -> result.offers.sortedBy { it.plan.ordinal }
            else -> emptyList()
        }
        mutableState.update { state ->
            state.copy(
                loading = false,
                signedIn = user != null,
                offers = offers,
                selected = offers.firstOrNull { it.plan == state.selected }?.plan ?: offers.firstOrNull()?.plan ?: state.selected,
            )
        }
    }

    private suspend fun finish(user: UserId, outcome: PurchaseOutcome) {
        val message = when (outcome) {
            PurchaseOutcome.Purchased -> if (confirmPro(user)) ProMessage.Welcome else ProMessage.Processing
            PurchaseOutcome.Pending -> ProMessage.Pending
            PurchaseOutcome.Cancelled -> null
            PurchaseOutcome.NothingToRestore -> ProMessage.NothingToRestore
            PurchaseOutcome.NotOnSale -> ProMessage.NotOnSale
            PurchaseOutcome.Offline -> ProMessage.Offline
            PurchaseOutcome.Failed -> ProMessage.Failed
        }
        mutableState.update { it.copy(busy = false, message = message) }
    }

    /** The store tells the Worker by webhook, which can take a moment: ask a few times. */
    private suspend fun confirmPro(user: UserId): Boolean {
        repeat(confirmAttempts) { attempt ->
            val result = entitlements.refresh(user)
            if (result is EntitlementResult.Success) {
                applyEntitlements(result.value)
                if (result.value.pro.active) return true
            }
            if (attempt < confirmAttempts - 1) delay(confirmDelayMillis)
        }
        return false
    }

    private fun applyEntitlements(value: com.dps.setry.domain.entitlement.api.Entitlements) {
        mutableState.update {
            it.copy(
                proActive = value.pro.active,
                proSource = value.pro.source,
                proExpiresAtEpochMillis = value.pro.expiresAtEpochMillis,
                freeDescribesPerMonth = value.describe.freePerMonth,
            )
        }
    }

    companion object {
        fun factory(
            reason: ProReason,
            accounts: AccountRepository,
            entitlements: EntitlementRepository,
            store: ProStore,
        ) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ProViewModel(reason, accounts, entitlements, store) as T
        }
    }
}
