package com.openfolio.core.data.remote.market

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Shared FX cross-rate converter so market quotes retrieved in any quote currency (e.g. USD)
 * are always normalized into the holding's ledger currency (`asset.currency`) before valuation.
 *
 * `fxRatesToBase` maps `ISO_CURRENCY -> baseCurrency` (1 unit of key = N units of baseCurrency).
 */
internal object MarketCurrencyConverter {

    fun conversionRate(
        fromCurrency: String,
        toCurrency: String,
        baseCurrency: String,
        fxRatesToBase: Map<String, BigDecimal>,
    ): BigDecimal? {
        val from = fromCurrency.trim().uppercase()
        val to = toCurrency.trim().uppercase()
        val base = baseCurrency.trim().uppercase()
        if (from == to) return BigDecimal.ONE

        val fromToBase = if (from == base) BigDecimal.ONE else fxRatesToBase[from]
        val toToBase = if (to == base) BigDecimal.ONE else fxRatesToBase[to]
        if (fromToBase == null || toToBase == null || fromToBase <= BigDecimal.ZERO || toToBase <= BigDecimal.ZERO) {
            return null
        }
        return fromToBase.divide(toToBase, 8, RoundingMode.HALF_UP)
    }

    fun fxToBase(
        currency: String,
        baseCurrency: String,
        fxRatesToBase: Map<String, BigDecimal>,
    ): BigDecimal {
        val clean = currency.trim().uppercase()
        val cleanBase = baseCurrency.trim().uppercase()
        if (clean == cleanBase) return BigDecimal.ONE
        return fxRatesToBase[clean]?.takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ONE
    }
}
