package com.openfolio.core.domain.market

import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Market-hours & cooldown policy to prevent unnecessary background battery drain and API 429s
 * when exchanges or AMFI NAV feeds are closed.
 */
object MarketSchedulePolicy {

    private val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
    private val UTC_ZONE: ZoneId = ZoneId.of("UTC")
    private val NSE_OPEN: LocalTime = LocalTime.of(9, 0)
    private val NSE_CLOSE_BUFFER: LocalTime = LocalTime.of(15, 45)
    private val AMFI_PUBLISH_TIME: LocalTime = LocalTime.of(21, 30)

    fun shouldFetchAsset(
        asset: AssetEntity,
        forceRefresh: Boolean,
        syncIntervalHours: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (forceRefresh) return true
        val lastUpdated = asset.currentPriceUpdatedAt
        if (asset.currentPrice == null || lastUpdated == null || lastUpdated <= 0L) {
            return true
        }
        val ageMillis = (nowMillis - lastUpdated).coerceAtLeast(0L)
        val intervalMillis = syncIntervalHours.coerceAtLeast(1).toLong() * 3_600_000L

        return when (asset.assetClass) {
            AssetClass.CRYPTO -> ageMillis >= intervalMillis

            AssetClass.MUTUAL_FUND -> {
                val nowIst = Instant.ofEpochMilli(nowMillis).atZone(IST_ZONE)
                val updatedIst = Instant.ofEpochMilli(lastUpdated).atZone(IST_ZONE)
                val latestNavRelease = latestWeekdayTimeBoundary(nowIst, AMFI_PUBLISH_TIME)
                updatedIst.isBefore(latestNavRelease)
            }

            AssetClass.STOCK,
            AssetClass.REIT_INVIT,
            AssetClass.ESOP_RSU,
            AssetClass.SGB,
            AssetClass.BOND,
            -> {
                if (asset.currency.equals("INR", ignoreCase = true)) {
                    val nowIst = Instant.ofEpochMilli(nowMillis).atZone(IST_ZONE)
                    val updatedIst = Instant.ofEpochMilli(lastUpdated).atZone(IST_ZONE)
                    val isNseTradingWindow = nowIst.dayOfWeek !in WEEKEND &&
                        !nowIst.toLocalTime().isBefore(NSE_OPEN) &&
                        !nowIst.toLocalTime().isAfter(NSE_CLOSE_BUFFER)
                    if (isNseTradingWindow) {
                        ageMillis >= intervalMillis
                    } else {
                        val lastClose = latestWeekdayTimeBoundary(nowIst, NSE_CLOSE_BUFFER)
                        updatedIst.isBefore(lastClose)
                    }
                } else {
                    val nowUtc = Instant.ofEpochMilli(nowMillis).atZone(UTC_ZONE)
                    val updatedUtc = Instant.ofEpochMilli(lastUpdated).atZone(UTC_ZONE)
                    if (nowUtc.dayOfWeek in WEEKEND) {
                        val fridayClose = latestWeekdayTimeBoundary(nowUtc, LocalTime.of(21, 15))
                        updatedUtc.isBefore(fridayClose)
                    } else {
                        ageMillis >= intervalMillis
                    }
                }
            }

            AssetClass.GOLD,
            AssetClass.COMMODITY,
            -> ageMillis >= intervalMillis

            else -> false
        }
    }

    private fun latestWeekdayTimeBoundary(
        now: ZonedDateTime,
        cutoff: LocalTime,
    ): ZonedDateTime {
        var date = now.toLocalDate()
        if (date.dayOfWeek !in WEEKEND && now.toLocalTime().isBefore(cutoff)) {
            date = date.minusDays(1)
        }
        while (date.dayOfWeek in WEEKEND) {
            date = date.minusDays(1)
        }
        return date.atTime(cutoff).atZone(now.zone)
    }

    private val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
}
