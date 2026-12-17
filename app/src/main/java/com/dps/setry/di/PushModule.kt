package com.dps.setry.di

import android.content.Context
import com.dps.setry.core.push.api.PushNotificationSwitch
import com.dps.setry.core.push.api.PushTokenProvider
import com.dps.setry.core.push.impl.FirebasePushTokenProvider
import com.dps.setry.data.account.api.AccountRepository
import com.dps.setry.data.balance.api.PushDeviceRepository
import com.dps.setry.push.PushRegistrationCoordinator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Push notifications for payments and reminders (Redesign v2 Phase 3g). */
@Module
@InstallIn(SingletonComponent::class)
object PushModule {
    @Provides
    @Singleton
    fun providePushTokenProvider(): PushTokenProvider = FirebasePushTokenProvider()

    @Provides
    @Singleton
    fun providePushRegistrationCoordinator(
        @ApplicationContext context: Context,
        accounts: AccountRepository,
        devices: PushDeviceRepository,
        tokens: PushTokenProvider,
    ): PushRegistrationCoordinator = PushRegistrationCoordinator(context, accounts, devices, tokens)

    @Provides
    fun providePushNotificationSwitch(coordinator: PushRegistrationCoordinator): PushNotificationSwitch = coordinator
}
