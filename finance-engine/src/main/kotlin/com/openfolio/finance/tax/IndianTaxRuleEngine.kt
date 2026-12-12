package com.openfolio.finance.tax

import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.CapitalGainsRule
import com.openfolio.finance.model.EngineAsset
import com.openfolio.finance.model.EngineAssetClass
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.MutualFundTaxCategory
import com.openfolio.finance.model.TaxTerm
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class LotTaxEvaluation(
    val taxTerm: TaxTerm,
    val taxableGain: BigDecimal,
    val estimatedTax: BigDecimal?,
    val isEquity: Boolean,
    val holdingMonthsThreshold: Int?,
    val holdingDaysThreshold: Long,
    val ruleVersion: String,
    val ruleDescription: String,
    val isProvisional: Boolean = false,
)

/**
 * Date-aware, versioned Indian Income Tax capital-gains and VDA classification engine.
 * Implements exact calendar-month holding-period boundaries (`sellDate.isAfter(buyDate.plusMonths(N))`),
 * Finance Act (No. 2) 2024 effective 23 Jul 2024, Section 50AA (debt MFs >= 1 Apr 2023 & unlisted bonds >= 23 Jul 2024),
 * and Section 115BBH (VDA/Crypto 30% flat, no loss set-off).
 */
object IndianTaxRuleEngine {

    val FINANCE_ACT_2024_DATE: LocalDate = LocalDate.of(2024, 7, 23)
    val SECTION_50AA_MF_CUTOFF: LocalDate = LocalDate.of(2023, 4, 1)
    val SECTION_115BBH_VDA_DATE: LocalDate = LocalDate.of(2022, 4, 1)

    private val RATE_10_PCT = BigDecimal("0.10")
    private val RATE_12_5_PCT = BigDecimal("0.125")
    private val RATE_15_PCT = BigDecimal("0.15")
    private val RATE_20_PCT = BigDecimal("0.20")
    private val RATE_30_PCT = BigDecimal("0.30")

    fun isHeldMoreThanMonths(
        buyDate: LocalDate,
        sellDate: LocalDate,
        months: Int,
    ): Boolean {
        if (!sellDate.isAfter(buyDate)) return false
        return sellDate.isAfter(buyDate.plusMonths(months.toLong()))
    }

