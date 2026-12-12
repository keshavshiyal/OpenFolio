package com.openfolio.finance.model

import java.math.BigDecimal
import java.time.LocalDate

enum class EngineAssetClass(
    val displayTitle: String,
    val dashboardGroupLabel: String,
    val isLiability: Boolean = false,
    val isMarketPriced: Boolean = false,
    val isFixedIncome: Boolean = false,
    val isDepreciating: Boolean = false,
    val isTradedInstrument: Boolean = false,
    val defaultLongTermHoldingDays: Long = 365L,
) {
    STOCK("Stocks", "Equity", isMarketPriced = true, isTradedInstrument = true, defaultLongTermHoldingDays = 365L),
    MUTUAL_FUND("Mutual Funds", "Mutual funds", isMarketPriced = true, isTradedInstrument = true, defaultLongTermHoldingDays = 365L),
    BOND("Bonds", "Bonds", isMarketPriced = false, isFixedIncome = true, isTradedInstrument = false, defaultLongTermHoldingDays = 365L),
    SGB("Sovereign Gold Bonds", "SGB", isMarketPriced = true, isTradedInstrument = true, defaultLongTermHoldingDays = 365L),
    FD("Fixed Deposits", "Fixed deposits", isFixedIncome = true, defaultLongTermHoldingDays = 365L),
    RD("Recurring Deposits", "Fixed deposits", isFixedIncome = true, defaultLongTermHoldingDays = 365L),
    PPF("PPF", "Retirement", isFixedIncome = true, defaultLongTermHoldingDays = 365L),
    EPF("EPF / VPF", "Retirement", isFixedIncome = true, defaultLongTermHoldingDays = 365L),
    NPS("NPS", "Retirement", isMarketPriced = true, defaultLongTermHoldingDays = 365L),
    REIT_INVIT("REITs & InvITs", "Real estate", isMarketPriced = true, isTradedInstrument = true, defaultLongTermHoldingDays = 365L),
    INSURANCE("Insurance / ULIP", "Insurance", isMarketPriced = true, defaultLongTermHoldingDays = 365L),
    ESOP_RSU("ESOPs & RSUs", "Equity", isMarketPriced = true, isTradedInstrument = true, defaultLongTermHoldingDays = 730L),
    HOUSE("Real Estate (House)", "Real estate", defaultLongTermHoldingDays = 730L),
    LAND("Real Estate (Land)", "Real estate", defaultLongTermHoldingDays = 730L),
    VEHICLE("Vehicles", "Vehicles", isDepreciating = true, defaultLongTermHoldingDays = 1095L),
    CRYPTO("Crypto", "Crypto", isMarketPriced = true, isTradedInstrument = true, defaultLongTermHoldingDays = 1095L),
    GOLD("Gold", "Gold", isMarketPriced = true, defaultLongTermHoldingDays = 730L),
    COMMODITY("Commodities", "Gold", isMarketPriced = true, defaultLongTermHoldingDays = 730L),
    CASH("Cash", "Cash", defaultLongTermHoldingDays = 365L),
    LOAN("Loans & Mortgages", "Liabilities", isLiability = true, isFixedIncome = true),
    CREDIT_CARD("Credit Cards", "Liabilities", isLiability = true),
    OTHER("Other", "Other", isMarketPriced = false, defaultLongTermHoldingDays = 730L),
}

enum class EngineAssetStatus {
    ACTIVE,
    SOLD,
    MATURED,
    CLOSED,
}

enum class EngineTransactionType {
    BUY,
    SELL,
    DIVIDEND,
    REINVESTMENT,
    INTEREST,
    FEE,
    TAX,
    CHARGE,
    TRANSFER_IN,
    TRANSFER_OUT,
    SPLIT,
    BONUS,
    MERGER,
    VALUATION,
    RETURN_OF_CAPITAL,
    UNIT_DEDUCTION,
    REPAYMENT,
    OTHER,
}

