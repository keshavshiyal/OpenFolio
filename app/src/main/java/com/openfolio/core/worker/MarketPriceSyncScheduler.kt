package com.openfolio.core.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

interface MarketPriceSyncScheduler {
    fun schedulePeriodicSync(intervalHours: Int, wifiOnly: Boolean)

    fun cancelPeriodicSync()

    fun enqueueImmediateSync(forceRefresh: Boolean = true)
}

@Singleton
class WorkManagerMarketPriceSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : MarketPriceSyncScheduler {

    override fun schedulePeriodicSync(intervalHours: Int, wifiOnly: Boolean) {
        val request = buildPeriodicSyncRequest(intervalHours, wifiOnly)
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    override fun cancelPeriodicSync() {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
        }
    }

    override fun enqueueImmediateSync(forceRefresh: Boolean) {
        val request = buildImmediateSyncRequest(forceRefresh)
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        const val UNIQUE_PERIODIC_WORK_NAME = "openfolio_market_price_sync_periodic"
        const val UNIQUE_IMMEDIATE_WORK_NAME = "openfolio_market_price_sync_immediate"
        const val TAG_MARKET_SYNC = "openfolio_market_sync"

        internal fun buildPeriodicSyncRequest(
            intervalHours: Int,
            wifiOnly: Boolean,
        ): PeriodicWorkRequest {
            val safeHours = intervalHours.coerceIn(1, 24).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            return PeriodicWorkRequestBuilder<MarketPriceSyncWorker>(
                repeatInterval = safeHours,
                repeatIntervalTimeUnit = TimeUnit.HOURS,
                flexTimeInterval = 30L,
                flexTimeIntervalUnit = TimeUnit.MINUTES,
            )
                .setConstraints(constraints)
                .setInputData(workDataOf(MarketPriceSyncWorker.KEY_FORCE_REFRESH to false))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.MINUTES)
                .addTag(TAG_MARKET_SYNC)
                .build()
        }

        internal fun buildImmediateSyncRequest(forceRefresh: Boolean): OneTimeWorkRequest {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            return OneTimeWorkRequestBuilder<MarketPriceSyncWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(MarketPriceSyncWorker.KEY_FORCE_REFRESH to forceRefresh))
                .addTag(TAG_MARKET_SYNC)
                .build()
        }
    }
}
