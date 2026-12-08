package com.example.core.money

import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DigitGroupingStyle
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Explicit FX conversion metadata captured from a verifiable exchange-rate source.
 * Never synthesized when unavailable.
 */
data class FxConversionMetadata(
    val rateMicros: Long, // 1_000_000L == 1.000000 target units per 1 source unit
    val sourceLabel: String,
    val capturedAtEpochMs: Long
) {
    init {
        require(rateMicros > 0L) { "FX rate must be strictly positive" }
        require(sourceLabel.isNotBlank()) { "FX source label is required" }
        require(capturedAtEpochMs > 0L) { "FX timestamp is required" }
    }
}

data class ConvertedMoneySnapshot(
    val original: MoneyAmount,
    val converted: MoneyAmount,
    val fxMetadata: FxConversionMetadata
)

data class RegionalFormattingConfig(
    val currencyCode: String = "INR",
    val digitGrouping: DigitGroupingStyle = DigitGroupingStyle.INDIAN,
    val currencyPlacement: CurrencySymbolPlacement = CurrencySymbolPlacement.PREFIX,
    val decimalPrecisionOverride: Int? = null
)

/**
 * Currency-safe monetary value represented in integer minor units (e.g., paise for INR, cents for USD, yen for JPY, fils for KWD).
 *
 * Avoids IEEE-754 floating-point drift in financial ledgers, invoices, and multi-currency snapshots.
 */