    fun evaluateSlice(
        asset: EngineAsset,
        buyDate: LocalDate,
        sellDate: LocalDate,
        realizedGain: BigDecimal,
        resolvedBondType: FixedIncomeInstrumentType? = null,
    ): LotTaxEvaluation {
        val isPostFA24 = !sellDate.isBefore(FINANCE_ACT_2024_DATE)
        val ruleVersion = if (isPostFA24) "IN_FA2_2024" else "IN_PRE_FA2_2024"
        val holdingDays = ChronoUnit.DAYS.between(buyDate, sellDate).coerceAtLeast(0L)

        return when (asset.assetClass) {
            EngineAssetClass.CRYPTO -> {
                if (!sellDate.isBefore(SECTION_115BBH_VDA_DATE)) {
                    val taxable = realizedGain.max(BigDecimal.ZERO)
                    val tax = taxable.multiply(RATE_30_PCT).setScale(2, RoundingMode.HALF_UP)
                    LotTaxEvaluation(
                        taxTerm = TaxTerm.VDA_FLAT_30,
                        taxableGain = taxable,
                        estimatedTax = tax,
                        isEquity = false,
                        holdingMonthsThreshold = null,
                        holdingDaysThreshold = Long.MAX_VALUE,
                        ruleVersion = "IN_SEC_115BBH_2022",
                        ruleDescription = "VDA / Crypto (Sec 115BBH: 30% flat, no loss offset)",
                        isProvisional = false,
                    )
                } else {
                    val isLong = isHeldMoreThanMonths(buyDate, sellDate, 36)
                    val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                    LotTaxEvaluation(
                        taxTerm = term,
                        taxableGain = realizedGain,
                        estimatedTax = if (isLong && realizedGain > BigDecimal.ZERO) {
                            realizedGain.multiply(RATE_20_PCT).setScale(2, RoundingMode.HALF_UP)
                        } else if (realizedGain <= BigDecimal.ZERO) BigDecimal.ZERO else null,
                        isEquity = false,
                        holdingMonthsThreshold = 36,
                        holdingDaysThreshold = 1095L,
                        ruleVersion = "IN_PRE_115BBH",
                        ruleDescription = "Crypto Pre-Apr 2022 (>36m LTCG)",
                    )
                }
            }

            EngineAssetClass.STOCK -> evaluateListedEquity(realizedGain, buyDate, sellDate, isPostFA24, ruleVersion, "Listed Equity")

            EngineAssetClass.MUTUAL_FUND -> {
                val mf = asset.parameters as? AssetParameters.MutualFund
                val overrideDays = mf?.longTermHoldingDaysOverride
                val category = mf?.effectiveTaxCategory() ?: MutualFundTaxCategory.EQUITY
                if (overrideDays != null && overrideDays > 0L) {
                    val isLong = holdingDays >= overrideDays
                    val isEq = category == MutualFundTaxCategory.EQUITY || category == MutualFundTaxCategory.HYBRID_EQUITY_ORIENTED
                    val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                    val estTax = computeCapitalGainsTax(realizedGain, term, isEq, isPostFA24)
                    LotTaxEvaluation(
                        taxTerm = term,
                        taxableGain = realizedGain,
                        estimatedTax = estTax,
                        isEquity = isEq,
                        holdingMonthsThreshold = null,
                        holdingDaysThreshold = overrideDays,
                        ruleVersion = ruleVersion,
                        ruleDescription = "Mutual Fund (Custom ${overrideDays}d override)",
                    )
                } else {
                    when (category) {
                        MutualFundTaxCategory.EQUITY,
                        MutualFundTaxCategory.HYBRID_EQUITY_ORIENTED,
                        -> {
                            val label = if (category == MutualFundTaxCategory.HYBRID_EQUITY_ORIENTED) {
                                "Equity-Oriented Hybrid MF (>=65% Equity)"
                            } else {
                                "Equity MF"
                            }
                            evaluateListedEquity(realizedGain, buyDate, sellDate, isPostFA24, ruleVersion, label)
                        }

                        MutualFundTaxCategory.HYBRID_BALANCED -> {
                            val months = if (isPostFA24) 24 else 36
                            val isLong = isHeldMoreThanMonths(buyDate, sellDate, months)
                            val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                            val estTax = computeCapitalGainsTax(realizedGain, term, isEquity = false, isPostFA24 = isPostFA24)
                            LotTaxEvaluation(
                                taxTerm = term,
                                taxableGain = realizedGain,
                                estimatedTax = estTax,
                                isEquity = false,
                                holdingMonthsThreshold = months,
                                holdingDaysThreshold = months * 30L,
                                ruleVersion = ruleVersion,
                                ruleDescription = "Balanced Hybrid MF (35-65% Eq, >${months}m LTCG)",
                            )
                        }

                        MutualFundTaxCategory.DEBT -> {
                            if (!buyDate.isBefore(SECTION_50AA_MF_CUTOFF)) {
                                LotTaxEvaluation(
                                    taxTerm = TaxTerm.SHORT_TERM,
                                    taxableGain = realizedGain,
                                    estimatedTax = if (realizedGain <= BigDecimal.ZERO) BigDecimal.ZERO else null,
                                    isEquity = false,
                                    holdingMonthsThreshold = null,
                                    holdingDaysThreshold = Long.MAX_VALUE,
                                    ruleVersion = "IN_SEC_50AA_2023",
                                    ruleDescription = "Debt MF acq >=1 Apr 2023 (Sec 50AA: Always STCG at slab)",
                                )
                            } else {
                                val months = if (isPostFA24) 24 else 36
                                val isLong = isHeldMoreThanMonths(buyDate, sellDate, months)
                                val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                                LotTaxEvaluation(
                                    taxTerm = term,
                                    taxableGain = realizedGain,
                                    estimatedTax = computeCapitalGainsTax(realizedGain, term, isEquity = false, isPostFA24 = isPostFA24),
                                    isEquity = false,
                                    holdingMonthsThreshold = months,
                                    holdingDaysThreshold = months * 30L,
                                    ruleVersion = ruleVersion,
                                    ruleDescription = "Debt MF acq <1 Apr 2023 (>${months}m LTCG)",
                                )
                            }
                        }

                        MutualFundTaxCategory.UNKNOWN -> LotTaxEvaluation(
                            taxTerm = TaxTerm.UNKNOWN,
                            taxableGain = realizedGain,
                            estimatedTax = null,
                            isEquity = false,
                            holdingMonthsThreshold = null,
                            holdingDaysThreshold = Long.MAX_VALUE,
                            ruleVersion = ruleVersion,
                            ruleDescription = "Unclassified MF — classify Equity vs Hybrid vs Debt",
                            isProvisional = true,
                        )
                    }
                }
            }

            EngineAssetClass.REIT_INVIT -> {
                val months = if (isPostFA24) 12 else 36
                val isLong = isHeldMoreThanMonths(buyDate, sellDate, months)
                val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                val estTax = computeCapitalGainsTax(realizedGain, term, isEquity = true, isPostFA24 = isPostFA24)
                LotTaxEvaluation(
                    taxTerm = term,
                    taxableGain = realizedGain,
                    estimatedTax = estTax,
                    isEquity = false,
                    holdingMonthsThreshold = months,
                    holdingDaysThreshold = months * 30L,
                    ruleVersion = ruleVersion,
                    ruleDescription = "Listed REIT / InvIT (>${months}m LTCG)",
                )
            }

            EngineAssetClass.SGB -> {
                val sgb = asset.parameters as? AssetParameters.SovereignGoldBond
                val isMatured = sgb?.maturityDate != null && !sellDate.isBefore(sgb.maturityDate)
                if (isMatured) {
                    LotTaxEvaluation(
                        taxTerm = TaxTerm.EXEMPT,
                        taxableGain = BigDecimal.ZERO,
                        estimatedTax = BigDecimal.ZERO,
                        isEquity = false,
                        holdingMonthsThreshold = null,
                        holdingDaysThreshold = Long.MAX_VALUE,
                        ruleVersion = "IN_SEC_47_VIIC",
                        ruleDescription = "Sovereign Gold Bond Maturity Redemption (Exempt u/s 47(viic))",
                    )
                } else {
                    val months = if (isPostFA24) 12 else 36
                    val isLong = isHeldMoreThanMonths(buyDate, sellDate, months)
                    val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                    LotTaxEvaluation(
                        taxTerm = term,
                        taxableGain = realizedGain,
                        estimatedTax = computeCapitalGainsTax(realizedGain, term, isEquity = false, isPostFA24 = isPostFA24),
                        isEquity = false,
                        holdingMonthsThreshold = months,
                        holdingDaysThreshold = months * 30L,
                        ruleVersion = ruleVersion,
                        ruleDescription = "SGB Secondary Transfer (>${months}m LTCG; Maturity Exempt)",
                    )
                }
            }

            EngineAssetClass.BOND -> {
                val fi = asset.parameters as? AssetParameters.FixedIncome
                val instType = resolvedBondType ?: fi?.instrumentType ?: FixedIncomeInstrumentType.UNKNOWN
                when (instType) {
                    FixedIncomeInstrumentType.UNKNOWN -> LotTaxEvaluation(
                        taxTerm = TaxTerm.UNKNOWN,
                        taxableGain = realizedGain,
                        estimatedTax = null,
                        isEquity = false,
                        holdingMonthsThreshold = null,
                        holdingDaysThreshold = Long.MAX_VALUE,
                        ruleVersion = ruleVersion,
                        ruleDescription = "Unclassified Bond (Provisional — classify Sovereign vs Corporate)",
                        isProvisional = true,
                    )

                    FixedIncomeInstrumentType.SOVEREIGN_BOND -> {
                        val isLong = isHeldMoreThanMonths(buyDate, sellDate, 12)
                        val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                        val ltcgRate = if (isPostFA24) RATE_12_5_PCT else RATE_10_PCT
                        val estTax = when {
                            realizedGain <= BigDecimal.ZERO -> BigDecimal.ZERO
                            term == TaxTerm.LONG_TERM -> realizedGain.multiply(ltcgRate).setScale(2, RoundingMode.HALF_UP)
                            else -> null
                        }
                        LotTaxEvaluation(
                            taxTerm = term,
                            taxableGain = realizedGain,
                            estimatedTax = estTax,
                            isEquity = false,
                            holdingMonthsThreshold = 12,
                            holdingDaysThreshold = 365L,
                            ruleVersion = ruleVersion,
                            ruleDescription = "Sovereign / Govt Bond (>12m LTCG)",
                        )
                    }

                    else -> {
                        val listed = fi?.isListed
                        when (listed) {
                            true -> {
                                val isLong = isHeldMoreThanMonths(buyDate, sellDate, 12)
                                val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                                val ltcgRate = if (isPostFA24) RATE_12_5_PCT else RATE_10_PCT
                                val estTax = when {
                                    realizedGain <= BigDecimal.ZERO -> BigDecimal.ZERO
                                    term == TaxTerm.LONG_TERM -> realizedGain.multiply(ltcgRate).setScale(2, RoundingMode.HALF_UP)
                                    else -> null
                                }
                                LotTaxEvaluation(
                                    taxTerm = term,
                                    taxableGain = realizedGain,
                                    estimatedTax = estTax,
                                    isEquity = false,
                                    holdingMonthsThreshold = 12,
                                    holdingDaysThreshold = 365L,
                                    ruleVersion = ruleVersion,
                                    ruleDescription = "Listed Debenture / Bond (>12m LTCG)",
                                )
                            }
                            false -> {
                                if (isPostFA24) {
                                    LotTaxEvaluation(
                                        taxTerm = TaxTerm.SHORT_TERM,
                                        taxableGain = realizedGain,
                                        estimatedTax = if (realizedGain <= BigDecimal.ZERO) BigDecimal.ZERO else null,
                                        isEquity = false,
                                        holdingMonthsThreshold = null,
                                        holdingDaysThreshold = Long.MAX_VALUE,
                                        ruleVersion = "IN_SEC_50AA_2024",
                                        ruleDescription = "Unlisted Debenture / NCD (Sec 50AA: Always STCG)",
                                    )
                                } else {
                                    val isLong = isHeldMoreThanMonths(buyDate, sellDate, 36)
                                    val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                                    LotTaxEvaluation(
                                        taxTerm = term,
                                        taxableGain = realizedGain,
                                        estimatedTax = computeCapitalGainsTax(realizedGain, term, isEquity = false, isPostFA24 = false),
                                        isEquity = false,
                                        holdingMonthsThreshold = 36,
                                        holdingDaysThreshold = 1095L,
                                        ruleVersion = ruleVersion,
                                        ruleDescription = "Unlisted Debenture Pre-23 Jul 2024 (>36m LTCG)",
                                    )
                                }
                            }
                            null -> LotTaxEvaluation(
                                taxTerm = TaxTerm.UNKNOWN,
                                taxableGain = realizedGain,
                                estimatedTax = null,
                                isEquity = false,
                                holdingMonthsThreshold = null,
                                holdingDaysThreshold = Long.MAX_VALUE,
                                ruleVersion = ruleVersion,
                                ruleDescription = "Bond listing status unknown (Provisional — specify Listed vs Unlisted)",
                                isProvisional = true,
                            )
                        }
                    }
                }
            }

            EngineAssetClass.GOLD, EngineAssetClass.COMMODITY -> {
                val months = if (isPostFA24) 24 else 36
                val isLong = isHeldMoreThanMonths(buyDate, sellDate, months)
                val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                LotTaxEvaluation(
                    taxTerm = term,
                    taxableGain = realizedGain,
                    estimatedTax = computeCapitalGainsTax(realizedGain, term, isEquity = false, isPostFA24 = isPostFA24),
                    isEquity = false,
                    holdingMonthsThreshold = months,
                    holdingDaysThreshold = months * 30L,
                    ruleVersion = ruleVersion,
                    ruleDescription = "Gold / Commodity (>${months}m LTCG)",
                )
            }

            EngineAssetClass.HOUSE, EngineAssetClass.LAND, EngineAssetClass.ESOP_RSU -> {
                val isLong = isHeldMoreThanMonths(buyDate, sellDate, 24)
                val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                val label = if (asset.assetClass == EngineAssetClass.ESOP_RSU) {
                    "ESOP / RSU / Unlisted Equity (>24m LTCG)"
                } else {
                    "Real Estate (>24m LTCG)"
                }
                LotTaxEvaluation(
                    taxTerm = term,
                    taxableGain = realizedGain,
                    estimatedTax = computeCapitalGainsTax(realizedGain, term, isEquity = false, isPostFA24 = isPostFA24),
                    isEquity = false,
                    holdingMonthsThreshold = 24,
                    holdingDaysThreshold = 730L,
                    ruleVersion = ruleVersion,
                    ruleDescription = label,
                )
            }

            else -> {
                val months = if (isPostFA24) 24 else 36
                val isLong = isHeldMoreThanMonths(buyDate, sellDate, months)
                val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
                LotTaxEvaluation(
                    taxTerm = term,
                    taxableGain = realizedGain,
                    estimatedTax = computeCapitalGainsTax(realizedGain, term, isEquity = false, isPostFA24 = isPostFA24),
                    isEquity = false,
                    holdingMonthsThreshold = months,
                    holdingDaysThreshold = months * 30L,
                    ruleVersion = ruleVersion,
                    ruleDescription = "Other Capital Asset (>${months}m LTCG)",
                )
            }
        }
    }