enum class ValuationMethod {
    MARKET_QUOTE,
    VALUATION_SNAPSHOT,
    COST_BASIS_FALLBACK,
    FIXED_INCOME_ACCRUAL,
    BALANCE_LEDGER,
    APPRAISAL,
    DEPRECIATION_MODEL,
    LIABILITY_AMORTIZATION,
}

enum class CompoundingFrequency(val periodsPerYear: Int) {
    DAILY(365),
    MONTHLY(12),
    QUARTERLY(4),
    HALF_YEARLY(2),
    ANNUAL(1),
    SIMPLE(0),
}

enum class DepreciationMethod {
    IDV_SLAB,
    DECLINING_BALANCE,
    STRAIGHT_LINE,
    MANUAL_ONLY,
}

enum class WeightUnit(val gramsPerUnit: BigDecimal) {
    GRAM(BigDecimal.ONE),
    TOLA(BigDecimal("11.6638")),
    OUNCE(BigDecimal("31.1035")),
    SOVEREIGN(BigDecimal("8.0")),
}

enum class CustomValuationMode {
    UNIT_FIFO,
    BALANCE_LEDGER,
    MANUAL_VALUATION,
    FIXED_INCOME,
    DEPRECIATING,
}

enum class TaxTerm {
    SHORT_TERM,
    LONG_TERM,
    VDA_FLAT_30,
    EXEMPT,
    UNKNOWN,
}

enum class MutualFundTaxCategory {
    EQUITY,
    HYBRID_EQUITY_ORIENTED,
    HYBRID_BALANCED,
    DEBT,
    UNKNOWN,
}

enum class FixedIncomeInstrumentType(
    val displayTitle: String,
    val defaultCompounding: CompoundingFrequency,
    val defaultIsCumulative: Boolean,
    val defaultTdsApplicable: Boolean,
) {
    FIXED_DEPOSIT("Fixed Deposit", CompoundingFrequency.QUARTERLY, true, true),
    RECURRING_DEPOSIT("Recurring Deposit", CompoundingFrequency.QUARTERLY, true, true),
    SOVEREIGN_BOND("Sovereign / Govt Bond", CompoundingFrequency.HALF_YEARLY, false, false),
    CORPORATE_DEBENTURE("Corporate Debenture / NCD", CompoundingFrequency.ANNUAL, false, true),
    UNKNOWN("Unclassified Bond", CompoundingFrequency.ANNUAL, false, true),
}

enum class DayCountConvention(val displayTitle: String) {
    ACTUAL_365("Actual/365"),
    THIRTY_360("30/360"),
    ACTUAL_ACTUAL("Actual/Actual"),
}

data class CapitalGainsRule(
    val isEquity: Boolean,
    val categoryLabel: String,
    val longTermThresholdDays: Long,
    val ruleDescription: String,
    val longTermThresholdMonths: Int? = null,
    val isVda: Boolean = false,
    val isProvisional: Boolean = false,
    val ruleVersion: String = "IN_FA_2024",
)

sealed interface AssetParameters {
    data object None : AssetParameters

    data class MutualFund(
        val isDebtOrHybrid: Boolean = false,
        val lockInDays: Long = 0L,
        val exitLoadPct: BigDecimal = BigDecimal.ZERO,
        val longTermHoldingDaysOverride: Long? = null,
        val expectedAnnualReturnPct: BigDecimal = BigDecimal.ZERO,
        val taxCategory: MutualFundTaxCategory? = null,
    ) : AssetParameters {
        fun effectiveTaxCategory(): MutualFundTaxCategory = taxCategory ?: if (isDebtOrHybrid) {
            MutualFundTaxCategory.DEBT
        } else {
            MutualFundTaxCategory.EQUITY
        }
    }

