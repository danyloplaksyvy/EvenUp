package com.dps.setry.di

import com.dps.setry.BuildConfig
import com.dps.setry.core.billing.api.ProStore
import com.dps.setry.core.billing.impl.NotOnSaleProStore
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.data.entitlement.api.EntitlementRepository
import com.dps.setry.data.entitlement.impl.WorkerEntitlementRepository
import com.dps.setry.domain.entitlement.api.ResolveFeatureAccessUseCase
import com.dps.setry.domain.entitlement.impl.DefaultResolveFeatureAccessUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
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

    /** Purchases through Google Play arrive in Phase 7e; until then PRO is granted on the server only. */
    @Provides
    @Singleton
    fun provideProStore(): ProStore = NotOnSaleProStore()

    @Provides fun provideResolveFeatureAccess(): ResolveFeatureAccessUseCase = DefaultResolveFeatureAccessUseCase()
}
