package com.openfolio.core.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.openfolio.core.data.local.DatabasePassphraseProvider
import com.openfolio.core.data.repository.SettingsRepository
import com.openfolio.core.domain.market.AssetPriceError
import com.openfolio.core.domain.market.MarketPriceSyncUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class MarketPriceSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val databasePassphraseProvider: DatabasePassphraseProvider,
    private val settingsRepository: SettingsRepository,
    private val marketPriceSyncUseCase: MarketPriceSyncUseCase,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        // Guard SQLCipher database access before opening Room in background
        if (!databasePassphraseProvider.isDatabaseReady()) {
            return Result.success()
        }

        val forceRefresh = inputData.getBoolean(KEY_FORCE_REFRESH, false)
        if (!forceRefresh && !settingsRepository.getAutoPriceSyncEnabled()) {
            return Result.success()
        }

        return try {
            val summary = marketPriceSyncUseCase.syncPortfolioPrices(forceRefresh = forceRefresh)
            val onlyTransientNetworkFailures = summary.updatedCount == 0 &&
                summary.errors.isNotEmpty() &&
                summary.errors.all { it is AssetPriceError.NetworkError }

            if (summary.wasOfflineOrSkipped && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else if (onlyTransientNetworkFailures && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_FORCE_REFRESH = "force_refresh"
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}
