package com.openfolio.finance.math

import com.openfolio.finance.model.CompoundingFrequency
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Pure BigDecimal financial math primitives — zero Double/Float usage for monetary or rate calculations.
 */
object BigDecimalMath {
    val CALC_CONTEXT: MathContext = MathContext(24, RoundingMode.HALF_UP)
    val HUNDRED: BigDecimal = BigDecimal("100")
    val DAYS_IN_YEAR: BigDecimal = BigDecimal("365")
    private val LN2: BigDecimal = BigDecimal("0.693147180559945309417232121458")
    private val TWO: BigDecimal = BigDecimal("2")
    private val ONE: BigDecimal = BigDecimal.ONE
    private val ZERO: BigDecimal = BigDecimal.ZERO
    private val EPSILON: BigDecimal = BigDecimal("1e-22")

    fun safeDivide(
        numerator: BigDecimal,
        denominator: BigDecimal,
        scale: Int = 12,
    ): BigDecimal {
        if (denominator.compareTo(ZERO) == 0) return ZERO
        return numerator.divide(denominator, scale, RoundingMode.HALF_UP)
    }

    fun percentChange(
        current: BigDecimal,
        baseline: BigDecimal,
        scale: Int = 2,
    ): BigDecimal? {
        val absBase = baseline.abs()
        if (absBase <= BigDecimal("0.0001")) return null
        return current.subtract(baseline)
            .multiply(HUNDRED)
            .divide(absBase, scale, RoundingMode.HALF_UP)
    }

    fun ratioPercent(
        numerator: BigDecimal,
        denominator: BigDecimal,
        scale: Int = 2,
    ): BigDecimal? {
        val absDenom = denominator.abs()
        if (absDenom <= BigDecimal("0.0001")) return null
        return numerator
            .multiply(HUNDRED)
            .divide(absDenom, scale, RoundingMode.HALF_UP)
    }

    /**
     * Computes natural logarithm ln(x) for x > 0 using range reduction x = m * 2^k and artanh series.
     */
    fun ln(x: BigDecimal): BigDecimal {
        require(x > ZERO) { "ln(x) requires x > 0, got $x" }
        if (x.compareTo(ONE) == 0) return ZERO

        var m = x
        var k = 0
        while (m >= TWO) {
            m = m.divide(TWO, CALC_CONTEXT)
            k++
        }
        while (m < ONE) {
            m = m.multiply(TWO, CALC_CONTEXT)
            k--
        }

        // ln(m) = 2 * sum_{j=0..N} y^(2j+1) / (2j+1), where y = (m - 1) / (m + 1)
        val y = m.subtract(ONE, CALC_CONTEXT).divide(m.add(ONE, CALC_CONTEXT), CALC_CONTEXT)
        val y2 = y.multiply(y, CALC_CONTEXT)
        var term = y
        var sum = y
        var denom = 1L
        var iter = 0
        while (iter < 120) {
            term = term.multiply(y2, CALC_CONTEXT)
            denom += 2L
            val next = term.divide(BigDecimal.valueOf(denom), CALC_CONTEXT)
            sum = sum.add(next, CALC_CONTEXT)
            if (next.abs() <= EPSILON) break
            iter++
        }
        val lnM = sum.multiply(TWO, CALC_CONTEXT)
        return if (k == 0) {
            lnM
        } else {
            lnM.add(LN2.multiply(BigDecimal.valueOf(k.toLong()), CALC_CONTEXT), CALC_CONTEXT)
        }
    }