    data class FixedIncome(
        val principal: BigDecimal? = null,
        val annualRatePct: BigDecimal = BigDecimal.ZERO,
        val compounding: CompoundingFrequency = CompoundingFrequency.QUARTERLY,
        val startDate: LocalDate? = null,
        val maturityDate: LocalDate? = null,
        val tenureMonths: Int = 0,
        val isCumulative: Boolean = true,
        val tdsDeducted: BigDecimal = BigDecimal.ZERO,
        val prematurePenaltyPct: BigDecimal = BigDecimal.ZERO,
        val autoRenew: Boolean = false,
        val faceValue: BigDecimal? = null,
        val accruedInterestPaidOnBuy: BigDecimal = BigDecimal.ZERO,
        val instrumentType: FixedIncomeInstrumentType? = null,
        val dayCountConvention: DayCountConvention? = null,
        val tdsRatePct: BigDecimal = BigDecimal.ZERO,
        val isListed: Boolean? = null,
    ) : AssetParameters

    data class SovereignGoldBond(
        val issuePricePerGram: BigDecimal? = null,
        val issueDate: LocalDate? = null,
        val maturityDate: LocalDate? = null,
        val couponRatePct: BigDecimal = BigDecimal("2.5"),
    ) : AssetParameters

    data class ProvidentFund(
        val annualRatePct: BigDecimal = BigDecimal("7.1"),
        val fiscalYearStartMonth: Int = 4,
        val employeeContributionTotal: BigDecimal? = null,
        val employerContributionTotal: BigDecimal? = null,
    ) : AssetParameters

    data class RealEstate(
        val purchasePrice: BigDecimal? = null,
        val purchaseDate: LocalDate? = null,
        val stampDutyAndReg: BigDecimal = BigDecimal.ZERO,
        val improvementCapex: BigDecimal = BigDecimal.ZERO,
        val ownershipPct: BigDecimal = BigDecimal("100"),
        val annualAppreciationPct: BigDecimal = BigDecimal.ZERO,
        val areaValue: BigDecimal? = null,
        val areaUnit: String = "SQ_FT",
        val linkedLoanId: String? = null,
        val snoozeReminderUntil: LocalDate? = null,
    ) : AssetParameters

    data class Vehicle(
        val purchasePrice: BigDecimal? = null,
        val purchaseDate: LocalDate? = null,
        val depreciationMethod: DepreciationMethod = DepreciationMethod.IDV_SLAB,
        val annualDepreciationRatePct: BigDecimal = BigDecimal("15"),
        val salvageFloorPct: BigDecimal = BigDecimal("10"),
        val linkedLoanId: String? = null,
        val snoozeReminderUntil: LocalDate? = null,
    ) : AssetParameters

    data class PreciousMetal(
        val purityFraction: BigDecimal = BigDecimal("0.999"),
        val weightUnit: WeightUnit = WeightUnit.GRAM,
        val makingCharges: BigDecimal = BigDecimal.ZERO,
        val gstPaid: BigDecimal = BigDecimal.ZERO,
    ) : AssetParameters

    data class Liability(
        val sanctionedPrincipal: BigDecimal? = null,
        val annualRatePct: BigDecimal = BigDecimal.ZERO,
        val tenureMonths: Int = 0,
        val emiAmount: BigDecimal? = null,
        val startDate: LocalDate? = null,
        val isRevolving: Boolean = false,
        val linkedAssetId: String? = null,
    ) : AssetParameters

    data class Custom(
        val valuationMode: CustomValuationMode = CustomValuationMode.UNIT_FIFO,
        val annualRatePct: BigDecimal = BigDecimal.ZERO,
        val depreciationRatePct: BigDecimal = BigDecimal("10"),
        val salvageFloorPct: BigDecimal = BigDecimal("10"),
    ) : AssetParameters
}

data class EngineAsset(
    val id: String,
    val assetClass: EngineAssetClass,
    val displayName: String,
    val currency: String = "INR",
    val totalQuantity: BigDecimal = BigDecimal.ZERO,
    val totalInvested: BigDecimal = BigDecimal.ZERO,
    val averageCost: BigDecimal = BigDecimal.ZERO,
    val realizedPnL: BigDecimal = BigDecimal.ZERO,
    val currentPrice: BigDecimal? = null,
    val previousClosePrice: BigDecimal? = null,
    val currentPriceUpdatedAt: Long? = null,
    val currentPriceSource: String? = null,
    val status: EngineAssetStatus = EngineAssetStatus.ACTIVE,
    val parameters: AssetParameters = AssetParameters.None,
)

