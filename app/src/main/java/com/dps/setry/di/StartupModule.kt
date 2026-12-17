package com.dps.setry.di

import com.dps.setry.domain.sharing.api.GetStartupMessageUseCase
import com.dps.setry.domain.sharing.impl.DefaultGetStartupMessageUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object StartupModule {
    @Provides
    fun provideGetStartupMessageUseCase(): GetStartupMessageUseCase {
        return DefaultGetStartupMessageUseCase()
    }
}
