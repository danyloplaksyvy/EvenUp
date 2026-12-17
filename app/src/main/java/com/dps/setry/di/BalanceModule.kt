package com.dps.setry.di

import android.content.Context
import com.dps.setry.BuildConfig
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.data.balance.api.BalanceRepository
import com.dps.setry.data.balance.api.ContactDiscoveryRepository
import com.dps.setry.data.balance.api.DeviceContactsReader
import com.dps.setry.data.balance.api.PushDeviceRepository
import com.dps.setry.data.balance.impl.AndroidDeviceContactsReader
import com.dps.setry.data.balance.impl.WorkerBalanceRepository
import com.dps.setry.domain.balance.api.FilterFriendBalancesUseCase
import com.dps.setry.domain.balance.api.SettleUpUseCase
import com.dps.setry.domain.balance.api.SplitLedgerUseCase
import com.dps.setry.domain.balance.impl.DefaultFilterFriendBalancesUseCase
import com.dps.setry.domain.balance.impl.DefaultSettleUpUseCase
import com.dps.setry.domain.balance.impl.DefaultSplitLedgerUseCase
import com.dps.setry.core.model.PickedCharacterDirectory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Balances, payments and contacts discovery (Redesign v2 Phase 3). Off with Friends. */
@Module
@InstallIn(SingletonComponent::class)
object BalanceModule {
    @Provides
    @Singleton
    fun provideWorkerBalanceRepository(
        client: AuthenticatedWorkerApiClient,
        characters: PickedCharacterDirectory,
    ): WorkerBalanceRepository =
        WorkerBalanceRepository(client = client, enabled = BuildConfig.FRIENDS_ENABLED, characters = characters)

    @Provides fun provideBalanceRepository(repository: WorkerBalanceRepository): BalanceRepository = repository
    @Provides fun providePushDeviceRepository(repository: WorkerBalanceRepository): PushDeviceRepository = repository
    @Provides fun provideContactDiscoveryRepository(repository: WorkerBalanceRepository): ContactDiscoveryRepository = repository
    @Provides
    fun provideDeviceContactsReader(@ApplicationContext context: Context): DeviceContactsReader =
        AndroidDeviceContactsReader(context)

    @Provides fun provideFilterFriendBalances(): FilterFriendBalancesUseCase = DefaultFilterFriendBalancesUseCase()
    @Provides fun provideSplitLedger(): SplitLedgerUseCase = DefaultSplitLedgerUseCase()
    @Provides fun provideSettleUp(): SettleUpUseCase = DefaultSettleUpUseCase()
}
