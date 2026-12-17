package com.dps.setry.di

import com.dps.setry.characters.ComposePickedCharacters
import com.dps.setry.core.model.PickedCharacterDirectory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Friends' picked characters, shared by the data layer (writes) and every screen (reads). */
@Module
@InstallIn(SingletonComponent::class)
object CharacterModule {
    @Provides
    @Singleton
    fun provideComposePickedCharacters(): ComposePickedCharacters = ComposePickedCharacters()

    @Provides
    fun providePickedCharacterDirectory(characters: ComposePickedCharacters): PickedCharacterDirectory = characters
}