    /**
     * Computes e^x using range reduction x = k*ln(2) + r and Taylor series.
     */
    fun exp(x: BigDecimal): BigDecimal {
        if (x.compareTo(ZERO) == 0) return ONE
        val kBd = x.divide(LN2, 0, RoundingMode.HALF_EVEN)
        val k = kBd.toInt()
        val r = x.subtract(LN2.multiply(BigDecimal.valueOf(k.toLong()), CALC_CONTEXT), CALC_CONTEXT)

        var sum = ONE
        var term = ONE
        var i = 1
        while (i <= 120) {
            term = term.multiply(r, CALC_CONTEXT).divide(BigDecimal.valueOf(i.toLong()), CALC_CONTEXT)
            sum = sum.add(term, CALC_CONTEXT)
            if (term.abs() <= EPSILON) break
            i++
        }

        return when {
            k > 0 -> sum.multiply(TWO.pow(k, CALC_CONTEXT), CALC_CONTEXT)
            k < 0 -> sum.divide(TWO.pow(-k, CALC_CONTEXT), CALC_CONTEXT)
            else -> sum
        }
    }

    /**
     * Computes base^exponent with pure BigDecimal arithmetic (supports fractional and negative exponents).
     */
    fun pow(base: BigDecimal, exponent: BigDecimal): BigDecimal {
        if (exponent.compareTo(ZERO) == 0) return ONE
        if (base.compareTo(ZERO) == 0) return ZERO
        if (base.compareTo(ONE) == 0) return ONE

        // Fast exact integer power path if exponent has no fractional part and fits in Int
        val stripped = exponent.stripTrailingZeros()
        if (stripped.scale() <= 0) {
            val expLong = runCatching { stripped.longValueExact() }.getOrNull()
            if (expLong != null && expLong in -100_000L..100_000L) {
                val n = expLong.toInt()
                return if (n >= 0) {
                    base.pow(n, CALC_CONTEXT)
                } else {
                    ONE.divide(base.pow(-n, CALC_CONTEXT), CALC_CONTEXT)
                }
            }
        }

        require(base > ZERO) { "Fractional power requires positive base, got $base" }
        val integerPart = exponent.setScale(0, RoundingMode.DOWN)
        val fractionalPart = exponent.subtract(integerPart, CALC_CONTEXT)
        val intInt = runCatching { integerPart.intValueExact() }.getOrNull()
        val intPow = if (intInt != null && intInt in -100_000..100_000) {
            if (intInt >= 0) base.pow(intInt, CALC_CONTEXT)
            else ONE.divide(base.pow(-intInt, CALC_CONTEXT), CALC_CONTEXT)
        } else {
            exp(integerPart.multiply(ln(base), CALC_CONTEXT))
        }
        if (fractionalPart.compareTo(ZERO) == 0) return intPow
        val fracPow = exp(fractionalPart.multiply(ln(base), CALC_CONTEXT))
        return intPow.multiply(fracPow, CALC_CONTEXT)
    }

    /**
     * Computes compound growth factor between [startDate] and [endDate] for [annualRatePct]%.
     */
    fun compoundFactor(
        annualRatePct: BigDecimal,
        compounding: CompoundingFrequency,
        startDate: LocalDate,
        endDate: LocalDate,
    ): BigDecimal {
        if (!endDate.isAfter(startDate) || annualRatePct.compareTo(ZERO) == 0) return ONE
        val days = ChronoUnit.DAYS.between(startDate, endDate).coerceAtLeast(0L)
        if (days == 0L) return ONE

        val years = BigDecimal.valueOf(days).divide(DAYS_IN_YEAR, CALC_CONTEXT)
        val rateDecimal = annualRatePct.divide(HUNDRED, CALC_CONTEXT)

        if (compounding == CompoundingFrequency.SIMPLE || compounding.periodsPerYear <= 0) {
            return ONE.add(rateDecimal.multiply(years, CALC_CONTEXT), CALC_CONTEXT)
        }

        val n = BigDecimal.valueOf(compounding.periodsPerYear.toLong())
        val perPeriodRate = rateDecimal.divide(n, CALC_CONTEXT)
        val base = ONE.add(perPeriodRate, CALC_CONTEXT)
        val totalPeriods = n.multiply(years, CALC_CONTEXT)
        return pow(base, totalPeriods)
    }
}
