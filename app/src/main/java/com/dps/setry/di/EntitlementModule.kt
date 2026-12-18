package com.dps.setry.di

import com.dps.setry.BuildConfig
import com.dps.setry.core.billing.api.ProStore
import android.content.Context
import com.dps.setry.core.billing.impl.NotOnSaleProStore
import com.dps.setry.core.billing.impl.RevenueCatProStore
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.data.entitlement.impl.WorkerEntitlementRepository
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import com.dps.setry.domain.entitlement.impl.DefaultResolveFeatureAccessUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** PRO status and the free Describe it allowance (Redesign v2 Phase 7). Off with the account foundation. */
@Module
@InstallIn(SingletonComponent::class)
object EntitlementModule {
    @Provides
    @Singleton
    fun provideEntitlementRepository(client: AuthenticatedWorkerApiClient): EntitlementRepository =
        WorkerEntitlementRepository(client = client, enabled = BuildConfig.ACCOUNT_FOUNDATION_ENABLED)

    /**
     * Google Play purchases through RevenueCat (Phase 7e). A build without a RevenueCat key, or
     * without the account foundation, can't sell PRO; it can still be granted on the server.
     */
    @Provides
    @Singleton
    fun provideProStore(@ApplicationContext context: Context): ProStore =
        if (BuildConfig.ACCOUNT_FOUNDATION_ENABLED && BuildConfig.REVENUECAT_API_KEY.isNotBlank()) {
            RevenueCatProStore(context, BuildConfig.REVENUECAT_API_KEY)
        } else {
            NotOnSaleProStore()
        }

    @Provides fun provideResolveFeatureAccess(): ResolveFeatureAccessUseCase = DefaultResolveFeatureAccessUseCase()
}
