package com.openfolio.core.di

import com.openfolio.core.utils.DocumentTextExtractor
import com.openfolio.core.utils.LocalDocumentTextExtractor
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class DocumentParserModule {
    @Binds
    abstract fun bindDocumentTextExtractor(
        extractor: LocalDocumentTextExtractor,
    ): DocumentTextExtractor
}