data class TransferredLotSlice(
    val lotId: String? = null,
    val acquiredDate: LocalDate,
    val originalQuantity: BigDecimal? = null,
    val quantity: BigDecimal,
    val costPerUnit: BigDecimal,
    val sourceTransactionId: String? = null,
    val lockedUntilDate: LocalDate? = null,
    val fxRateToBase: BigDecimal? = null,
)

data class EngineTransaction(
    val id: String,
    val accountId: String = "default_account",
    val assetId: String,
    val type: EngineTransactionType,
    val tradeDate: LocalDate,
    val quantity: BigDecimal? = null,
    val unitPrice: BigDecimal? = null,
    val grossAmount: BigDecimal,
    val fees: BigDecimal = BigDecimal.ZERO,
    val taxes: BigDecimal = BigDecimal.ZERO,
    val netAmount: BigDecimal,
    val currency: String = "INR",
    val fxRate: BigDecimal? = null,
    val baseCurrencyAmount: BigDecimal? = null,
    val isSelfTransfer: Boolean = false,
    val splitRatioOrAllocationFactor: BigDecimal? = null,
    val createdAt: Long = 0L,
    val transferLinkId: String? = null,
    val originalAcquisitionDate: LocalDate? = null,
    val transferredLots: List<TransferredLotSlice> = emptyList(),
    val isIncomplete: Boolean = false,
)

data class EngineValuationPoint(
    val id: String,
    val assetId: String,
    val valuationDate: LocalDate,
    val unitPrice: BigDecimal? = null,
    val previousClosePrice: BigDecimal? = null,
    val totalValue: BigDecimal,
    val currency: String = "INR",
    val source: String = "MANUAL",
    val createdAt: Long = 0L,
)

/**
 * Market quote structure designed for live/periodic market-data fetchers (stocks, MFs, SGBs, crypto, gold).
 */
data class MarketQuote(
    val assetId: String,
    val unitPrice: BigDecimal,
    val previousClosePrice: BigDecimal? = null,
    val currency: String = "INR",
    val fxRateToBase: BigDecimal? = null,
    val previousFxRateToBase: BigDecimal? = null,
    val asOfTimestampMillis: Long? = null,
    val priceDate: LocalDate? = null,
    val source: String = "MANUAL",
)

data class CalculatedLot(
    val id: String,
    val assetId: String,
    val accountId: String,
    val acquiredDate: LocalDate,
    val originalQuantity: BigDecimal,
    val remainingQuantity: BigDecimal,
    val costPerUnit: BigDecimal,
    val sourceTransactionId: String,
    val lockedUntilDate: LocalDate? = null,
    val fxRateToBase: BigDecimal? = null,
)

data class RealizedLotSlice(
    val buyDate: LocalDate,
    val sellDate: LocalDate,
    val quantity: BigDecimal,
    val costPerUnit: BigDecimal,
    val costBasis: BigDecimal,
    val proceeds: BigDecimal,
    val realizedGain: BigDecimal,
    val holdingDays: Long,
    val taxTerm: TaxTerm,
    val taxableGain: BigDecimal = realizedGain,
    val estimatedTax: BigDecimal? = null,
    val taxRuleVersion: String = "",
    val isProvisionalTax: Boolean = false,
)

data class TransactionGainDetail(
    val transactionId: String,
    val realizedGain: BigDecimal,
    val matchedCostBasis: BigDecimal,
    val unmatchedQuantity: BigDecimal = BigDecimal.ZERO,
    val hasUnknownCostBasis: Boolean = false,
    val stcgGain: BigDecimal = BigDecimal.ZERO,
    val ltcgGain: BigDecimal = BigDecimal.ZERO,
    val isSelfTransfer: Boolean = false,
    val lotSlices: List<RealizedLotSlice> = emptyList(),
    val holdingThresholdDays: Long = 365L,
    val isEquityAsset: Boolean = true,
    val taxRuleDescription: String = "",
    val taxableGain: BigDecimal = realizedGain,
    val estimatedTax: BigDecimal? = null,
    val vdaGain: BigDecimal = BigDecimal.ZERO,
    val vdaTaxableGain: BigDecimal = BigDecimal.ZERO,
    val isProvisionalTax: Boolean = false,
    val taxRuleVersion: String = "",
)

