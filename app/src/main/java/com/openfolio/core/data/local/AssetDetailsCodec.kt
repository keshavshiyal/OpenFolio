package com.openfolio.core.data.local

import com.openfolio.core.data.local.entity.AssetClass
import com.openfolio.finance.model.AssetParameters
import com.openfolio.finance.model.CompoundingFrequency
import com.openfolio.finance.model.CustomValuationMode
import com.openfolio.finance.model.DayCountConvention
import com.openfolio.finance.model.DepreciationMethod
import com.openfolio.finance.model.FixedIncomeInstrumentType
import com.openfolio.finance.model.MutualFundTaxCategory
import com.openfolio.finance.model.WeightUnit
import java.math.BigDecimal
import java.time.LocalDate
import org.json.JSONObject

/**
 * Dependency-free typed codec over [org.json.JSONObject] for `AssetEntity.detailsJson`.
 */
object AssetDetailsCodec {

    fun decode(assetClass: AssetClass, detailsJson: String): AssetParameters {
        val obj = runCatching { JSONObject(detailsJson.ifBlank { "{}" }) }.getOrNull()
            ?: return defaultForClass(assetClass)

        if (obj.length() == 0) return defaultForClass(assetClass)

        return when (assetClass) {
            AssetClass.MUTUAL_FUND, AssetClass.NPS, AssetClass.INSURANCE -> AssetParameters.MutualFund(
                isDebtOrHybrid = obj.optBoolean("isDebtOrHybrid", false),
                lockInDays = obj.optLong("lockInDays", 0L),
                exitLoadPct = obj.optBigDecimal("exitLoadPct") ?: BigDecimal.ZERO,
                longTermHoldingDaysOverride = obj.optLong("longTermHoldingDaysOverride", -1L).takeIf { it > 0L },
                expectedAnnualReturnPct = obj.optBigDecimal("expectedAnnualReturnPct") ?: BigDecimal.ZERO,
                taxCategory = obj.optEnum<MutualFundTaxCategory>("taxCategory"),
            )
            AssetClass.FD, AssetClass.RD, AssetClass.BOND -> {
                val instType = obj.optEnum<FixedIncomeInstrumentType>("instrumentType")
                val defaultCompounding = instType?.defaultCompounding ?: CompoundingFrequency.QUARTERLY
                val defaultCumulative = instType?.defaultIsCumulative ?: (assetClass != AssetClass.BOND)
                AssetParameters.FixedIncome(
                    principal = obj.optBigDecimal("principal"),
                    annualRatePct = obj.optBigDecimal("annualRatePct") ?: BigDecimal.ZERO,
                    compounding = obj.optEnum<CompoundingFrequency>("compounding") ?: defaultCompounding,
                    startDate = obj.optLocalDate("startDate"),
                    maturityDate = obj.optLocalDate("maturityDate"),
                    tenureMonths = obj.optInt("tenureMonths", 0),
                    isCumulative = obj.optBoolean("isCumulative", defaultCumulative),
                    tdsDeducted = obj.optBigDecimal("tdsDeducted") ?: BigDecimal.ZERO,
                    prematurePenaltyPct = obj.optBigDecimal("prematurePenaltyPct") ?: BigDecimal.ZERO,
                    autoRenew = obj.optBoolean("autoRenew", false),
                    faceValue = obj.optBigDecimal("faceValue"),
                    accruedInterestPaidOnBuy = obj.optBigDecimal("accruedInterestPaidOnBuy") ?: BigDecimal.ZERO,
                    instrumentType = instType,
                    dayCountConvention = obj.optEnum<DayCountConvention>("dayCountConvention"),
                    tdsRatePct = obj.optBigDecimal("tdsRatePct") ?: BigDecimal.ZERO,
                    isListed = if (obj.has("isListed")) obj.optBoolean("isListed") else null,
                )
            }
            AssetClass.SGB -> AssetParameters.SovereignGoldBond(
                issuePricePerGram = obj.optBigDecimal("issuePricePerGram"),
                issueDate = obj.optLocalDate("issueDate"),
                maturityDate = obj.optLocalDate("maturityDate"),
                couponRatePct = obj.optBigDecimal("couponRatePct") ?: BigDecimal("2.5"),
            )
            AssetClass.PPF, AssetClass.EPF -> AssetParameters.ProvidentFund(
                annualRatePct = obj.optBigDecimal("annualRatePct")
                    ?: if (assetClass == AssetClass.EPF) BigDecimal("8.25") else BigDecimal("7.1"),
                fiscalYearStartMonth = obj.optInt("fiscalYearStartMonth", 4),
                employeeContributionTotal = obj.optBigDecimal("employeeContributionTotal"),
                employerContributionTotal = obj.optBigDecimal("employerContributionTotal"),
            )
            AssetClass.HOUSE, AssetClass.LAND -> AssetParameters.RealEstate(
                purchasePrice = obj.optBigDecimal("purchasePrice"),
                purchaseDate = obj.optLocalDate("purchaseDate"),
                stampDutyAndReg = obj.optBigDecimal("stampDutyAndReg") ?: BigDecimal.ZERO,
                improvementCapex = obj.optBigDecimal("improvementCapex") ?: BigDecimal.ZERO,
                ownershipPct = obj.optBigDecimal("ownershipPct") ?: BigDecimal("100"),
                annualAppreciationPct = obj.optBigDecimal("annualAppreciationPct") ?: BigDecimal.ZERO,
                areaValue = obj.optBigDecimal("areaValue"),
                areaUnit = obj.optString("areaUnit", "SQ_FT").ifBlank { "SQ_FT" },
                linkedLoanId = obj.optString("linkedLoanId", "").takeIf(String::isNotBlank),
                snoozeReminderUntil = obj.optLocalDate("snoozeReminderUntil"),
            )
            AssetClass.VEHICLE -> AssetParameters.Vehicle(
                purchasePrice = obj.optBigDecimal("purchasePrice"),
                purchaseDate = obj.optLocalDate("purchaseDate"),
                depreciationMethod = obj.optEnum<DepreciationMethod>("depreciationMethod") ?: DepreciationMethod.IDV_SLAB,
                annualDepreciationRatePct = obj.optBigDecimal("annualDepreciationRatePct") ?: BigDecimal("15"),
                salvageFloorPct = obj.optBigDecimal("salvageFloorPct") ?: BigDecimal("10"),
                linkedLoanId = obj.optString("linkedLoanId", "").takeIf(String::isNotBlank),
                snoozeReminderUntil = obj.optLocalDate("snoozeReminderUntil"),
            )
            AssetClass.GOLD, AssetClass.COMMODITY -> AssetParameters.PreciousMetal(
                purityFraction = obj.optBigDecimal("purityFraction") ?: BigDecimal("0.999"),
                weightUnit = obj.optEnum<WeightUnit>("weightUnit") ?: WeightUnit.GRAM,
                makingCharges = obj.optBigDecimal("makingCharges") ?: BigDecimal.ZERO,
                gstPaid = obj.optBigDecimal("gstPaid") ?: BigDecimal.ZERO,
            )
            AssetClass.LOAN, AssetClass.CREDIT_CARD -> AssetParameters.Liability(
                sanctionedPrincipal = obj.optBigDecimal("sanctionedPrincipal"),
                annualRatePct = obj.optBigDecimal("annualRatePct") ?: BigDecimal.ZERO,
                tenureMonths = obj.optInt("tenureMonths", 0),
                emiAmount = obj.optBigDecimal("emiAmount"),
                startDate = obj.optLocalDate("startDate"),
                isRevolving = obj.optBoolean("isRevolving", assetClass == AssetClass.CREDIT_CARD),
                linkedAssetId = obj.optString("linkedAssetId", "").takeIf(String::isNotBlank),
            )
            AssetClass.OTHER -> AssetParameters.Custom(
                valuationMode = obj.optEnum<CustomValuationMode>("valuationMode") ?: CustomValuationMode.UNIT_FIFO,
                annualRatePct = obj.optBigDecimal("annualRatePct") ?: BigDecimal.ZERO,
                depreciationRatePct = obj.optBigDecimal("depreciationRatePct") ?: BigDecimal("10"),
                salvageFloorPct = obj.optBigDecimal("salvageFloorPct") ?: BigDecimal("10"),
            )
            else -> AssetParameters.None
        }
    }