data class MoneyAmount(
    val minorUnits: Long,
    val currencyCode: String = "INR",
    val minorUnitScale: Int = CountryRegionCatalog.currencyScale(currencyCode),
    val exchangeRateToInrMicros: Long? = null
) {
    init {
        require(currencyCode.length == 3 && currencyCode.all { it.isUpperCase() }) {
            "currencyCode must be a 3-letter uppercase ISO-4217 code"
        }
        require(minorUnitScale in 0..4) {
            "minorUnitScale must be between 0 and 4"
        }
    }

    operator fun plus(other: MoneyAmount): MoneyAmount {
        require(currencyCode == other.currencyCode && minorUnitScale == other.minorUnitScale) {
            "Cannot add MoneyAmount with mismatched currencies ($currencyCode vs ${other.currencyCode})"
        }
        return copy(minorUnits = Math.addExact(minorUnits, other.minorUnits))
    }

    operator fun minus(other: MoneyAmount): MoneyAmount {
        require(currencyCode == other.currencyCode && minorUnitScale == other.minorUnitScale) {
            "Cannot subtract MoneyAmount with mismatched currencies ($currencyCode vs ${other.currencyCode})"
        }
        return copy(minorUnits = Math.subtractExact(minorUnits, other.minorUnits))
    }

    operator fun unaryMinus(): MoneyAmount = copy(minorUnits = Math.negateExact(minorUnits))

    /**
     * Converts this amount to INR minor units using an explicit fixed-point exchange-rate snapshot
     * (where 1_000_000L == 1.000000 INR per 1 unit of original currency) with BigDecimal HALF_UP rounding.
     */
    fun toReportingInr(rateToInrMicros: Long = exchangeRateToInrMicros ?: 1_000_000L): MoneyAmount {
        if (currencyCode == "INR") return this
        require(rateToInrMicros > 0L) { "Exchange rate snapshot must be positive" }
        val sourceScaleFactor = pow10(minorUnitScale)
        val majorValue = BigDecimal.valueOf(minorUnits).divide(BigDecimal.valueOf(sourceScaleFactor), 8, RoundingMode.HALF_UP)
        val rate = BigDecimal.valueOf(rateToInrMicros).divide(BigDecimal.valueOf(1_000_000L), 8, RoundingMode.HALF_UP)
        val convertedMinor = majorValue
            .multiply(rate)
            .multiply(BigDecimal.valueOf(100L))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
        return MoneyAmount(
            minorUnits = convertedMinor,
            currencyCode = "INR",
            minorUnitScale = 2,
            exchangeRateToInrMicros = rateToInrMicros
        )
    }

    /**
     * Converts to [targetCurrency] using an explicit, timestamped [FxConversionMetadata].
     * Never mutates the original [MoneyAmount].
     */
    fun convertWithExplicitFx(
        targetCurrency: String,
        fx: FxConversionMetadata,
        targetScale: Int = CountryRegionCatalog.currencyScale(targetCurrency)
    ): ConvertedMoneySnapshot {
        val cleanTarget = targetCurrency.trim().uppercase()
        require(cleanTarget.length == 3) { "targetCurrency must be a 3-letter ISO-4217 code" }
        require(targetScale in 0..4) { "targetScale must be in 0..4" }
        if (cleanTarget == currencyCode && targetScale == minorUnitScale) {
            return ConvertedMoneySnapshot(original = this, converted = this, fxMetadata = fx)
        }
        val sourceDivisor = BigDecimal.valueOf(pow10(minorUnitScale))
        val targetMultiplier = BigDecimal.valueOf(pow10(targetScale))
        val majorSource = BigDecimal.valueOf(minorUnits).divide(sourceDivisor, 8, RoundingMode.HALF_UP)
        val rate = BigDecimal.valueOf(fx.rateMicros).divide(BigDecimal.valueOf(1_000_000L), 8, RoundingMode.HALF_UP)
        val convertedMinor = majorSource
            .multiply(rate)
            .multiply(targetMultiplier)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
        return ConvertedMoneySnapshot(
            original = this,
            converted = MoneyAmount(
                minorUnits = convertedMinor,
                currencyCode = cleanTarget,
                minorUnitScale = targetScale
            ),
            fxMetadata = fx
        )
    }

    fun format(includeSign: Boolean = false): String {
        val grouping = if (currencyCode == "INR") DigitGroupingStyle.INDIAN else DigitGroupingStyle.INTERNATIONAL
        return formatWithConfig(
            grouping = grouping,
            placement = CurrencySymbolPlacement.PREFIX,
            precisionOverride = null,
            includeSign = includeSign
        )
    }

    fun formatWithConfig(
        grouping: DigitGroupingStyle,
        placement: CurrencySymbolPlacement = CurrencySymbolPlacement.PREFIX,
        precisionOverride: Int? = null,
        includeSign: Boolean = false
    ): String {
        val symbol = symbolForCurrency(currencyCode)
        val effectiveScale = (precisionOverride ?: minorUnitScale).coerceIn(0, 4)
        val sourceDivisor = pow10(minorUnitScale)
        val isNegative = minorUnits < 0L
        val absMinor = abs(minorUnits)

        val major: Long
        val minorText: String
        if (effectiveScale == minorUnitScale) {
            major = absMinor / sourceDivisor
            val minor = absMinor % sourceDivisor
            minorText = if (effectiveScale == 0) "" else minor.toString().padStart(effectiveScale, '0')
        } else {
            val scaledDecimal = BigDecimal.valueOf(absMinor)
                .divide(BigDecimal.valueOf(sourceDivisor), 8, RoundingMode.HALF_UP)
                .setScale(effectiveScale, RoundingMode.HALF_UP)
            val targetDivisor = pow10(effectiveScale)
            val reScaledMinor = scaledDecimal.multiply(BigDecimal.valueOf(targetDivisor)).longValueExact()
            major = reScaledMinor / targetDivisor
            val minor = reScaledMinor % targetDivisor
            minorText = if (effectiveScale == 0) "" else minor.toString().padStart(effectiveScale, '0')
        }

        val formattedMajor = when (grouping) {
            DigitGroupingStyle.INDIAN -> formatIndianGrouping(major)
            DigitGroupingStyle.INTERNATIONAL -> formatStandardGrouping(major)
        }

        val signPrefix = when {
            isNegative -> "-"
            includeSign && minorUnits > 0L -> "+"
            else -> ""
        }

        val numericPart = if (effectiveScale == 0) formattedMajor else "$formattedMajor.$minorText"
        return when (placement) {
            CurrencySymbolPlacement.PREFIX -> "$signPrefix$symbol$numericPart"
            CurrencySymbolPlacement.SUFFIX -> {
                val trimmedSymbol = symbol.trim()
                "$signPrefix$numericPart $trimmedSymbol"
            }
        }
    }

    companion object {
        fun symbolForCurrency(currencyCode: String): String = when (currencyCode.uppercase()) {
            "INR" -> "₹"
            "USD" -> "$"
            "EUR" -> "€"
            "GBP" -> "£"
            "AED" -> "AED "
            "CAD" -> "CA$"
            "AUD" -> "A$"
            "SGD" -> "S$"
            "JPY" -> "¥"
            "SAR" -> "SAR "
            "KWD" -> "KWD "
            "CHF" -> "CHF "
            else -> "${currencyCode.uppercase()} "
        }

        fun ofInrPaise(paise: Long): MoneyAmount = MoneyAmount(minorUnits = paise, currencyCode = "INR", minorUnitScale = 2)

        fun ofMajor(
            major: Long,
            minor: Int = 0,
            currencyCode: String = "INR",
            scale: Int = CountryRegionCatalog.currencyScale(currencyCode)
        ): MoneyAmount {
            val factor = pow10(scale).toInt()
            require(minor in 0 until factor) { "minor must be in 0 until $factor" }
            val signedMinor = if (major < 0) -(abs(major) * factor.toLong() + minor) else (major * factor.toLong() + minor)
            return MoneyAmount(minorUnits = signedMinor, currencyCode = currencyCode, minorUnitScale = scale)
        }

        private fun pow10(exp: Int): Long {
            var res = 1L
            repeat(exp) { res *= 10L }
            return res
        }

        private fun formatIndianGrouping(value: Long): String {
            val digits = value.toString()
            if (digits.length <= 3) return digits
            val lastThree = digits.takeLast(3)
            val remaining = digits.dropLast(3)
            val groupedRemaining = remaining.reversed().chunked(2).joinToString(",").reversed()
            return "$groupedRemaining,$lastThree"
        }

        private fun formatStandardGrouping(value: Long): String {
            return value.toString().reversed().chunked(3).joinToString(",").reversed()
        }
    }
}

/**
 * Domain classification ensuring transfers are never counted as expenses
 * and refunds link back to their original transaction.
 */
enum class LedgerEntryKind(val countsAsExpense: Boolean, val countsAsIncome: Boolean) {
    INCOME(countsAsExpense = false, countsAsIncome = true),
    EXPENSE(countsAsExpense = true, countsAsIncome = false),
    TRANSFER(countsAsExpense = false, countsAsIncome = false),
    REFUND(countsAsExpense = false, countsAsIncome = false),
    RECEIVABLE(countsAsExpense = false, countsAsIncome = false),
    PAYABLE(countsAsExpense = false, countsAsIncome = false)
}
