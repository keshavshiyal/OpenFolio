package com.openfolio.core.di

import com.openfolio.core.data.remote.ai.AiProvider
import com.openfolio.core.data.remote.ai.IdentifierLookupAiProvider
import com.openfolio.core.data.remote.ai.RoutingAiProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AiProviderModule {
    @Binds
    @Singleton
    abstract fun bindAiProvider(
        provider: RoutingAiProvider,
    ): AiProvider

    @Binds
    @Singleton
    abstract fun bindIdentifierLookupAiProvider(
        provider: RoutingAiProvider,
    ): IdentifierLookupAiProvider
}