enum class XirrStatus {
    CONVERGED,
    MULTIPLE_ROOTS,
    NO_ROOT_OR_INVALID,
    INSUFFICIENT_DATA,
}

data class CostBasisReconciliation(
    val openingCost: BigDecimal = BigDecimal.ZERO,
    val purchasesCost: BigDecimal = BigDecimal.ZERO,
    val transfersInCost: BigDecimal = BigDecimal.ZERO,
    val adjustmentsCost: BigDecimal = BigDecimal.ZERO,
    val disposalsCost: BigDecimal = BigDecimal.ZERO,
    val transfersOutCost: BigDecimal = BigDecimal.ZERO,
    val closingCost: BigDecimal = BigDecimal.ZERO,
    val expectedClosingCost: BigDecimal = BigDecimal.ZERO,
    val discrepancy: BigDecimal = BigDecimal.ZERO,
    val isReconciled: Boolean = true,
)

data class PortfolioReconciliation(
    val totalOpeningCostBase: BigDecimal = BigDecimal.ZERO,
    val totalPurchasesCostBase: BigDecimal = BigDecimal.ZERO,
    val totalDisposalsCostBase: BigDecimal = BigDecimal.ZERO,
    val totalAdjustmentsCostBase: BigDecimal = BigDecimal.ZERO,
    val totalClosingCostBase: BigDecimal = BigDecimal.ZERO,
    val totalAssetCurrentValueBase: BigDecimal = BigDecimal.ZERO,
    val totalReturnFromSummary: BigDecimal = BigDecimal.ZERO,
    val totalReturnFromComponents: BigDecimal = BigDecimal.ZERO,
    val discrepancy: BigDecimal = BigDecimal.ZERO,
    val isReconciled: Boolean = true,
)

data class FxDecomposition(
    val totalUnrealizedBase: BigDecimal,
    val localPriceGainBase: BigDecimal,
    val fxGainBase: BigDecimal,
)

