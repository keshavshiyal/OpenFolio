package com.openfolio.finance.math

import com.openfolio.finance.model.DayCountConvention
import com.openfolio.finance.model.EngineTransaction
import com.openfolio.finance.model.EngineTransactionType
import com.openfolio.finance.model.XirrStatus
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class CashflowPoint(
    val date: LocalDate,
    val amount: BigDecimal,
)

data class XirrResult(
    val ratePercent: BigDecimal?,
    val status: XirrStatus,
    val candidateRatesPercent: List<BigDecimal> = emptyList(),
    val residualNpv: BigDecimal? = null,
)

data class LoanAmortizationSnapshot(
    val outstandingPrincipal: BigDecimal,
    val totalPrincipalPaid: BigDecimal,
    val totalInterestPaid: BigDecimal,
    val computedMonthlyEmi: BigDecimal,
    val accruedInterest: BigDecimal = BigDecimal.ZERO,
    val totalPayoffBalance: BigDecimal = outstandingPrincipal,
    val totalInterestAccrued: BigDecimal = totalInterestPaid,
)

object ReturnAnalyticsCalculator {

    private val TOLERANCE = BigDecimal("1e-9")
    private val NPV_RESIDUAL_TOLERANCE = BigDecimal("1e-6")
    private val ROOT_DEDUP_TOLERANCE = BigDecimal("1e-4")
    private val X_MIN = BigDecimal("-6.907755") // ~ -99.9% annual return
    private val X_MAX = BigDecimal("9.210340")  // ~ +999,900% annual return (safely handles short-term irregular cashflows)
    private val ZERO = BigDecimal.ZERO
    private val ONE = BigDecimal.ONE

    /**
     * Computes annualized XIRR (%) using pure BigDecimal arithmetic.
     * Excludes future cash flows after [asOfDate], detects multiple IRR roots, and validates
     * convergence via residual NPV. Returns null when ambiguous (multiple roots) or invalid.
     */
    fun calculateXirrPercent(
        cashflows: List<CashflowPoint>,
        asOfDate: LocalDate = LocalDate.now(),
    ): BigDecimal? = calculateXirrDetailed(cashflows, asOfDate).ratePercent

