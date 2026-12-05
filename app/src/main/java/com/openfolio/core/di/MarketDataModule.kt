package com.openfolio.core.di

import com.openfolio.core.data.remote.market.CryptoPriceProvider
import com.openfolio.core.data.remote.market.FrankfurterFxRateProvider
import com.openfolio.core.data.remote.market.MarketHttpClient
import com.openfolio.core.data.remote.market.MutualFundNavProvider
import com.openfolio.core.data.remote.market.PreciousMetalAndSgbProvider
import com.openfolio.core.data.remote.market.StockMarketPriceProvider
import com.openfolio.core.data.remote.market.UrlConnectionMarketHttpClient
import com.openfolio.core.domain.market.AndroidNetworkConnectivityChecker
import com.openfolio.core.domain.market.FxRateProvider
import com.openfolio.core.domain.market.MarketPriceProvider
import com.openfolio.core.domain.market.NetworkConnectivityChecker
import com.openfolio.core.worker.MarketPriceSyncScheduler
import com.openfolio.core.worker.WorkManagerMarketPriceSyncScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MarketDataModule {

    @Binds
    @Singleton
    abstract fun bindMarketHttpClient(
        impl: UrlConnectionMarketHttpClient,
    ): MarketHttpClient

    @Binds
    @Singleton
    abstract fun bindFxRateProvider(
        impl: FrankfurterFxRateProvider,
    ): FxRateProvider

    @Binds
    @Singleton
    abstract fun bindNetworkConnectivityChecker(
        impl: AndroidNetworkConnectivityChecker,
    ): NetworkConnectivityChecker

    @Binds
    @Singleton
    abstract fun bindMarketPriceSyncScheduler(
        impl: WorkManagerMarketPriceSyncScheduler,
    ): MarketPriceSyncScheduler

    @Binds
    @IntoSet
    abstract fun bindStockMarketPriceProvider(
        impl: StockMarketPriceProvider,
    ): MarketPriceProvider

    @Binds
    @IntoSet
    abstract fun bindMutualFundNavProvider(
        impl: MutualFundNavProvider,
    ): MarketPriceProvider

    @Binds
    @IntoSet
    abstract fun bindCryptoPriceProvider(
        impl: CryptoPriceProvider,
    ): MarketPriceProvider

    @Binds
    @IntoSet
    abstract fun bindPreciousMetalAndSgbProvider(
        impl: PreciousMetalAndSgbProvider,
    ): MarketPriceProvider
}
