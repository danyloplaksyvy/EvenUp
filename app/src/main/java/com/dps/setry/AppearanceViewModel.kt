package com.dps.setry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dps.setry.core.datastore.api.AppearanceSettings
import com.dps.setry.core.model.UserId
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.domain.account.api.AccountSessionState
import com.dps.setry.domain.entitlement.api.Entitlements
import com.dps.setry.domain.entitlement.api.FeatureAccess
import com.dps.setry.domain.entitlement.api.PaidFeature
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Whether the app shows the dark theme (Redesign v2 Phase 7f): only when the person chose it and
 * PRO allows it, so the app turns light again if PRO ends.
 */
@HiltViewModel
class AppearanceViewModel @Inject constructor(
    settings: AppearanceSettings,
    accounts: AccountRepository,
    private val entitlements: EntitlementRepository,
    private val resolve: ResolveFeatureAccessUseCase,
) : ViewModel() {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val loaded: Flow<Entitlements?> = accounts.observeSession()
        .map { it.owner() }
        .distinctUntilChanged()
        .onEach { owner -> if (owner != null) viewModelScope.launch { entitlements.refresh(owner) } }
        .flatMapLatest { owner -> if (owner == null) flowOf(null) else entitlements.observe(owner) }

    val dark: StateFlow<Boolean> = combine(settings.observeDarkChosen(), loaded) { chosen, current ->
        showDark(chosen, resolve(current, PaidFeature.DarkTheme))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private fun AccountSessionState.owner(): UserId? = when (this) {
        is AccountSessionState.Ready -> UserId(account.id.value)
        is AccountSessionState.Offline -> UserId(account.id.value)
        else -> null
    }

    companion object {
        /** Unknown PRO status keeps the choice, so a PRO user's app doesn't flash light while it loads. */
        fun showDark(chosen: Boolean, access: FeatureAccess): Boolean = chosen && access !is FeatureAccess.NeedsPro
    }
}
