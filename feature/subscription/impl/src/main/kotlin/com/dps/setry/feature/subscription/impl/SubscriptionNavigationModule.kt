package com.dps.setry.feature.subscription.impl

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dps.setry.core.billing.api.ProStore
import com.dps.setry.core.navigation.api.SetryEntryProviderInstaller
import com.dps.setry.core.navigation.api.SetryNavigator
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.feature.subscription.api.ProDestination
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(ActivityRetainedComponent::class)
object SubscriptionNavigationModule {
    @Provides
    @IntoSet
    fun provideSubscriptionEntryProviderInstaller(
        navigator: SetryNavigator,
        accounts: AccountRepository,
        entitlements: EntitlementRepository,
        store: ProStore,
    ): SetryEntryProviderInstaller = SetryEntryProviderInstaller { scope ->
        with(scope) {
            entry<ProDestination> { destination ->
                val model: ProViewModel = viewModel(
                    factory = ProViewModel.factory(destination.reason, accounts, entitlements, store),
                )
                val state by model.state.collectAsStateWithLifecycle()
                val activity = LocalContext.current as Activity
                ProScreen(
                    state = state,
                    onClose = { navigator.navigateBack() },
                    onSelect = model::select,
                    onBuy = { model.buy { plan -> store.purchase(activity, plan) } },
                    onRestore = model::restore,
                )
            }
        }
    }
}
