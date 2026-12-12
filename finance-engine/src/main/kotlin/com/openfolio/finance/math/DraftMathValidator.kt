package com.openfolio.finance.math

import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.EngineTransactionType
import java.math.BigDecimal

/**
 * Asset-class-aware validation for imported / AI-extracted draft transactions.
 * Avoids false math warnings on non-unitized assets (FD, RD, PPF, Cash, House, Vehicle, Loans)
 * and jewellery making-charge premiums, while separating gross vs net and fees/taxes.
 */
object DraftMathValidator {

    private val UNIT_MULTIPLICATIVE_TYPES = setOf(
        EngineTransactionType.BUY,
        EngineTransactionType.SELL,
        EngineTransactionType.REINVESTMENT,
        EngineTransactionType.TRANSFER_IN,
        EngineTransactionType.TRANSFER_OUT,
    )

    private val NON_UNITIZED_CLASSES = setOf(
        EngineAssetClass.FD,
        EngineAssetClass.RD,
        EngineAssetClass.PPF,
        EngineAssetClass.EPF,
        EngineAssetClass.CASH,
        EngineAssetClass.HOUSE,
        EngineAssetClass.LAND,
        EngineAssetClass.VEHICLE,
        EngineAssetClass.LOAN,
        EngineAssetClass.CREDIT_CARD,
    )

    fun hasMathMismatch(
        assetClass: EngineAssetClass,
        transactionType: EngineTransactionType,
        quantityRaw: String,
        priceRaw: String,
        netAmountRaw: String,
        feesRaw: String = "0",
        taxesRaw: String = "0",
        grossAmountRaw: String? = null,
    ): Boolean {
        if (transactionType !in UNIT_MULTIPLICATIVE_TYPES) return false
        if (assetClass in NON_UNITIZED_CLASSES) return false

        val qty = parseFinancialBigDecimal(quantityRaw)?.abs() ?: return true
        val price = parseFinancialBigDecimal(priceRaw)?.abs() ?: return true
        val net = parseFinancialBigDecimal(netAmountRaw)?.abs() ?: return true
        val fees = parseFinancialBigDecimal(feesRaw)?.abs() ?: BigDecimal.ZERO
        val taxes = parseFinancialBigDecimal(taxesRaw)?.abs() ?: BigDecimal.ZERO
        val explicitGross = parseFinancialBigDecimal(grossAmountRaw)?.abs()

        // For unitized BUY/SELL/REINVESTMENT, missing/zero quantity when amount > 0 is incomplete
        if (transactionType in setOf(EngineTransactionType.BUY, EngineTransactionType.SELL, EngineTransactionType.REINVESTMENT)) {
            if (qty <= BigDecimal.ZERO && net > BigDecimal.ZERO) return true
            if (net <= BigDecimal.ZERO && qty > BigDecimal.ZERO && price > BigDecimal.ZERO) return true
        }

        if (qty <= BigDecimal.ZERO || price <= BigDecimal.ZERO || net <= BigDecimal.ZERO) {
            return false
        }

        val expectedGross = qty.multiply(price)
        val charges = fees.add(taxes)
        val expectedNet = when (transactionType) {
            EngineTransactionType.SELL, EngineTransactionType.TRANSFER_OUT ->
                expectedGross.subtract(charges).max(BigDecimal.ZERO)
            else -> expectedGross.add(charges)
        }

        // Physical gold/commodities often carry 3% GST + 8-25% making charges
        val tolerancePct = when (assetClass) {
            EngineAssetClass.GOLD, EngineAssetClass.COMMODITY -> BigDecimal("0.35")
            else -> BigDecimal("0.05")
        }
        val tolerance = maxOf(BigDecimal("1.00"), expectedGross.multiply(tolerancePct))

        if (explicitGross != null && explicitGross > BigDecimal.ZERO) {
            if (expectedGross.subtract(explicitGross).abs() > tolerance) return true
        }
        return expectedNet.subtract(net).abs() > tolerance
    }

    fun isIncompleteUnitizedTransaction(
        assetClass: EngineAssetClass,
        transactionType: EngineTransactionType,
        quantityRaw: String,
        priceRaw: String,
        netAmountRaw: String,
    ): Boolean {
        if (assetClass in NON_UNITIZED_CLASSES) return false
        if (transactionType !in UNIT_MULTIPLICATIVE_TYPES) return false
        val qty = parseFinancialBigDecimal(quantityRaw)?.abs()
        val price = parseFinancialBigDecimal(priceRaw)?.abs()
        val net = parseFinancialBigDecimal(netAmountRaw)?.abs()

        return when (transactionType) {
            EngineTransactionType.TRANSFER_IN, EngineTransactionType.TRANSFER_OUT ->
                qty == null || qty <= BigDecimal.ZERO
            else -> (qty == null || qty <= BigDecimal.ZERO) ||
                ((price == null || price <= BigDecimal.ZERO) && (net == null || net <= BigDecimal.ZERO)) ||
                (net == null || net <= BigDecimal.ZERO)
        }
    }

    fun isFlaggedForReview(
        confidence: Int,
        assetClass: EngineAssetClass,
        transactionType: EngineTransactionType,
        quantityRaw: String,
        priceRaw: String,
        netAmountRaw: String,
        lowConfidenceThreshold: Int = 80,
        feesRaw: String = "0",
        taxesRaw: String = "0",
        grossAmountRaw: String? = null,
        splitFactorRaw: String = "",
    ): Boolean {
        if (confidence < lowConfidenceThreshold) return true
        if (transactionType in setOf(EngineTransactionType.SPLIT, EngineTransactionType.BONUS, EngineTransactionType.MERGER)) {
            val factor = parseFinancialBigDecimal(splitFactorRaw)
            val qty = parseFinancialBigDecimal(quantityRaw)?.abs()
            if ((factor == null || factor <= BigDecimal.ZERO) && (qty == null || qty <= BigDecimal.ZERO)) {
                return true
            }
        }
        if (isIncompleteUnitizedTransaction(assetClass, transactionType, quantityRaw, priceRaw, netAmountRaw)) return true
        return hasMathMismatch(
            assetClass = assetClass,
            transactionType = transactionType,
            quantityRaw = quantityRaw,
            priceRaw = priceRaw,
            netAmountRaw = netAmountRaw,
            feesRaw = feesRaw,
            taxesRaw = taxesRaw,
            grossAmountRaw = grossAmountRaw,
        )
    }

    fun parseFinancialBigDecimal(raw: String?): BigDecimal? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val unwrapped = if (trimmed.startsWith("(") && trimmed.endsWith(")") && trimmed.length > 2) {
            "-${trimmed.substring(1, trimmed.length - 1)}"
        } else {
            trimmed
        }
        val cleaned = unwrapped.replace(Regex("[,₹$€£\\s]+"), "")
        if (cleaned.isBlank() ||
            cleaned.equals("NaN", ignoreCase = true) ||
            cleaned.equals("Infinity", ignoreCase = true) ||
            cleaned.equals("-Infinity", ignoreCase = true) ||
            cleaned.equals("+Infinity", ignoreCase = true)
        ) {
            return null
        }
        return runCatching { BigDecimal(cleaned) }.getOrNull()
    }
}
