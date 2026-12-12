package com.openfolio.core.domain.calculator

import com.openfolio.core.data.local.AssetDetailsCodec
import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.core.data.local.entity.AssetEntity
import com.openfolio.core.data.local.entity.AssetStatus
import com.openfolio.core.data.local.entity.AssetValuationEntity
import com.openfolio.core.data.local.entity.FxRateEntity
import com.openfolio.core.data.local.entity.LotEntity
import com.openfolio.core.data.local.entity.TransactionEntity
import com.openfolio.core.data.local.entity.TransactionType
import com.openfolio.finance.model.CalculatedLot
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineAssetStatus
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.EngineValuationPoint
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.NavigableMap
import java.util.TreeMap

fun AssetClass.toEngineAssetClass(): EngineAssetClass = when (this) {
    AssetClass.STOCK -> EngineAssetClass.STOCK
    AssetClass.MUTUAL_FUND -> EngineAssetClass.MUTUAL_FUND
    AssetClass.BOND -> EngineAssetClass.BOND
    AssetClass.SGB -> EngineAssetClass.SGB
    AssetClass.FD -> EngineAssetClass.FD
    AssetClass.RD -> EngineAssetClass.RD
    AssetClass.PPF -> EngineAssetClass.PPF
    AssetClass.EPF -> EngineAssetClass.EPF
    AssetClass.NPS -> EngineAssetClass.NPS
    AssetClass.REIT_INVIT -> EngineAssetClass.REIT_INVIT
    AssetClass.INSURANCE -> EngineAssetClass.INSURANCE
    AssetClass.ESOP_RSU -> EngineAssetClass.ESOP_RSU
    AssetClass.HOUSE -> EngineAssetClass.HOUSE
    AssetClass.LAND -> EngineAssetClass.LAND
    AssetClass.VEHICLE -> EngineAssetClass.VEHICLE
    AssetClass.CRYPTO -> EngineAssetClass.CRYPTO
    AssetClass.GOLD -> EngineAssetClass.GOLD
    AssetClass.COMMODITY -> EngineAssetClass.COMMODITY
    AssetClass.CASH -> EngineAssetClass.CASH
    AssetClass.LOAN -> EngineAssetClass.LOAN
    AssetClass.CREDIT_CARD -> EngineAssetClass.CREDIT_CARD
    AssetClass.OTHER -> EngineAssetClass.OTHER
}

fun EngineAssetClass.toAppAssetClass(): AssetClass = when (this) {
    EngineAssetClass.STOCK -> AssetClass.STOCK
    EngineAssetClass.MUTUAL_FUND -> AssetClass.MUTUAL_FUND
    EngineAssetClass.BOND -> AssetClass.BOND
    EngineAssetClass.SGB -> AssetClass.SGB
    EngineAssetClass.FD -> AssetClass.FD
    EngineAssetClass.RD -> AssetClass.RD
    EngineAssetClass.PPF -> AssetClass.PPF
    EngineAssetClass.EPF -> AssetClass.EPF
    EngineAssetClass.NPS -> AssetClass.NPS
    EngineAssetClass.REIT_INVIT -> AssetClass.REIT_INVIT
    EngineAssetClass.INSURANCE -> AssetClass.INSURANCE
    EngineAssetClass.ESOP_RSU -> AssetClass.ESOP_RSU
    EngineAssetClass.HOUSE -> AssetClass.HOUSE
    EngineAssetClass.LAND -> AssetClass.LAND
    EngineAssetClass.VEHICLE -> AssetClass.VEHICLE
    EngineAssetClass.CRYPTO -> AssetClass.CRYPTO
    EngineAssetClass.GOLD -> AssetClass.GOLD
    EngineAssetClass.COMMODITY -> AssetClass.COMMODITY
    EngineAssetClass.CASH -> AssetClass.CASH
    EngineAssetClass.LOAN -> AssetClass.LOAN
    EngineAssetClass.CREDIT_CARD -> AssetClass.CREDIT_CARD
    EngineAssetClass.OTHER -> AssetClass.OTHER
}

fun AssetStatus.toEngineStatus(): EngineAssetStatus = when (this) {
    AssetStatus.ACTIVE -> EngineAssetStatus.ACTIVE
    AssetStatus.SOLD -> EngineAssetStatus.SOLD
    AssetStatus.MATURED -> EngineAssetStatus.MATURED
    AssetStatus.CLOSED -> EngineAssetStatus.CLOSED
}

fun EngineAssetStatus.toAppStatus(): AssetStatus = when (this) {
    EngineAssetStatus.ACTIVE -> AssetStatus.ACTIVE
    EngineAssetStatus.SOLD -> AssetStatus.SOLD
    EngineAssetStatus.MATURED -> AssetStatus.MATURED
    EngineAssetStatus.CLOSED -> AssetStatus.CLOSED
}