data class AssetValuationSummary(
    val assetId: String,
    val assetClass: EngineAssetClass,
    val valuationMethod: ValuationMethod,
    val isLiability: Boolean,
    val currency: String,
    val fxRateToBase: BigDecimal,
    val totalQuantity: BigDecimal,
    val totalInvested: BigDecimal,
    val totalInvestedBase: BigDecimal,
    val averageCost: BigDecimal,
    val currentUnitPrice: BigDecimal?,
    val currentValue: BigDecimal,
    val currentValueBase: BigDecimal,
    val hasMarketOrAppraisedValue: Boolean,
    val unrealizedPnL: BigDecimal?,
    val unrealizedPnLBase: BigDecimal?,
    val unrealizedPnLPercent: BigDecimal?,
    val dayChangeAmount: BigDecimal?,
    val dayChangeAmountBase: BigDecimal?,
    val dayChangePercent: BigDecimal?,
    val realizedPnL: BigDecimal,
    val realizedPnLBase: BigDecimal,
    val totalIncome: BigDecimal,
    val totalIncomeBase: BigDecimal,
    val totalCharges: BigDecimal,
    val totalChargesBase: BigDecimal,
    val netTotalReturn: BigDecimal,
    val netTotalReturnBase: BigDecimal,
    val netTotalReturnPercent: BigDecimal?,
    val xirrPercent: BigDecimal?,
    val cagrPercent: BigDecimal?,
    val stcgRealized: BigDecimal,
    val ltcgRealized: BigDecimal,
    val accruedInterest: BigDecimal,
    val projectedMaturityValue: BigDecimal?,
    val fxDecomposition: FxDecomposition? = null,
    val priceSource: String? = null,
    val priceUpdatedAt: Long? = null,
    val isPriceStale: Boolean = false,
    val priceAgeHours: Long? = null,
    val needsManualValuationReminder: Boolean = false,
    val daysSinceLastValuation: Long? = null,
    val status: EngineAssetStatus,
    val lots: List<CalculatedLot> = emptyList(),
    val transactionGains: Map<String, TransactionGainDetail> = emptyMap(),
    val unmatchedSellQuantity: BigDecimal = BigDecimal.ZERO,
    val unmatchedSellTransactionIds: Set<String> = emptySet(),
    val hasUnknownCostBasis: Boolean = false,
    val warnings: List<String> = emptyList(),
    val isFxUnresolved: Boolean = false,
    val isProvisional: Boolean = false,
    val hasIncompleteTransactions: Boolean = false,
    val cashIncome: BigDecimal = BigDecimal.ZERO,
    val cashIncomeBase: BigDecimal = BigDecimal.ZERO,
    val capitalizedIncome: BigDecimal = BigDecimal.ZERO,
    val capitalizedIncomeBase: BigDecimal = BigDecimal.ZERO,
    val accruedIncome: BigDecimal = accruedInterest,
    val accruedIncomeBase: BigDecimal = BigDecimal.ZERO,
    val vdaRealized: BigDecimal = BigDecimal.ZERO,
    val vdaTaxableGain: BigDecimal = BigDecimal.ZERO,
    val estimatedTax: BigDecimal? = null,
    val xirrStatus: XirrStatus? = null,
    val transferredOutLotsByTxnId: Map<String, List<TransferredLotSlice>> = emptyMap(),
    val transferredOutLotsByLinkId: Map<String, List<TransferredLotSlice>> = emptyMap(),
    val unlinkedTransferInQuantity: BigDecimal = BigDecimal.ZERO,
    val unlinkedTransferInTransactionIds: Set<String> = emptySet(),
    val reconciliation: CostBasisReconciliation? = null,
)

data class AllocationSlice(
    val label: String,
    val amountBase: BigDecimal,
    val percentage: Int,
)

data class TrajectoryPoint(
    val date: LocalDate,
    val valueBase: BigDecimal,
    val normalized: Float,
)

data class PortfolioTrajectory(
    val period: String,
    val points: List<Float>,
    val detailedPoints: List<TrajectoryPoint>,
    val changePercent: String,
    val isPositive: Boolean,
    val asOf: String,
    val minAmount: BigDecimal,
    val maxAmount: BigDecimal,
    val startLabel: String,
    val endLabel: String,
)

data class PortfolioSummary(
    val baseCurrency: String,
    val totalAssets: BigDecimal,
    val totalInvested: BigDecimal,
    val totalLiabilities: BigDecimal,
    val netWorth: BigDecimal,
    val totalUnrealizedPnL: BigDecimal?,
    val totalUnrealizedPnLPercent: BigDecimal?,
    val totalRealizedPnL: BigDecimal,
    val totalIncome: BigDecimal,
    val totalCharges: BigDecimal,
    val netTotalReturn: BigDecimal,
    val dayChangeAmount: BigDecimal?,
    val dayChangePercent: BigDecimal?,
    val portfolioXirrPercent: BigDecimal?,
    val allocations: List<AllocationSlice>,
    val assetSummaries: Map<String, AssetValuationSummary>,
    val totalCashIncome: BigDecimal = BigDecimal.ZERO,
    val totalCapitalizedIncome: BigDecimal = BigDecimal.ZERO,
    val totalAccruedIncome: BigDecimal = BigDecimal.ZERO,
    val hasUnresolvedFx: Boolean = false,
    val unresolvedFxCurrencies: Set<String> = emptySet(),
    val hasProvisionalData: Boolean = false,
    val warnings: List<String> = emptyList(),
    val reconciliation: PortfolioReconciliation? = null,
)
