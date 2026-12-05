package com.openfolio.core.worker

import androidx.work.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketPriceSyncSchedulerTest {

    @Test
    fun periodicSyncRequestRespectsWifiOnlyAndBatteryNotLowConstraints() {
        val wifiRequest = WorkManagerMarketPriceSyncScheduler.buildPeriodicSyncRequest(
            intervalHours = 6,
            wifiOnly = true,
        )
        assertEquals(NetworkType.UNMETERED, wifiRequest.workSpec.constraints.requiredNetworkType)
        assertTrue(wifiRequest.workSpec.constraints.requiresBatteryNotLow())
        assertFalse(wifiRequest.workSpec.input.getBoolean(MarketPriceSyncWorker.KEY_FORCE_REFRESH, true))

        val anyNetworkRequest = WorkManagerMarketPriceSyncScheduler.buildPeriodicSyncRequest(
            intervalHours = 4,
            wifiOnly = false,
        )
        assertEquals(NetworkType.CONNECTED, anyNetworkRequest.workSpec.constraints.requiredNetworkType)
    }

    @Test
    fun immediateSyncRequestSetsForceRefreshAndConnectedNetwork() {
        val req = WorkManagerMarketPriceSyncScheduler.buildImmediateSyncRequest(forceRefresh = true)
        assertEquals(NetworkType.CONNECTED, req.workSpec.constraints.requiredNetworkType)
        assertTrue(req.workSpec.input.getBoolean(MarketPriceSyncWorker.KEY_FORCE_REFRESH, false))
    }
}
