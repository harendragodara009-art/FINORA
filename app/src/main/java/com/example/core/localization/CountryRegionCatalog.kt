package com.example.core.localization

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class DigitGroupingStyle(val key: String, val label: String, val example: String) {
    INDIAN("INDIAN", "Indian (1,00,000)", "1,00,000.00"),
    INTERNATIONAL("INTERNATIONAL", "International (100,000)", "100,000.00");

    companion object {
        fun fromKey(key: String?): DigitGroupingStyle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: INTERNATIONAL
    }
}

enum class CurrencySymbolPlacement(val key: String, val label: String) {
    PREFIX("PREFIX", "Before amount (₹100)"),
    SUFFIX("SUFFIX", "After amount (100 €)");

    companion object {
        fun fromKey(key: String?): CurrencySymbolPlacement =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: PREFIX
    }
}

enum class DateFormatPattern(val code: String, val pattern: String, val label: String) {
    DMY_SLASH("DMY_SLASH", "dd/MM/yyyy", "DD/MM/YYYY"),
    MDY_SLASH("MDY_SLASH", "MM/dd/yyyy", "MM/DD/YYYY"),
    YMD_DASH("YMD_DASH", "yyyy-MM-dd", "YYYY-MM-DD"),
    DMY_DOT("DMY_DOT", "dd.MM.yyyy", "DD.MM.YYYY"),
    DD_MMM_YYYY("DD_MMM_YYYY", "dd MMM yyyy", "DD MMM YYYY");

    companion object {
        fun fromCodeOrPattern(raw: String?): DateFormatPattern {
            val clean = raw?.trim().orEmpty()
            return entries.firstOrNull {
                it.code.equals(clean, ignoreCase = true) || it.pattern.equals(clean, ignoreCase = true)
            } ?: DMY_SLASH
        }
    }
}

data class CountryRegionConfig(
    val isoCode: String,
    val countryName: String,
    val flagEmoji: String,
    val defaultCurrency: String,
    val currencyName: String,
    val currencySymbol: String,
    val currencyPlacement: CurrencySymbolPlacement,
    val decimalPrecision: Int,
    val digitGrouping: DigitGroupingStyle,
    val dateFormatPattern: DateFormatPattern,
    val defaultTimeZoneId: String,
    val firstDayOfWeek: Int,
    val defaultLanguage: AppLanguage
) {
    val firstDayLabel: String
        get() = when (firstDayOfWeek) {
            Calendar.SUNDAY -> "Sunday"
            Calendar.SATURDAY -> "Saturday"
            else -> "Monday"
        }
}

/**
 * Extensible ISO country-to-finance configuration catalog.
 * Supports privacy-first locale suggestion without any IP or silent location tracking.
 */
object CountryRegionCatalog {