    fun resolveSummaryRule(
        asset: EngineAsset,
        asOfDate: LocalDate = LocalDate.now(),
        resolvedBondType: FixedIncomeInstrumentType? = null,
    ): CapitalGainsRule {
        val sampleEval = evaluateSlice(
            asset = asset,
            buyDate = asOfDate.minusYears(4),
            sellDate = asOfDate,
            realizedGain = BigDecimal.ONE,
            resolvedBondType = resolvedBondType,
        )
        return CapitalGainsRule(
            isEquity = sampleEval.isEquity,
            categoryLabel = when {
                sampleEval.isVdaOrCrypto(asset) -> "VDA"
                sampleEval.isEquity -> "Equity"
                else -> "Non-Equity"
            },
            longTermThresholdDays = sampleEval.holdingDaysThreshold,
            ruleDescription = sampleEval.ruleDescription,
            longTermThresholdMonths = sampleEval.holdingMonthsThreshold,
            isVda = asset.assetClass == EngineAssetClass.CRYPTO,
            isProvisional = sampleEval.isProvisional,
            ruleVersion = sampleEval.ruleVersion,
        )
    }

    private fun LotTaxEvaluation.isVdaOrCrypto(asset: EngineAsset): Boolean =
        asset.assetClass == EngineAssetClass.CRYPTO && taxTerm == TaxTerm.VDA_FLAT_30

