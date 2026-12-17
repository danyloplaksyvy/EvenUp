package com.dps.setry.di

import com.dps.setry.BuildConfig
import com.dps.setry.core.datastore.api.StringDataStore
import com.dps.setry.core.network.api.AuthenticatedWorkerApiClient
import com.dps.setry.data.group.api.GroupRepository
import com.dps.setry.data.group.impl.WorkerGroupRepository
import com.dps.setry.domain.group.api.GroupRules
import com.dps.setry.domain.group.impl.DefaultGroupRules
import com.dps.setry.core.model.PickedCharacterDirectory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Groups (Redesign v2 Phase 4). Off with Friends. */
@Module
@InstallIn(SingletonComponent::class)
object GroupModule {
    @Provides
    @Singleton
    fun provideGroupRepository(
        client: AuthenticatedWorkerApiClient,
        store: StringDataStore,
        characters: PickedCharacterDirectory,
    ): GroupRepository =
        WorkerGroupRepository(client = client, store = store, enabled = BuildConfig.FRIENDS_ENABLED, characters = characters)

    @Provides fun provideGroupRules(): GroupRules = DefaultGroupRules()
}
