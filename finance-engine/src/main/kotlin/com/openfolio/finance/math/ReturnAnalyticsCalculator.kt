package com.openfolio.finance.math

import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class CashflowPoint(
    val date: LocalDate,
    val amount: BigDecimal,
)

data class LoanAmortizationSnapshot(
    val outstandingPrincipal: BigDecimal,
    val totalPrincipalPaid: BigDecimal,
    val totalInterestPaid: BigDecimal,
    val computedMonthlyEmi: BigDecimal,
)

object ReturnAnalyticsCalculator {

    private val TOLERANCE = BigDecimal("1e-7")
    private val X_MIN = BigDecimal("-6.907755") // ~ -99.9% annual return
    private val X_MAX = BigDecimal("4.605170")  // ~ +9,900% annual return
    private val ZERO = BigDecimal.ZERO
    private val ONE = BigDecimal.ONE

    /**
     * Computes annualized XIRR (%) using pure BigDecimal arithmetic.
     * Solves in log-rate space x = ln(1 + r) so (1 + r) = exp(x) is always strictly positive.
     * Returns null when cashflows do not span >= 1 day or lack both inflows and outflows.
     */
    fun calculateXirrPercent(
        cashflows: List<CashflowPoint>,
        asOfDate: LocalDate = LocalDate.now(),
    ): BigDecimal? {
        if (cashflows.size < 2) return null

        val grouped = cashflows
            .filter { it.amount.compareTo(ZERO) != 0 }
            .groupBy { it.date }
            .mapValues { (_, items) -> items.fold(ZERO) { acc, item -> acc.add(item.amount) } }
            .filterValues { it.compareTo(ZERO) != 0 }
            .toSortedMap()

        if (grouped.size < 2) return null
        val minDate = grouped.firstKey()
        val maxDate = grouped.lastKey()
        val spanDays = ChronoUnit.DAYS.between(minDate, maxDate)
        if (spanDays < 1L) return null

        val hasPositive = grouped.values.any { it > ZERO }
        val hasNegative = grouped.values.any { it < ZERO }
        if (!hasPositive || !hasNegative) return null

        val scaleFactor = grouped.values.maxOf { it.abs() }
        if (scaleFactor.compareTo(ZERO) == 0) return null

        val points = grouped.entries.map { (date, amount) ->
            val t = BigDecimal.valueOf(ChronoUnit.DAYS.between(minDate, date))
                .divide(BigDecimalMath.DAYS_IN_YEAR, BigDecimalMath.CALC_CONTEXT)
            val normAmt = amount.divide(scaleFactor, BigDecimalMath.CALC_CONTEXT)
            t to normAmt
        }

        fun npvAndDeriv(x: BigDecimal): Pair<BigDecimal, BigDecimal> {
            var npv = ZERO
            var deriv = ZERO
            for ((t, amt) in points) {
                if (t.compareTo(ZERO) == 0) {
                    npv = npv.add(amt, BigDecimalMath.CALC_CONTEXT)
                } else {
                    val discount = BigDecimalMath.exp(x.multiply(t, BigDecimalMath.CALC_CONTEXT).negate())
                    val term = amt.multiply(discount, BigDecimalMath.CALC_CONTEXT)
                    npv = npv.add(term, BigDecimalMath.CALC_CONTEXT)
                    deriv = deriv.subtract(t.multiply(term, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                }
            }
            return npv to deriv
        }

        val initialGuesses = listOf(
            BigDecimal("0.09531018"), // ~10%
            ZERO,                     // 0%
            BigDecimal("0.22314355"), // ~25%
            BigDecimal("-0.28768207"),// ~-25%
        )

        for (guess in initialGuesses) {
            var x = guess
            for (iter in 0 until 45) {
                val (npv, deriv) = npvAndDeriv(x)
                if (npv.abs() <= TOLERANCE) {
                    return xToPercent(x)
                }
                if (deriv.abs() <= BigDecimal("1e-14")) break
                val step = npv.divide(deriv, BigDecimalMath.CALC_CONTEXT)
                val nextX = x.subtract(step, BigDecimalMath.CALC_CONTEXT)
                if (nextX < X_MIN || nextX > X_MAX) break
                if (step.abs() <= TOLERANCE) {
                    return xToPercent(nextX)
                }
                x = nextX
            }
        }

        // Bracketed bisection fallback across grid points in [X_MIN, X_MAX]
        val sampleGrid = listOf(
            BigDecimal("-4.6"),
            BigDecimal("-2.3"),
            BigDecimal("-1.2"),
            BigDecimal("-0.5"),
            BigDecimal("-0.1"),
            ZERO,
            BigDecimal("0.08"),
            BigDecimal("0.20"),
            BigDecimal("0.40"),
            BigDecimal("0.70"),
            BigDecimal("1.10"),
            BigDecimal("1.80"),
            BigDecimal("2.50"),
            BigDecimal("3.50"),
            X_MAX,
        )
        var prevX = sampleGrid.first()
        var prevNpv = npvAndDeriv(prevX).first
        if (prevNpv.abs() <= TOLERANCE) return xToPercent(prevX)

        for (i in 1 until sampleGrid.size) {
            val curX = sampleGrid[i]
            val curNpv = npvAndDeriv(curX).first
            if (curNpv.abs() <= TOLERANCE) return xToPercent(curX)
            if (prevNpv.signum() != curNpv.signum()) {
                var lo = prevX
                var hi = curX
                var loNpv = prevNpv
                for (b in 0 until 60) {
                    val mid = lo.add(hi, BigDecimalMath.CALC_CONTEXT).divide(BigDecimal("2"), BigDecimalMath.CALC_CONTEXT)
                    val midNpv = npvAndDeriv(mid).first
                    if (midNpv.abs() <= TOLERANCE || hi.subtract(lo).abs() <= TOLERANCE) {
                        return xToPercent(mid)
                    }
                    if (loNpv.signum() == midNpv.signum()) {
                        lo = mid
                        loNpv = midNpv
                    } else {
                        hi = mid
                    }
                }
                return xToPercent(lo.add(hi, BigDecimalMath.CALC_CONTEXT).divide(BigDecimal("2"), BigDecimalMath.CALC_CONTEXT))
            }
            prevX = curX
            prevNpv = curNpv
        }
        return null
    }

    private fun xToPercent(x: BigDecimal): BigDecimal? {
        val r = BigDecimalMath.exp(x).subtract(ONE, BigDecimalMath.CALC_CONTEXT)
        val pct = r.multiply(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
        return pct.setScale(2, RoundingMode.HALF_UP)
    }

    /**
     * Computes annualized CAGR (%) for a single initial investment growing to [endValue].
     */
    fun calculateCagrPercent(
        startValue: BigDecimal,
        endValue: BigDecimal,
        startDate: LocalDate,
        endDate: LocalDate,
    ): BigDecimal? {
        if (startValue <= ZERO || endValue <= ZERO) return null
        val days = ChronoUnit.DAYS.between(startDate, endDate)
        if (days < 1L) return null
        val years = BigDecimal.valueOf(days).divide(BigDecimalMath.DAYS_IN_YEAR, BigDecimalMath.CALC_CONTEXT)
        if (years <= ZERO) return null
        val ratio = endValue.divide(startValue, BigDecimalMath.CALC_CONTEXT)
        val invYears = ONE.divide(years, BigDecimalMath.CALC_CONTEXT)
        val cagr = BigDecimalMath.pow(ratio, invYears).subtract(ONE, BigDecimalMath.CALC_CONTEXT)
        return cagr.multiply(BigDecimalMath.HUNDRED).setScale(2, RoundingMode.HALF_UP)
    }

    /**
     * Computes amortizing term loan balance, interest paid, and principal reduced as of [asOfDate].
     * Combines scheduled EMI amortization with explicit recorded REPAYMENT / SELL / BUY transactions.
     */
    fun calculateLoanAmortization(
        sanctionedPrincipal: BigDecimal,
        annualRatePct: BigDecimal,
        tenureMonths: Int,
        explicitEmi: BigDecimal?,
        startDate: LocalDate,
        transactions: List<EngineTransaction>,
        asOfDate: LocalDate,
    ): LoanAmortizationSnapshot {
        val principal = sanctionedPrincipal.max(ZERO)
        if (principal.compareTo(ZERO) == 0) {
            return LoanAmortizationSnapshot(ZERO, ZERO, ZERO, ZERO)
        }

        val monthlyRate = if (annualRatePct > ZERO) {
            annualRatePct
                .divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
                .divide(BigDecimal("12"), BigDecimalMath.CALC_CONTEXT)
        } else {
            ZERO
        }

        val computedEmi = when {
            explicitEmi != null && explicitEmi > ZERO -> explicitEmi
            tenureMonths <= 0 -> ZERO
            monthlyRate.compareTo(ZERO) == 0 ->
                principal.divide(BigDecimal.valueOf(tenureMonths.toLong()), 2, RoundingMode.HALF_UP)
            else -> {
                val onePlusR = ONE.add(monthlyRate, BigDecimalMath.CALC_CONTEXT)
                val pow = onePlusR.pow(tenureMonths, BigDecimalMath.CALC_CONTEXT)
                val numerator = principal.multiply(monthlyRate, BigDecimalMath.CALC_CONTEXT).multiply(pow, BigDecimalMath.CALC_CONTEXT)
                val denom = pow.subtract(ONE, BigDecimalMath.CALC_CONTEXT)
                if (denom > ZERO) numerator.divide(denom, 2, RoundingMode.HALF_UP) else ZERO
            }
        }

        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt })

        val explicitRepayments = relevantTxns.filter {
            it.type == EngineTransactionType.REPAYMENT || it.type == EngineTransactionType.SELL
        }

        var balance = principal
        var totalInterestPaid = ZERO
        var totalPrincipalPaid = ZERO

        // Apply any additional loan draws after startDate
        for (tx in relevantTxns) {
            if (tx.type == EngineTransactionType.BUY && tx.tradeDate.isAfter(startDate)) {
                balance = balance.add(tx.netAmount)
            }
        }

        val elapsedMonths = if (asOfDate.isAfter(startDate)) {
            ChronoUnit.MONTHS.between(startDate, asOfDate).toInt().coerceAtLeast(0)
        } else {
            0
        }
        val cappedMonths = if (tenureMonths > 0) minOf(elapsedMonths, tenureMonths) else elapsedMonths

        // If user recorded individual EMI/repayment transactions, apply monthly interest + actual payments;
        // otherwise simulate scheduled EMI amortization up to cappedMonths.
        if (explicitRepayments.isNotEmpty()) {
            // Walk month boundaries or repayment events chronologically
            var cursorDate = startDate
            var monthIdx = 0
            for (rep in explicitRepayments) {
                if (balance <= ZERO) break
                val monthsGap = ChronoUnit.MONTHS.between(cursorDate, rep.tradeDate).toInt().coerceAtLeast(0)
                repeat(monthsGap) {
                    if (balance > ZERO) {
                        val interest = balance.multiply(monthlyRate, BigDecimalMath.CALC_CONTEXT)
                        totalInterestPaid = totalInterestPaid.add(interest)
                        balance = balance.add(interest)
                    }
                    monthIdx++
                }
                if (rep.type == EngineTransactionType.REPAYMENT || rep.type == EngineTransactionType.SELL) {
                    val pay = rep.netAmount.min(balance)
                    balance = balance.subtract(pay)
                    totalPrincipalPaid = totalPrincipalPaid.add(pay)
                }
                cursorDate = rep.tradeDate
            }
            // Account for remaining fractional/elapsed months interest if applicable without over-accruing
            if (totalInterestPaid > ZERO) {
                totalPrincipalPaid = (principal.subtract(balance)).max(ZERO)
            }
        } else if (computedEmi > ZERO && cappedMonths > 0) {
            for (m in 1..cappedMonths) {
                if (balance <= ZERO) break
                val interest = balance.multiply(monthlyRate, BigDecimalMath.CALC_CONTEXT)
                val principalComponent = computedEmi.subtract(interest).coerceAtLeastZero().min(balance)
                balance = balance.subtract(principalComponent)
                totalInterestPaid = totalInterestPaid.add(interest)
                totalPrincipalPaid = totalPrincipalPaid.add(principalComponent)
            }
        }

        return LoanAmortizationSnapshot(
            outstandingPrincipal = balance.max(ZERO).setScale(2, RoundingMode.HALF_UP),
            totalPrincipalPaid = totalPrincipalPaid.max(ZERO).setScale(2, RoundingMode.HALF_UP),
            totalInterestPaid = totalInterestPaid.max(ZERO).setScale(2, RoundingMode.HALF_UP),
            computedMonthlyEmi = computedEmi.setScale(2, RoundingMode.HALF_UP),
        )
    }

    private fun BigDecimal.coerceAtLeastZero(): BigDecimal = if (this < ZERO) ZERO else this
}