    fun encode(parameters: AssetParameters): String {
        val obj = JSONObject()
        when (parameters) {
            AssetParameters.None -> return "{}"
            is AssetParameters.MutualFund -> {
                obj.put("isDebtOrHybrid", parameters.isDebtOrHybrid)
                parameters.taxCategory?.let { obj.put("taxCategory", it.name) }
                if (parameters.lockInDays > 0L) obj.put("lockInDays", parameters.lockInDays)
                if (parameters.exitLoadPct > BigDecimal.ZERO) obj.put("exitLoadPct", parameters.exitLoadPct.toPlainString())
                parameters.longTermHoldingDaysOverride?.let { obj.put("longTermHoldingDaysOverride", it) }
                if (parameters.expectedAnnualReturnPct > BigDecimal.ZERO) {
                    obj.put("expectedAnnualReturnPct", parameters.expectedAnnualReturnPct.toPlainString())
                }
            }
            is AssetParameters.FixedIncome -> {
                parameters.principal?.let { obj.put("principal", it.toPlainString()) }
                obj.put("annualRatePct", parameters.annualRatePct.toPlainString())
                obj.put("compounding", parameters.compounding.name)
                parameters.startDate?.let { obj.put("startDate", it.toString()) }
                parameters.maturityDate?.let { obj.put("maturityDate", it.toString()) }
                if (parameters.tenureMonths > 0) obj.put("tenureMonths", parameters.tenureMonths)
                obj.put("isCumulative", parameters.isCumulative)
                if (parameters.tdsDeducted > BigDecimal.ZERO) obj.put("tdsDeducted", parameters.tdsDeducted.toPlainString())
                if (parameters.prematurePenaltyPct > BigDecimal.ZERO) obj.put("prematurePenaltyPct", parameters.prematurePenaltyPct.toPlainString())
                obj.put("autoRenew", parameters.autoRenew)
                parameters.faceValue?.let { obj.put("faceValue", it.toPlainString()) }
                if (parameters.accruedInterestPaidOnBuy > BigDecimal.ZERO) {
                    obj.put("accruedInterestPaidOnBuy", parameters.accruedInterestPaidOnBuy.toPlainString())
                }
                parameters.instrumentType?.let { obj.put("instrumentType", it.name) }
                parameters.dayCountConvention?.let { obj.put("dayCountConvention", it.name) }
                if (parameters.tdsRatePct > BigDecimal.ZERO) {
                    obj.put("tdsRatePct", parameters.tdsRatePct.toPlainString())
                }
                parameters.isListed?.let { obj.put("isListed", it) }
            }
            is AssetParameters.SovereignGoldBond -> {
                parameters.issuePricePerGram?.let { obj.put("issuePricePerGram", it.toPlainString()) }
                parameters.issueDate?.let { obj.put("issueDate", it.toString()) }
                parameters.maturityDate?.let { obj.put("maturityDate", it.toString()) }
                obj.put("couponRatePct", parameters.couponRatePct.toPlainString())
            }
            is AssetParameters.ProvidentFund -> {
                obj.put("annualRatePct", parameters.annualRatePct.toPlainString())
                obj.put("fiscalYearStartMonth", parameters.fiscalYearStartMonth)
                parameters.employeeContributionTotal?.let { obj.put("employeeContributionTotal", it.toPlainString()) }
                parameters.employerContributionTotal?.let { obj.put("employerContributionTotal", it.toPlainString()) }
            }
            is AssetParameters.RealEstate -> {
                parameters.purchasePrice?.let { obj.put("purchasePrice", it.toPlainString()) }
                parameters.purchaseDate?.let { obj.put("purchaseDate", it.toString()) }
                if (parameters.stampDutyAndReg > BigDecimal.ZERO) obj.put("stampDutyAndReg", parameters.stampDutyAndReg.toPlainString())
                if (parameters.improvementCapex > BigDecimal.ZERO) obj.put("improvementCapex", parameters.improvementCapex.toPlainString())
                obj.put("ownershipPct", parameters.ownershipPct.toPlainString())
                if (parameters.annualAppreciationPct > BigDecimal.ZERO) {
                    obj.put("annualAppreciationPct", parameters.annualAppreciationPct.toPlainString())
                }
                parameters.areaValue?.let { obj.put("areaValue", it.toPlainString()) }
                obj.put("areaUnit", parameters.areaUnit)
                parameters.linkedLoanId?.let { obj.put("linkedLoanId", it) }
                parameters.snoozeReminderUntil?.let { obj.put("snoozeReminderUntil", it.toString()) }
            }
            is AssetParameters.Vehicle -> {
                parameters.purchasePrice?.let { obj.put("purchasePrice", it.toPlainString()) }
                parameters.purchaseDate?.let { obj.put("purchaseDate", it.toString()) }
                obj.put("depreciationMethod", parameters.depreciationMethod.name)
                obj.put("annualDepreciationRatePct", parameters.annualDepreciationRatePct.toPlainString())
                obj.put("salvageFloorPct", parameters.salvageFloorPct.toPlainString())
                parameters.linkedLoanId?.let { obj.put("linkedLoanId", it) }
                parameters.snoozeReminderUntil?.let { obj.put("snoozeReminderUntil", it.toString()) }
            }
            is AssetParameters.PreciousMetal -> {
                obj.put("purityFraction", parameters.purityFraction.toPlainString())
                obj.put("weightUnit", parameters.weightUnit.name)
                if (parameters.makingCharges > BigDecimal.ZERO) obj.put("makingCharges", parameters.makingCharges.toPlainString())
                if (parameters.gstPaid > BigDecimal.ZERO) obj.put("gstPaid", parameters.gstPaid.toPlainString())
            }
            is AssetParameters.Liability -> {
                parameters.sanctionedPrincipal?.let { obj.put("sanctionedPrincipal", it.toPlainString()) }
                obj.put("annualRatePct", parameters.annualRatePct.toPlainString())
                obj.put("tenureMonths", parameters.tenureMonths)
                parameters.emiAmount?.let { obj.put("emiAmount", it.toPlainString()) }
                parameters.startDate?.let { obj.put("startDate", it.toString()) }
                obj.put("isRevolving", parameters.isRevolving)
                parameters.linkedAssetId?.let { obj.put("linkedAssetId", it) }
            }
            is AssetParameters.Custom -> {
                obj.put("valuationMode", parameters.valuationMode.name)
                obj.put("annualRatePct", parameters.annualRatePct.toPlainString())
                obj.put("depreciationRatePct", parameters.depreciationRatePct.toPlainString())
                obj.put("salvageFloorPct", parameters.salvageFloorPct.toPlainString())
            }
        }
        return obj.toString()
    }