    fun calculateXirrDetailed(
        cashflows: List<CashflowPoint>,
        asOfDate: LocalDate = LocalDate.now(),
    ): XirrResult {
        val eligible = cashflows.filter { !it.date.isAfter(asOfDate) && it.amount.compareTo(ZERO) != 0 }
        if (eligible.size < 2) {
            return XirrResult(null, XirrStatus.INSUFFICIENT_DATA)
        }

        val grouped = eligible
            .groupBy { it.date }
            .mapValues { (_, items) -> items.fold(ZERO) { acc, item -> acc.add(item.amount) } }
            .filterValues { it.compareTo(ZERO) != 0 }
            .toSortedMap()

        if (grouped.size < 2) {
            return XirrResult(null, XirrStatus.INSUFFICIENT_DATA)
        }
        val minDate = grouped.firstKey()
        val maxDate = grouped.lastKey()
        val spanDays = ChronoUnit.DAYS.between(minDate, maxDate)
        if (spanDays < 1L) {
            return XirrResult(null, XirrStatus.INSUFFICIENT_DATA)
        }

        val hasPositive = grouped.values.any { it > ZERO }
        val hasNegative = grouped.values.any { it < ZERO }
        if (!hasPositive || !hasNegative) {
            return XirrResult(null, XirrStatus.NO_ROOT_OR_INVALID)
        }

        val scaleFactor = grouped.values.maxOf { it.abs() }
        if (scaleFactor.compareTo(ZERO) == 0) {
            return XirrResult(null, XirrStatus.NO_ROOT_OR_INVALID)
        }

        val points = grouped.entries.map { (date, amount) ->
            val t = BigDecimal.valueOf(ChronoUnit.DAYS.between(minDate, date))
                .divide(BigDecimalMath.DAYS_IN_YEAR, BigDecimalMath.CALC_CONTEXT)
            val normAmt = amount.divide(scaleFactor, BigDecimalMath.CALC_CONTEXT)
            t to normAmt
        }
        val maxT = points.maxOf { it.first }
        // Bound x so x * maxT stays within [-50, 50] for numerical stability of exp(-x*t)
        val effectiveXMin = if (maxT > ONE) {
            maxOf(X_MIN, BigDecimal("-50").divide(maxT, BigDecimalMath.CALC_CONTEXT))
        } else X_MIN
        val effectiveXMax = if (maxT > ONE) {
            minOf(X_MAX, BigDecimal("50").divide(maxT, BigDecimalMath.CALC_CONTEXT))
        } else X_MAX

        fun npvAndDeriv(x: BigDecimal): Pair<BigDecimal, BigDecimal> {
            var npv = ZERO
            var deriv = ZERO
            for ((t, amt) in points) {
                if (t.compareTo(ZERO) == 0) {
                    npv = npv.add(amt, BigDecimalMath.CALC_CONTEXT)
                } else {
                    val exponent = x.multiply(t, BigDecimalMath.CALC_CONTEXT).negate()
                    val discount = BigDecimalMath.exp(exponent)
                    val term = amt.multiply(discount, BigDecimalMath.CALC_CONTEXT)
                    npv = npv.add(term, BigDecimalMath.CALC_CONTEXT)
                    deriv = deriv.subtract(t.multiply(term, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
                }
            }
            return npv to deriv
        }

        val grid = buildSearchGrid(effectiveXMin, effectiveXMax)
        val convergedRoots = mutableListOf<BigDecimal>()

        fun recordRootIfValid(candidateX: BigDecimal) {
            val (resNpv, _) = npvAndDeriv(candidateX)
            if (resNpv.abs() <= NPV_RESIDUAL_TOLERANCE) {
                if (convergedRoots.none { it.subtract(candidateX).abs() <= ROOT_DEDUP_TOLERANCE }) {
                    convergedRoots.add(candidateX)
                }
            }
        }

        var prevX = grid.first()
        var prevNpv = npvAndDeriv(prevX).first
        if (prevNpv.abs() <= TOLERANCE) {
            recordRootIfValid(prevX)
        }

        for (i in 1 until grid.size) {
            val curX = grid[i]
            val curNpv = npvAndDeriv(curX).first
            if (curNpv.abs() <= TOLERANCE) {
                recordRootIfValid(curX)
            } else if (prevNpv.signum() != 0 && curNpv.signum() != 0 && prevNpv.signum() != curNpv.signum()) {
                solveBracketedNewtonBisection(prevX, prevNpv, curX, curNpv, ::npvAndDeriv)?.let { root ->
                    recordRootIfValid(root)
                }
            }
            prevX = curX
            prevNpv = curNpv
        }

        // Fallback safeguarded Newton from standard guesses if grid brackets missed a tangent root
        if (convergedRoots.isEmpty()) {
            val guesses = listOf(BigDecimal("0.09531018"), ZERO, BigDecimal("0.22314355"), BigDecimal("-0.28768207"))
            for (guess in guesses) {
                if (guess < effectiveXMin || guess > effectiveXMax) continue
                var x = guess
                for (iter in 0 until 45) {
                    val (npv, deriv) = npvAndDeriv(x)
                    if (npv.abs() <= TOLERANCE) {
                        recordRootIfValid(x)
                        break
                    }
                    if (deriv.abs() <= BigDecimal("1e-14")) break
                    val step = npv.divide(deriv, BigDecimalMath.CALC_CONTEXT)
                    val nextX = x.subtract(step, BigDecimalMath.CALC_CONTEXT)
                    if (nextX < effectiveXMin || nextX > effectiveXMax) break
                    x = nextX
                }
            }
        }

        if (convergedRoots.isEmpty()) {
            return XirrResult(null, XirrStatus.NO_ROOT_OR_INVALID)
        }

        val sortedRoots = convergedRoots.sorted()
        val pctCandidates = sortedRoots.mapNotNull { xToPercent(it) }
        if (sortedRoots.size > 1) {
            return XirrResult(
                ratePercent = null,
                status = XirrStatus.MULTIPLE_ROOTS,
                candidateRatesPercent = pctCandidates,
                residualNpv = null,
            )
        }

        val rootX = sortedRoots.single()
        val finalNormNpv = npvAndDeriv(rootX).first
        val residual = finalNormNpv.multiply(scaleFactor).setScale(6, RoundingMode.HALF_UP)
        val pct = xToPercent(rootX)
        return if (pct != null) {
            XirrResult(
                ratePercent = pct,
                status = XirrStatus.CONVERGED,
                candidateRatesPercent = listOf(pct),
                residualNpv = residual,
            )
        } else {
            XirrResult(null, XirrStatus.NO_ROOT_OR_INVALID)
        }
    }

    private fun buildSearchGrid(xMin: BigDecimal, xMax: BigDecimal): List<BigDecimal> {
        val core = listOf(
            "-4.6", "-3.0", "-2.0", "-1.4", "-1.0", "-0.7", "-0.45", "-0.25", "-0.12", "-0.04",
            "0", "0.04", "0.08", "0.12", "0.18", "0.25", "0.35", "0.50", "0.70", "0.95",
            "1.25", "1.60", "2.10", "2.80", "3.60", "4.60", "6.00", "7.50",
        ).map { BigDecimal(it) }
        return buildList {
            add(xMin)
            for (pt in core) {
                if (pt > xMin && pt < xMax) add(pt)
            }
            add(xMax)
        }.distinct().sorted()
    }

    private fun solveBracketedNewtonBisection(
        xLoInit: BigDecimal,
        npvLoInit: BigDecimal,
        xHiInit: BigDecimal,
        npvHiInit: BigDecimal,
        npvAndDeriv: (BigDecimal) -> Pair<BigDecimal, BigDecimal>,
    ): BigDecimal? {
        var lo = xLoInit
        var hi = xHiInit
        var loNpv = npvLoInit
        var x = lo.add(hi, BigDecimalMath.CALC_CONTEXT).divide(BigDecimal("2"), BigDecimalMath.CALC_CONTEXT)

        for (iter in 0 until 80) {
            val (npv, deriv) = npvAndDeriv(x)
            if (npv.abs() <= TOLERANCE || hi.subtract(lo).abs() <= TOLERANCE) {
                return x
            }
            if (loNpv.signum() == npv.signum()) {
                lo = x
                loNpv = npv
            } else {
                hi = x
            }
            val newtonCandidate = if (deriv.abs() > BigDecimal("1e-14")) {
                x.subtract(npv.divide(deriv, BigDecimalMath.CALC_CONTEXT), BigDecimalMath.CALC_CONTEXT)
            } else null

            x = if (newtonCandidate != null && newtonCandidate > lo && newtonCandidate < hi) {
                newtonCandidate
            } else {
                lo.add(hi, BigDecimalMath.CALC_CONTEXT).divide(BigDecimal("2"), BigDecimalMath.CALC_CONTEXT)
            }
        }
        return lo.add(hi, BigDecimalMath.CALC_CONTEXT).divide(BigDecimal("2"), BigDecimalMath.CALC_CONTEXT)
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

    private enum class LoanEventKind {
        DISBURSEMENT,
        REPAYMENT,
        SCHEDULED_EMI,
    }

    private data class LoanEvent(
        val date: LocalDate,
        val kind: LoanEventKind,
        val amount: BigDecimal,
        val createdAt: Long = 0L,
    )

    /**
     * Event-driven loan amortization engine:
     * - Applies additional loan disbursements on their exact trade dates (never retroactively on startDate).
     * - Handles partial repayments cleanly: payments satisfy accrued unpaid interest first, then reduce principal.
     * - Accrues interest from the last repayment (or scheduled EMI) through [asOfDate].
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
        val relevantTxns = transactions
            .filter { !it.tradeDate.isAfter(asOfDate) }
            .sortedWith(compareBy<EngineTransaction> { it.tradeDate }.thenBy { it.createdAt }.thenBy { it.id })

        val draws = relevantTxns.filter {
            it.type == EngineTransactionType.BUY || it.type == EngineTransactionType.TRANSFER_IN
        }
        val initialPrincipal = sanctionedPrincipal.max(ZERO)
        if (initialPrincipal.compareTo(ZERO) == 0 && draws.isEmpty()) {
            return LoanAmortizationSnapshot(ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO)
        }

        val monthlyRate = if (annualRatePct > ZERO) {
            annualRatePct
                .divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
                .divide(BigDecimal("12"), BigDecimalMath.CALC_CONTEXT)
        } else {
            ZERO
        }
        val annualRateDecimal = if (annualRatePct > ZERO) {
            annualRatePct.divide(BigDecimalMath.HUNDRED, BigDecimalMath.CALC_CONTEXT)
        } else {
            ZERO
        }

        val computedEmi = when {
            explicitEmi != null && explicitEmi > ZERO -> explicitEmi
            tenureMonths <= 0 || initialPrincipal.compareTo(ZERO) == 0 -> ZERO
            monthlyRate.compareTo(ZERO) == 0 ->
                initialPrincipal.divide(BigDecimal.valueOf(tenureMonths.toLong()), 2, RoundingMode.HALF_UP)
            else -> {
                val onePlusR = ONE.add(monthlyRate, BigDecimalMath.CALC_CONTEXT)
                val pow = onePlusR.pow(tenureMonths, BigDecimalMath.CALC_CONTEXT)
                val numerator = initialPrincipal.multiply(monthlyRate, BigDecimalMath.CALC_CONTEXT).multiply(pow, BigDecimalMath.CALC_CONTEXT)
                val denom = pow.subtract(ONE, BigDecimalMath.CALC_CONTEXT)
                if (denom > ZERO) numerator.divide(denom, 2, RoundingMode.HALF_UP) else ZERO
            }
        }

        // Determine initial principal on startDate and additional disbursements on their actual dates
        val startDateDrawSum = draws.filter { !it.tradeDate.isAfter(startDate) }
            .fold(ZERO) { acc, t -> acc.add(t.netAmount) }
        var principalBalance = if (initialPrincipal > ZERO) {
            maxOf(initialPrincipal, startDateDrawSum)
        } else {
            startDateDrawSum
        }

        val additionalDisbursements = draws
            .filter { it.tradeDate.isAfter(startDate) && it.netAmount > ZERO }
            .map { LoanEvent(it.tradeDate, LoanEventKind.DISBURSEMENT, it.netAmount, it.createdAt) }

        val explicitRepayments = relevantTxns
            .filter { (it.type == EngineTransactionType.REPAYMENT || it.type == EngineTransactionType.SELL) && it.netAmount > ZERO }
            .map { LoanEvent(it.tradeDate, LoanEventKind.REPAYMENT, it.netAmount, it.createdAt) }

        var accruedUnpaidInterest = ZERO
        var totalInterestPaid = ZERO
        var totalInterestAccrued = ZERO
        var totalPrincipalPaid = ZERO

        fun accrueDailyBetween(from: LocalDate, to: LocalDate) {
            if (!to.isAfter(from) || principalBalance <= ZERO || annualRateDecimal <= ZERO) return
            val yearFrac = BigDecimalMath.dayCountFraction(from, to, DayCountConvention.ACTUAL_365)
            val interest = principalBalance
                .multiply(annualRateDecimal, BigDecimalMath.CALC_CONTEXT)
                .multiply(yearFrac, BigDecimalMath.CALC_CONTEXT)
            accruedUnpaidInterest = accruedUnpaidInterest.add(interest, BigDecimalMath.CALC_CONTEXT)
            totalInterestAccrued = totalInterestAccrued.add(interest, BigDecimalMath.CALC_CONTEXT)
        }

        fun applyRepaymentAmount(paymentAmount: BigDecimal) {
            var remainingPayment = paymentAmount.max(ZERO)
            if (remainingPayment <= ZERO) return
            val interestPaidNow = remainingPayment.min(accruedUnpaidInterest)
            accruedUnpaidInterest = accruedUnpaidInterest.subtract(interestPaidNow, BigDecimalMath.CALC_CONTEXT)
            totalInterestPaid = totalInterestPaid.add(interestPaidNow, BigDecimalMath.CALC_CONTEXT)
            remainingPayment = remainingPayment.subtract(interestPaidNow, BigDecimalMath.CALC_CONTEXT)

            if (remainingPayment > ZERO && principalBalance > ZERO) {
                val principalPaidNow = remainingPayment.min(principalBalance)
                principalBalance = principalBalance.subtract(principalPaidNow, BigDecimalMath.CALC_CONTEXT)
                totalPrincipalPaid = totalPrincipalPaid.add(principalPaidNow, BigDecimalMath.CALC_CONTEXT)
            }
        }

        var cursorDate = startDate

        if (explicitRepayments.isNotEmpty()) {
            val events = (additionalDisbursements + explicitRepayments).sortedWith(
                compareBy<LoanEvent> { it.date }
                    .thenBy { if (it.kind == LoanEventKind.DISBURSEMENT) 0 else 1 }
                    .thenBy { it.createdAt },
            )
            for (ev in events) {
                if (ev.date.isAfter(cursorDate)) {
                    accrueDailyBetween(cursorDate, ev.date)
                    cursorDate = ev.date
                }
                when (ev.kind) {
                    LoanEventKind.DISBURSEMENT -> {
                        principalBalance = principalBalance.add(ev.amount, BigDecimalMath.CALC_CONTEXT)
                    }
                    LoanEventKind.REPAYMENT -> {
                        applyRepaymentAmount(ev.amount)
                    }
                    LoanEventKind.SCHEDULED_EMI -> Unit
                }
            }
            // Accrue remaining interest from the last event up to asOfDate
            if (asOfDate.isAfter(cursorDate)) {
                accrueDailyBetween(cursorDate, asOfDate)
            }
        } else if (computedEmi > ZERO && tenureMonths > 0) {
            val scheduledEvents = mutableListOf<LoanEvent>()
            for (m in 1..tenureMonths) {
                val emiDate = startDate.plusMonths(m.toLong())
                if (emiDate.isAfter(asOfDate)) break
                scheduledEvents.add(LoanEvent(emiDate, LoanEventKind.SCHEDULED_EMI, computedEmi, m.toLong()))
            }
            val events = (additionalDisbursements + scheduledEvents).sortedWith(
                compareBy<LoanEvent> { it.date }
                    .thenBy { if (it.kind == LoanEventKind.DISBURSEMENT) 0 else 1 }
                    .thenBy { it.createdAt },
            )

            var lastEmiBoundary = startDate
            for (ev in events) {
                when (ev.kind) {
                    LoanEventKind.DISBURSEMENT -> {
                        if (ev.date.isAfter(cursorDate)) {
                            accrueDailyBetween(cursorDate, ev.date)
                            cursorDate = ev.date
                        }
                        principalBalance = principalBalance.add(ev.amount, BigDecimalMath.CALC_CONTEXT)
                    }
                    LoanEventKind.SCHEDULED_EMI -> {
                        // Use exact monthly interest when no intra-month disbursement split occurred
                        if (cursorDate == lastEmiBoundary && principalBalance > ZERO && monthlyRate > ZERO) {
                            val interest = principalBalance.multiply(monthlyRate, BigDecimalMath.CALC_CONTEXT)
                            accruedUnpaidInterest = accruedUnpaidInterest.add(interest, BigDecimalMath.CALC_CONTEXT)
                            totalInterestAccrued = totalInterestAccrued.add(interest, BigDecimalMath.CALC_CONTEXT)
                        } else if (ev.date.isAfter(cursorDate)) {
                            accrueDailyBetween(cursorDate, ev.date)
                        }
                        cursorDate = ev.date
                        lastEmiBoundary = ev.date
                        applyRepaymentAmount(ev.amount)
                    }
                    LoanEventKind.REPAYMENT -> Unit
                }
            }
            if (asOfDate.isAfter(cursorDate)) {
                accrueDailyBetween(cursorDate, asOfDate)
            }
        } else {
            // Interest-only / unscheduled loan: apply disbursements on their dates and accrue to asOfDate
            for (ev in additionalDisbursements.sortedBy { it.date }) {
                if (ev.date.isAfter(cursorDate)) {
                    accrueDailyBetween(cursorDate, ev.date)
                    cursorDate = ev.date
                }
                principalBalance = principalBalance.add(ev.amount, BigDecimalMath.CALC_CONTEXT)
            }
            if (asOfDate.isAfter(cursorDate)) {
                accrueDailyBetween(cursorDate, asOfDate)
            }
        }

        val outPrincipal = principalBalance.max(ZERO).setScale(2, RoundingMode.HALF_UP)
        val outAccrued = accruedUnpaidInterest.max(ZERO).setScale(2, RoundingMode.HALF_UP)
        val totalPayoff = outPrincipal.add(outAccrued)

        return LoanAmortizationSnapshot(
            outstandingPrincipal = outPrincipal,
            totalPrincipalPaid = totalPrincipalPaid.max(ZERO).setScale(2, RoundingMode.HALF_UP),
            totalInterestPaid = totalInterestPaid.max(ZERO).setScale(2, RoundingMode.HALF_UP),
            computedMonthlyEmi = computedEmi.setScale(2, RoundingMode.HALF_UP),
            accruedInterest = outAccrued,
            totalPayoffBalance = totalPayoff,
            totalInterestAccrued = totalInterestAccrued.max(ZERO).setScale(2, RoundingMode.HALF_UP),
        )
    }
}