fun TransactionType.toEngineTransactionType(): EngineTransactionType = when (this) {
    TransactionType.BUY -> EngineTransactionType.BUY
    TransactionType.SELL -> EngineTransactionType.SELL
    TransactionType.DIVIDEND -> EngineTransactionType.DIVIDEND
    TransactionType.REINVESTMENT -> EngineTransactionType.REINVESTMENT
    TransactionType.INTEREST -> EngineTransactionType.INTEREST
    TransactionType.FEE -> EngineTransactionType.FEE
    TransactionType.TAX -> EngineTransactionType.TAX
    TransactionType.CHARGE -> EngineTransactionType.CHARGE
    TransactionType.TRANSFER_IN -> EngineTransactionType.TRANSFER_IN
    TransactionType.TRANSFER_OUT -> EngineTransactionType.TRANSFER_OUT
    TransactionType.SPLIT -> EngineTransactionType.SPLIT
    TransactionType.BONUS -> EngineTransactionType.BONUS
    TransactionType.MERGER -> EngineTransactionType.MERGER
    TransactionType.VALUATION -> EngineTransactionType.VALUATION
    TransactionType.RETURN_OF_CAPITAL -> EngineTransactionType.RETURN_OF_CAPITAL
    TransactionType.UNIT_DEDUCTION -> EngineTransactionType.UNIT_DEDUCTION
    TransactionType.REPAYMENT -> EngineTransactionType.REPAYMENT
    TransactionType.OTHER -> EngineTransactionType.OTHER
}

fun AssetEntity.toEngineAsset(): EngineAsset = EngineAsset(
    id = id,
    assetClass = assetClass.toEngineAssetClass(),
    displayName = displayName,
    currency = currency,
    totalQuantity = totalQuantity,
    totalInvested = totalInvested,
    averageCost = averageCost,
    realizedPnL = realizedPnL,
    currentPrice = currentPrice,
    previousClosePrice = previousClosePrice,
    currentPriceUpdatedAt = currentPriceUpdatedAt,
    currentPriceSource = currentPriceSource,
    status = status.toEngineStatus(),
    parameters = AssetDetailsCodec.decode(assetClass, detailsJson),
)

fun TransactionEntity.toEngineTransaction(): EngineTransaction = EngineTransaction(
    id = id,
    accountId = accountId,
    assetId = assetId,
    type = type.toEngineTransactionType(),
    tradeDate = tradeDate,
    quantity = quantity,
    unitPrice = unitPrice,
    grossAmount = grossAmount,
    fees = fees ?: BigDecimal.ZERO,
    taxes = taxes ?: BigDecimal.ZERO,
    netAmount = netAmount,
    currency = currency,
    fxRate = fxRate,
    baseCurrencyAmount = baseCurrencyAmount,
    isSelfTransfer = type == TransactionType.TRANSFER_OUT ||
        (type == TransactionType.TRANSFER_IN && (!transferLinkId.isNullOrBlank() || netAmount.compareTo(BigDecimal.ZERO) == 0)),
    splitRatioOrAllocationFactor = splitRatioOrAllocationFactor,
    createdAt = createdAt,
    transferLinkId = transferLinkId,
    originalAcquisitionDate = originalAcquisitionDate,
    isIncomplete = isIncomplete,
)

fun AssetValuationEntity.toEngineValuationPoint(): EngineValuationPoint = EngineValuationPoint(
    id = id,
    assetId = assetId,
    valuationDate = valuationDate,
    unitPrice = unitPrice,
    previousClosePrice = previousClosePrice,
    totalValue = totalValue,
    currency = currency,
    source = source,
    createdAt = createdAt,
)

fun CalculatedLot.toLotEntity(): LotEntity = LotEntity(
    id = id,
    assetId = assetId,
    acquiredDate = acquiredDate,
    originalQuantity = originalQuantity,
    remainingQuantity = remainingQuantity,
    costPerUnit = costPerUnit,
    sourceTransactionId = sourceTransactionId,
    accountId = accountId,
    lockedUntilDate = lockedUntilDate,
)

fun List<FxRateEntity>.buildFxRateMap(baseCurrency: String): Map<String, BigDecimal> {
    val target = baseCurrency.trim().uppercase()
    val result = mutableMapOf<String, BigDecimal>()
    result[target] = BigDecimal.ONE
    val ordered = sortedWith(compareByDescending<FxRateEntity> { it.rateDate }.thenByDescending { it.createdAt })
    for (entry in ordered) {
        val from = entry.fromCurrency.trim().uppercase()
        val to = entry.toCurrency.trim().uppercase()
        if (entry.rate <= BigDecimal.ZERO) continue
        if (to == target && from !in result) {
            result[from] = entry.rate
        } else if (from == target && to !in result) {
            result[to] = BigDecimal.ONE.divide(entry.rate, 12, RoundingMode.HALF_UP)
        }
    }
    return result
}

fun List<FxRateEntity>.buildHistoricalFxRateMap(baseCurrency: String): Map<String, NavigableMap<LocalDate, BigDecimal>> {
    val target = baseCurrency.trim().uppercase()
    val result = mutableMapOf<String, TreeMap<LocalDate, BigDecimal>>()
    val ordered = sortedWith(compareBy<FxRateEntity> { it.rateDate }.thenBy { it.createdAt })
    for (entry in ordered) {
        val from = entry.fromCurrency.trim().uppercase()
        val to = entry.toCurrency.trim().uppercase()
        if (entry.rate <= BigDecimal.ZERO) continue
        if (to == target && from != target) {
            result.getOrPut(from) { TreeMap() }[entry.rateDate] = entry.rate
        } else if (from == target && to != target) {
            result.getOrPut(to) { TreeMap() }[entry.rateDate] = BigDecimal.ONE.divide(entry.rate, 12, RoundingMode.HALF_UP)
        }
    }
    return result
}