    val INDIA = CountryRegionConfig(
        isoCode = "IN",
        countryName = "India",
        flagEmoji = "🇮🇳",
        defaultCurrency = "INR",
        currencyName = "Indian Rupee",
        currencySymbol = "₹",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INDIAN,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Asia/Kolkata",
        firstDayOfWeek = Calendar.MONDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val UNITED_STATES = CountryRegionConfig(
        isoCode = "US",
        countryName = "United States",
        flagEmoji = "🇺🇸",
        defaultCurrency = "USD",
        currencyName = "US Dollar",
        currencySymbol = "$",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.MDY_SLASH,
        defaultTimeZoneId = "America/New_York",
        firstDayOfWeek = Calendar.SUNDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val UNITED_KINGDOM = CountryRegionConfig(
        isoCode = "GB",
        countryName = "United Kingdom",
        flagEmoji = "🇬🇧",
        defaultCurrency = "GBP",
        currencyName = "British Pound",
        currencySymbol = "£",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Europe/London",
        firstDayOfWeek = Calendar.MONDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val UAE = CountryRegionConfig(
        isoCode = "AE",
        countryName = "United Arab Emirates",
        flagEmoji = "🇦🇪",
        defaultCurrency = "AED",
        currencyName = "UAE Dirham",
        currencySymbol = "AED ",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Asia/Dubai",
        firstDayOfWeek = Calendar.SATURDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val CANADA = CountryRegionConfig(
        isoCode = "CA",
        countryName = "Canada",
        flagEmoji = "🇨🇦",
        defaultCurrency = "CAD",
        currencyName = "Canadian Dollar",
        currencySymbol = "CA$",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.YMD_DASH,
        defaultTimeZoneId = "America/Toronto",
        firstDayOfWeek = Calendar.SUNDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val AUSTRALIA = CountryRegionConfig(
        isoCode = "AU",
        countryName = "Australia",
        flagEmoji = "🇦🇺",
        defaultCurrency = "AUD",
        currencyName = "Australian Dollar",
        currencySymbol = "A$",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Australia/Sydney",
        firstDayOfWeek = Calendar.MONDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val SINGAPORE = CountryRegionConfig(
        isoCode = "SG",
        countryName = "Singapore",
        flagEmoji = "🇸🇬",
        defaultCurrency = "SGD",
        currencyName = "Singapore Dollar",
        currencySymbol = "S$",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Asia/Singapore",
        firstDayOfWeek = Calendar.SUNDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val GERMANY = CountryRegionConfig(
        isoCode = "DE",
        countryName = "Germany",
        flagEmoji = "🇩🇪",
        defaultCurrency = "EUR",
        currencyName = "Euro",
        currencySymbol = "€",
        currencyPlacement = CurrencySymbolPlacement.SUFFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_DOT,
        defaultTimeZoneId = "Europe/Berlin",
        firstDayOfWeek = Calendar.MONDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val FRANCE = CountryRegionConfig(
        isoCode = "FR",
        countryName = "France",
        flagEmoji = "🇫🇷",
        defaultCurrency = "EUR",
        currencyName = "Euro",
        currencySymbol = "€",
        currencyPlacement = CurrencySymbolPlacement.SUFFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Europe/Paris",
        firstDayOfWeek = Calendar.MONDAY,
        defaultLanguage = AppLanguage.FRENCH
    )

    val JAPAN = CountryRegionConfig(
        isoCode = "JP",
        countryName = "Japan",
        flagEmoji = "🇯🇵",
        defaultCurrency = "JPY",
        currencyName = "Japanese Yen",
        currencySymbol = "¥",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 0,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.YMD_DASH,
        defaultTimeZoneId = "Asia/Tokyo",
        firstDayOfWeek = Calendar.SUNDAY,
        defaultLanguage = AppLanguage.ENGLISH
    )

    val SAUDI_ARABIA = CountryRegionConfig(
        isoCode = "SA",
        countryName = "Saudi Arabia",
        flagEmoji = "🇸🇦",
        defaultCurrency = "SAR",
        currencyName = "Saudi Riyal",
        currencySymbol = "SAR ",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Asia/Riyadh",
        firstDayOfWeek = Calendar.SUNDAY,
        defaultLanguage = AppLanguage.ARABIC
    )

    val KUWAIT = CountryRegionConfig(
        isoCode = "KW",
        countryName = "Kuwait",
        flagEmoji = "🇰🇼",
        defaultCurrency = "KWD",
        currencyName = "Kuwaiti Dinar",
        currencySymbol = "KWD ",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 3,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_SLASH,
        defaultTimeZoneId = "Asia/Kuwait",
        firstDayOfWeek = Calendar.SUNDAY,
        defaultLanguage = AppLanguage.ARABIC
    )

    val SWITZERLAND = CountryRegionConfig(
        isoCode = "CH",
        countryName = "Switzerland",
        flagEmoji = "🇨🇭",
        defaultCurrency = "CHF",
        currencyName = "Swiss Franc",
        currencySymbol = "CHF ",
        currencyPlacement = CurrencySymbolPlacement.PREFIX,
        decimalPrecision = 2,
        digitGrouping = DigitGroupingStyle.INTERNATIONAL,
        dateFormatPattern = DateFormatPattern.DMY_DOT,
        defaultTimeZoneId = "Europe/Zurich",
        firstDayOfWeek = Calendar.MONDAY,
        defaultLanguage = AppLanguage.FRENCH
    )

    val supportedCountries: List<CountryRegionConfig> = listOf(
        INDIA,
        UNITED_STATES,
        UNITED_KINGDOM,
        UAE,
        CANADA,
        AUSTRALIA,
        SINGAPORE,
        GERMANY,
        FRANCE,
        JAPAN,
        SAUDI_ARABIA,
        KUWAIT,
        SWITZERLAND
    )

    private val scaleOverrides = mapOf(
        "JPY" to 0,
        "KRW" to 0,
        "VND" to 0,
        "KWD" to 3,
        "BHD" to 3,
        "OMR" to 3,
        "JOD" to 3
    )

    private val symbolOverrides = mapOf(
        "INR" to "₹",
        "USD" to "$",
        "EUR" to "€",
        "GBP" to "£",
        "AED" to "AED ",
        "CAD" to "CA$",
        "AUD" to "A$",
        "SGD" to "S$",
        "JPY" to "¥",
        "SAR" to "SAR ",
        "KWD" to "KWD ",
        "CHF" to "CHF "
    )

    fun findByIso(isoCode: String?): CountryRegionConfig {
        val clean = isoCode?.trim()?.uppercase().orEmpty()
        return supportedCountries.firstOrNull { it.isoCode == clean } ?: INDIA
    }

    fun findByNameOrIso(raw: String?): CountryRegionConfig? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return supportedCountries.firstOrNull {
            it.isoCode.equals(clean, ignoreCase = true) ||
                it.countryName.equals(clean, ignoreCase = true)
        }
    }

    fun search(query: String): List<CountryRegionConfig> {
        val clean = query.trim()
        if (clean.isEmpty()) return supportedCountries
        return supportedCountries.filter { config ->
            config.countryName.contains(clean, ignoreCase = true) ||
                config.isoCode.contains(clean, ignoreCase = true) ||
                config.defaultCurrency.contains(clean, ignoreCase = true) ||
                config.currencyName.contains(clean, ignoreCase = true)
        }
    }

    /**
     * Suggests a default country purely from the device Locale and TimeZone.
     * Never tracks IP addresses or invokes network/location permissions.
     */
    fun suggestFromDeviceLocale(
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): CountryRegionConfig {
        val localeCountry = locale.country.uppercase()
        supportedCountries.firstOrNull { it.isoCode == localeCountry }?.let { return it }

        val tzId = timeZone.id
        supportedCountries.firstOrNull { it.defaultTimeZoneId.equals(tzId, ignoreCase = true) }?.let { return it }

        return when {
            tzId.startsWith("Asia/Kolkata", ignoreCase = true) || tzId.startsWith("Asia/Calcutta", ignoreCase = true) -> INDIA
            tzId.startsWith("America/New_York", ignoreCase = true) ||
                tzId.startsWith("America/Los_Angeles", ignoreCase = true) ||
                tzId.startsWith("America/Chicago", ignoreCase = true) -> UNITED_STATES
            tzId.startsWith("Europe/London", ignoreCase = true) -> UNITED_KINGDOM
            tzId.startsWith("Asia/Dubai", ignoreCase = true) -> UAE
            tzId.startsWith("America/Toronto", ignoreCase = true) || tzId.startsWith("America/Vancouver", ignoreCase = true) -> CANADA
            tzId.startsWith("Australia/", ignoreCase = true) -> AUSTRALIA
            tzId.startsWith("Asia/Singapore", ignoreCase = true) -> SINGAPORE
            tzId.startsWith("Europe/Berlin", ignoreCase = true) -> GERMANY
            tzId.startsWith("Europe/Paris", ignoreCase = true) -> FRANCE
            tzId.startsWith("Asia/Tokyo", ignoreCase = true) -> JAPAN
            tzId.startsWith("Asia/Riyadh", ignoreCase = true) -> SAUDI_ARABIA
            tzId.startsWith("Asia/Kuwait", ignoreCase = true) -> KUWAIT
            else -> INDIA
        }
    }

    fun currencyScale(currencyCode: String): Int =
        scaleOverrides[currencyCode.trim().uppercase()] ?: 2

    fun currencySymbol(currencyCode: String): String {
        val clean = currencyCode.trim().uppercase()
        return symbolOverrides[clean] ?: "$clean "
    }

    fun defaultConfigForCurrency(currencyCode: String): CountryRegionConfig? =
        supportedCountries.firstOrNull { it.defaultCurrency.equals(currencyCode.trim(), ignoreCase = true) }
}