    private fun evaluateListedEquity(
        realizedGain: BigDecimal,
        buyDate: LocalDate,
        sellDate: LocalDate,
        isPostFA24: Boolean,
        ruleVersion: String,
        label: String,
    ): LotTaxEvaluation {
        val isLong = isHeldMoreThanMonths(buyDate, sellDate, 12)
        val term = if (isLong) TaxTerm.LONG_TERM else TaxTerm.SHORT_TERM
        val estTax = computeCapitalGainsTax(realizedGain, term, isEquity = true, isPostFA24 = isPostFA24)
        return LotTaxEvaluation(
            taxTerm = term,
            taxableGain = realizedGain,
            estimatedTax = estTax,
            isEquity = true,
            holdingMonthsThreshold = 12,
            holdingDaysThreshold = 365L,
            ruleVersion = ruleVersion,
            ruleDescription = "$label (>12m LTCG)",
        )
    }

    private fun computeCapitalGainsTax(
        gain: BigDecimal,
        term: TaxTerm,
        isEquity: Boolean,
        isPostFA24: Boolean,
    ): BigDecimal? {
        if (gain <= BigDecimal.ZERO) return BigDecimal.ZERO
        return when (term) {
            TaxTerm.EXEMPT -> BigDecimal.ZERO
            TaxTerm.VDA_FLAT_30 -> gain.multiply(RATE_30_PCT).setScale(2, RoundingMode.HALF_UP)
            TaxTerm.LONG_TERM -> {
                val rate = when {
                    isPostFA24 -> RATE_12_5_PCT
                    isEquity -> RATE_10_PCT
                    else -> RATE_20_PCT
                }
                gain.multiply(rate).setScale(2, RoundingMode.HALF_UP)
            }
            TaxTerm.SHORT_TERM -> {
                if (isEquity) {
                    val rate = if (isPostFA24) RATE_20_PCT else RATE_15_PCT
                    gain.multiply(rate).setScale(2, RoundingMode.HALF_UP)
                } else {
                    null // Taxed at individual's marginal slab rate
                }
            }
            TaxTerm.UNKNOWN -> null
        }
    }
}