    private fun defaultForClass(assetClass: AssetClass): AssetParameters = when (assetClass) {
        AssetClass.FD, AssetClass.RD -> AssetParameters.FixedIncome(isCumulative = true)
        AssetClass.BOND -> AssetParameters.FixedIncome(isCumulative = false)
        AssetClass.PPF -> AssetParameters.ProvidentFund(annualRatePct = BigDecimal("7.1"))
        AssetClass.EPF -> AssetParameters.ProvidentFund(annualRatePct = BigDecimal("8.25"))
        AssetClass.VEHICLE -> AssetParameters.Vehicle()
        AssetClass.SGB -> AssetParameters.SovereignGoldBond()
        AssetClass.GOLD, AssetClass.COMMODITY -> AssetParameters.PreciousMetal()
        AssetClass.HOUSE, AssetClass.LAND -> AssetParameters.RealEstate()
        AssetClass.LOAN -> AssetParameters.Liability(isRevolving = false)
        AssetClass.CREDIT_CARD -> AssetParameters.Liability(isRevolving = true)
        AssetClass.NPS, AssetClass.INSURANCE -> AssetParameters.MutualFund()
        AssetClass.OTHER -> AssetParameters.Custom()
        else -> AssetParameters.None
    }

    private fun JSONObject.optBigDecimal(key: String): BigDecimal? =
        optString(key, "").trim().takeIf(String::isNotBlank)?.let {
            runCatching { BigDecimal(it.replace(",", "")) }.getOrNull()
        }

    private fun JSONObject.optLocalDate(key: String): LocalDate? =
        optString(key, "").trim().takeIf(String::isNotBlank)?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }

    private inline fun <reified T : Enum<T>> JSONObject.optEnum(key: String): T? =
        optString(key, "").trim().takeIf(String::isNotBlank)?.let { raw ->
            runCatching { enumValueOf<T>(raw.uppercase()) }.getOrNull()
        }
}
