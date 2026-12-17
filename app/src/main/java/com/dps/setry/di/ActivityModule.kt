package com.dps.setry.di

import com.dps.setry.BuildConfig
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.data.activity.api.ActivityCacheLifecycle
import com.dps.setry.data.activity.api.ActivityRepository
import com.dps.setry.data.activity.impl.RoomActivityStore
import com.dps.setry.data.activity.impl.WorkerActivityRepository
import com.dps.setry.domain.activity.api.ActivityRules
import com.dps.setry.domain.activity.impl.DefaultActivityRules
import com.dps.setry.core.model.PickedCharacterDirectory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ActivityModule {
    @Provides
    @Singleton
    fun provideWorkerActivityRepository(
        client: AuthenticatedWorkerApiClient,
        store: RoomActivityStore,
        characters: PickedCharacterDirectory,
    ): WorkerActivityRepository = WorkerActivityRepository(
        client = client,
        store = store,
        enabled = BuildConfig.ACTIVITY_ENABLED,
        characters = characters,
    )

    @Provides fun provideActivityRepository(repository: WorkerActivityRepository): ActivityRepository = repository
    @Provides fun provideActivityCacheLifecycle(repository: WorkerActivityRepository): ActivityCacheLifecycle = repository
    @Provides fun provideActivityRules(): ActivityRules = DefaultActivityRules()
}
