package com.openfolio.core.worker

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.openfolio.core.data.local.DatabasePassphraseProvider
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.market.AssetPriceError
import com.openfolio.core.domain.market.MarketPriceSyncUseCase
import com.openfolio.core.domain.market.MarketSyncSummary
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class MarketPriceSyncWorkerTest {

    @Test
    fun doWorkSkipsCleanlyWhenSqlCipherVaultNotReady() = runTest {
        val passphraseProvider = mock<DatabasePassphraseProvider>()
        whenever(passphraseProvider.isDatabaseReady()).thenReturn(false)
        val settings = mock<SettingsRepository>()
        val syncUseCase = mock<MarketPriceSyncUseCase>()
        val params = mock<WorkerParameters>()
        whenever(params.inputData).thenReturn(workDataOf())

        val worker = MarketPriceSyncWorker(
            appContext = mock<Context>(),
            workerParams = params,
            databasePassphraseProvider = passphraseProvider,
            settingsRepository = settings,
            marketPriceSyncUseCase = syncUseCase,
        )

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        verify(syncUseCase, never()).syncPortfolioPrices(any(), any())
    }

    @Test
    fun doWorkRetriesOnTransientOfflineWhenBelowRetryCap() = runTest {
        val passphraseProvider = mock<DatabasePassphraseProvider>()
        whenever(passphraseProvider.isDatabaseReady()).thenReturn(true)
        val settings = mock<SettingsRepository>()
        whenever(settings.getAutoPriceSyncEnabled()).thenReturn(true)
        val syncUseCase = mock<MarketPriceSyncUseCase>()
        whenever(syncUseCase.syncPortfolioPrices(forceRefresh = false, targetAssetIds = null))
            .thenReturn(
                MarketSyncSummary(
                    wasOfflineOrSkipped = true,
                    errors = listOf(AssetPriceError.NetworkError("a", "offline")),
                ),
            )
        val params = mock<WorkerParameters>()
        whenever(params.inputData).thenReturn(workDataOf(MarketPriceSyncWorker.KEY_FORCE_REFRESH to false))
        whenever(params.runAttemptCount).thenReturn(0)

        val worker = MarketPriceSyncWorker(
            appContext = mock<Context>(),
            workerParams = params,
            databasePassphraseProvider = passphraseProvider,
            settingsRepository = settings,
            marketPriceSyncUseCase = syncUseCase,
        )

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.retry(), result)
    }
}
