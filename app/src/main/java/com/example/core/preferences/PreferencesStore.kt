package com.example.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.config.BrandConfig
import com.example.core.config.FinoraFeatureFlags
import com.example.core.localization.AppLanguage
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.CountryRegionConfig
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DateFormatPattern
import com.example.core.localization.DigitGroupingStyle
import com.example.core.model.WorkspaceType
import com.example.core.notifications.NotificationCategory
import com.example.core.security.AutoLockTimeout
import android.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.SecureRandom
import java.util.Calendar
import java.util.TimeZone

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: LIGHT
    }
}

/**
 * Fifteen genuinely distinct FINORA luxury theme families, each supporting
 * complete Light and Dark modes (30 handcrafted palettes).
 * Emerald Prestige is the default; all legacy Phase 07/08 keys migrate seamlessly.
 */
enum class FinoraThemeFamily(
    val key: String,
    val displayName: String,
    val subtitle: String,
    val badgeTag: String
) {
    EMERALD_PRESTIGE(
        key = "emerald_prestige",
        displayName = "Emerald Prestige",
        subtitle = "Warm ivory, luxury emerald & champagne gold",
        badgeTag = "Default"
    ),
    OBSIDIAN_GOLD(
        key = "obsidian_gold",
        displayName = "Obsidian Gold",
        subtitle = "Deep obsidian charcoal & burnished gold",
        badgeTag = "Signature"
    ),
    ROYAL_SAPPHIRE(
        key = "royal_sapphire",
        displayName = "Royal Sapphire",
        subtitle = "Imperial sapphire blue & cool silver mist",
        badgeTag = "Executive"
    ),
    DEEP_AMETHYST(
        key = "deep_amethyst",
        displayName = "Deep Amethyst",
        subtitle = "Regal amethyst violet & soft lilac neutral",
        badgeTag = "Refined"
    ),
    BURGUNDY_LUXE(
        key = "burgundy_luxe",
        displayName = "Burgundy Luxe",
        subtitle = "Rich merlot burgundy & warm antique gold",
        badgeTag = "Heritage"
    ),
    ARCTIC_SILVER(
        key = "arctic_silver",
        displayName = "Arctic Silver",
        subtitle = "Crisp glacier frost, silver & slate steel",
        badgeTag = "Minimal"
    ),
    MIDNIGHT_AURORA(
        key = "midnight_aurora",
        displayName = "Midnight Aurora",
        subtitle = "Polar night navy & luminous aurora teal",
        badgeTag = "Atmospheric"
    ),
    OCEAN_TEAL(
        key = "ocean_teal",
        displayName = "Ocean Teal",
        subtitle = "Deep marine teal, seafoam & warm sand",
        badgeTag = "Fresh"
    ),
    CHAMPAGNE_IVORY(
        key = "champagne_ivory",
        displayName = "Champagne Ivory",
        subtitle = "Warm alabaster, espresso bronze & gold",
        badgeTag = "Editorial"
    ),
    GRAPHITE_TITANIUM(
        key = "graphite_titanium",
        displayName = "Graphite Titanium",
        subtitle = "Architectural graphite & brushed titanium",
        badgeTag = "Monochrome"
    ),
    COBALT_ELECTRIC(
        key = "cobalt_electric",
        displayName = "Cobalt Electric",
        subtitle = "Vivid cobalt blue & crisp azure accents",
        badgeTag = "Modern"
    ),
    FOREST_JADE(
        key = "forest_jade",
        displayName = "Forest Jade",
        subtitle = "Natural sage linen, deep jade & sandstone",
        badgeTag = "Organic"
    ),
    ROSE_QUARTZ(
        key = "rose_quartz",
        displayName = "Rose Quartz",
        subtitle = "Soft blush ivory & refined rose berry",
        badgeTag = "Elegant"
    ),
    COPPER_BRONZE(
        key = "copper_bronze",
        displayName = "Copper Bronze",
        subtitle = "Warm parchment, burnished copper & umber",
        badgeTag = "Artisan"
    ),
    INDIGO_ROYALE(
        key = "indigo_royale",
        displayName = "Indigo Royale",
        subtitle = "Deep twilight indigo & soft amber accent",
        badgeTag = "Classic"
    );

    companion object {
        fun fromKey(key: String?): FinoraThemeFamily = when (key) {
            "emerald_prestige", "emerald_luxe", "emerald_ivory" -> EMERALD_PRESTIGE
            "obsidian_gold", "midnight_gold", "midnight_luxe" -> OBSIDIAN_GOLD
            "royal_sapphire" -> ROYAL_SAPPHIRE
            "deep_amethyst", "royal_violet", "violet_slate" -> DEEP_AMETHYST
            "burgundy_luxe", "ruby_prestige" -> BURGUNDY_LUXE
            "arctic_silver" -> ARCTIC_SILVER
            "midnight_aurora", "graphite_neon" -> MIDNIGHT_AURORA
            "ocean_teal" -> OCEAN_TEAL
            "champagne_ivory" -> CHAMPAGNE_IVORY
            "graphite_titanium" -> GRAPHITE_TITANIUM
            "cobalt_electric", "ocean_electric", "ocean_blue" -> COBALT_ELECTRIC
            "forest_jade", "forest_earth", "forest_sand" -> FOREST_JADE
            "rose_quartz" -> ROSE_QUARTZ
            "copper_bronze", "coral_sunset" -> COPPER_BRONZE
            "indigo_royale" -> INDIGO_ROYALE
            else -> EMERALD_PRESTIGE
        }
    }
}

sealed interface PreferencesLoadState {
    data object Loading : PreferencesLoadState
    data class Loaded(val preferences: UserUiPreferences) : PreferencesLoadState
}

data class UserUiPreferences(
    val themeFamily: FinoraThemeFamily = FinoraThemeFamily.EMERALD_PRESTIGE,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val activeWorkspace: WorkspaceType = WorkspaceType.PERSONAL,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val primaryCurrency: String = BrandConfig.PRIMARY_REPORTING_CURRENCY,
    val countryCode: String = "IN",
    val dateFormatPattern: String = DateFormatPattern.DMY_SLASH.pattern,
    val timeZoneId: String = "",
    val firstDayOfWeek: Int = Calendar.MONDAY,
    val digitGrouping: DigitGroupingStyle = DigitGroupingStyle.INDIAN,
    val currencyPlacement: CurrencySymbolPlacement = CurrencySymbolPlacement.PREFIX,
    val decimalPrecision: Int = 2,
    val reducedMotion: Boolean = false,
    val soundEffectsEnabled: Boolean = true,
    val soundVolume: Float = 0.85f,
    val hapticFeedbackEnabled: Boolean = true,
    val hideBalanceOnDashboard: Boolean = false,
    val hideKhataBalances: Boolean = false,
    val hideLockScreenAmounts: Boolean = true,
    val notificationVibrationEnabled: Boolean = true,
    val notificationSoundEnabled: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietHoursWindow: String = "22:00 – 07:00",
    val disabledNotificationIds: Set<String> = setOf(NotificationCategory.SAVINGS_GOAL_UPDATES.id),
    val incomeRemindersEnabled: Boolean = true,
    val expenseRemindersEnabled: Boolean = true,
    val dailyExpenseReminderEnabled: Boolean = true,
    val generalActivityRemindersEnabled: Boolean = true,
    val welcomeCompleted: Boolean = false,
    val onboardingCompletedUid: String = "",
    val onboardingCompletedUids: Set<String> = emptySet(),
    val preferencesUpdatedAtMs: Long = 0L,
    val notificationSettingsUpdatedAtMs: Long = 0L,
    val firstLaunchAdFreeStartEpochMs: Long = 0L,
    val lastObservedAdFreeClockEpochMs: Long = 0L,
    val biometricLockEnabled: Boolean = false,
    val appPinEnabled: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.ONE_MINUTE,
    val preventRecentsPreview: Boolean = true,
    val lastSuccessfulSyncEpochMs: Long = 0L
) {
    fun resolvedTimeZoneId(): String = timeZoneId.ifBlank { TimeZone.getDefault().id }

    fun resolvedCountryConfig(): CountryRegionConfig = CountryRegionCatalog.findByIso(countryCode)

    fun isOnboardingCompletedFor(uid: String?): Boolean =
        !uid.isNullOrBlank() && (onboardingCompletedUid == uid || onboardingCompletedUids.contains(uid))

    /**
     * Fails closed (returns true / ad-free) until first-registration/first-launch timestamp is persisted
     * AND at least 24 hours have elapsed. Guards against device clock rollback via monotonic high-water mark.
     */
    fun isWithinFirst24Hours(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        return com.example.core.ads.FinoraAdConfig.isAdFreeWindowActive(
            firstLaunchEpochMs = firstLaunchAdFreeStartEpochMs,
            nowEpochMs = nowEpochMs,
            lastObservedEpochMs = lastObservedAdFreeClockEpochMs
        )
    }
}

private val Context.finoraPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "aureva_ui_preferences"
)

class PreferencesStore(private val context: Context) {
    private object Keys {
        val THEME_FAMILY = stringPreferencesKey("theme_family")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACTIVE_WORKSPACE = stringPreferencesKey("active_workspace")
        val LANGUAGE = stringPreferencesKey("language")
        val PRIMARY_CURRENCY = stringPreferencesKey("primary_currency")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val SOUND_EFFECTS_ENABLED = booleanPreferencesKey("sound_effects_enabled")
        val SOUND_VOLUME = floatPreferencesKey("sound_volume")
        val HAPTIC_FEEDBACK_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
        val HIDE_BALANCE_ON_DASHBOARD = booleanPreferencesKey("hide_balance_on_dashboard")
        val HIDE_KHATA_BALANCES = booleanPreferencesKey("hide_khata_balances")
        val HIDE_LOCK_SCREEN_AMOUNTS = booleanPreferencesKey("hide_lock_screen_amounts")
        val NOTIFICATION_VIBRATION_ENABLED = booleanPreferencesKey("notification_vibration_enabled")
        val NOTIFICATION_SOUND_ENABLED = booleanPreferencesKey("notification_sound_enabled")
        val QUIET_HOURS_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_HOURS_WINDOW = stringPreferencesKey("quiet_hours_window")
        val DISABLED_NOTIFICATIONS = stringPreferencesKey("disabled_notifications_csv")
        val INCOME_REMINDERS_ENABLED = booleanPreferencesKey("smart_income_reminders_enabled")
        val EXPENSE_REMINDERS_ENABLED = booleanPreferencesKey("smart_expense_reminders_enabled")
        val DAILY_EXPENSE_REMINDER_ENABLED = booleanPreferencesKey("smart_daily_expense_reminder_enabled")
        val GENERAL_ACTIVITY_REMINDERS_ENABLED = booleanPreferencesKey("smart_general_activity_reminders_enabled")
        val WELCOME_COMPLETED = booleanPreferencesKey("welcome_completed")
        val ONBOARDING_COMPLETED_UID = stringPreferencesKey("onboarding_completed_uid")
        val ONBOARDING_COMPLETED_UIDS = stringPreferencesKey("onboarding_completed_uids_csv")
        val PREFERENCES_UPDATED_AT_MS = androidx.datastore.preferences.core.longPreferencesKey("preferences_updated_at_ms")
        val NOTIFICATION_SETTINGS_UPDATED_AT_MS = androidx.datastore.preferences.core.longPreferencesKey("notification_settings_updated_at_ms")
        val FIRST_LAUNCH_AD_FREE_START_MS = androidx.datastore.preferences.core.longPreferencesKey("first_launch_ad_free_start_ms")
        val LAST_OBSERVED_AD_FREE_CLOCK_MS = androidx.datastore.preferences.core.longPreferencesKey("last_observed_ad_free_clock_ms")
        val SYNC_QUEUE_SNAPSHOT = stringPreferencesKey("sync_queue_snapshot")
        val INSTALLATION_DEVICE_ID = stringPreferencesKey("installation_device_id")
        val LAST_FCM_TOKEN = stringPreferencesKey("last_fcm_token")
        val COUNTRY_CODE = stringPreferencesKey("country_code")
        val DATE_FORMAT_PATTERN = stringPreferencesKey("date_format_pattern")
        val TIME_ZONE_ID = stringPreferencesKey("time_zone_id")
        val FIRST_DAY_OF_WEEK = androidx.datastore.preferences.core.intPreferencesKey("first_day_of_week")
        val DIGIT_GROUPING = stringPreferencesKey("digit_grouping")
        val CURRENCY_PLACEMENT = stringPreferencesKey("currency_placement")
        val DECIMAL_PRECISION = androidx.datastore.preferences.core.intPreferencesKey("decimal_precision")
        val BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
        val APP_PIN_ENABLED = booleanPreferencesKey("app_pin_enabled")
        val AUTO_LOCK_TIMEOUT = stringPreferencesKey("auto_lock_timeout")
        val PREVENT_RECENTS_PREVIEW = booleanPreferencesKey("prevent_recents_preview")
        val LAST_SUCCESSFUL_SYNC_MS = androidx.datastore.preferences.core.longPreferencesKey("last_successful_sync_ms")
    }

    val preferencesFlow: Flow<UserUiPreferences> = context.finoraPreferencesDataStore.data.map { prefs ->
        val disabledCsv = prefs[Keys.DISABLED_NOTIFICATIONS]
        val disabledSet = if (disabledCsv == null) {
            setOf(NotificationCategory.SAVINGS_GOAL_UPDATES.id)
        } else if (disabledCsv.isBlank()) {
            emptySet()
        } else {
            disabledCsv.split(",").filter { it.isNotBlank() }.toSet()
        }

        val legacyOnboardedUid = prefs[Keys.ONBOARDING_COMPLETED_UID].orEmpty()
        val multiOnboardedUids = buildSet {
            if (legacyOnboardedUid.isNotBlank()) add(legacyOnboardedUid)
            prefs[Keys.ONBOARDING_COMPLETED_UIDS].orEmpty()
                .split(",")
                .filter { it.isNotBlank() }
                .forEach { add(it) }
        }

        val resolvedCurrency = prefs[Keys.PRIMARY_CURRENCY] ?: BrandConfig.PRIMARY_REPORTING_CURRENCY
        val defaultGrouping = if (resolvedCurrency == "INR") DigitGroupingStyle.INDIAN else DigitGroupingStyle.INTERNATIONAL
        UserUiPreferences(
            themeFamily = FinoraThemeFamily.fromKey(prefs[Keys.THEME_FAMILY]),
            themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            activeWorkspace = WorkspaceType.entries.firstOrNull { it.id == prefs[Keys.ACTIVE_WORKSPACE] }
                ?: WorkspaceType.PERSONAL,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            primaryCurrency = resolvedCurrency,
            countryCode = prefs[Keys.COUNTRY_CODE] ?: "IN",
            dateFormatPattern = prefs[Keys.DATE_FORMAT_PATTERN] ?: DateFormatPattern.DMY_SLASH.pattern,
            timeZoneId = prefs[Keys.TIME_ZONE_ID].orEmpty(),
            firstDayOfWeek = prefs[Keys.FIRST_DAY_OF_WEEK] ?: Calendar.MONDAY,
            digitGrouping = prefs[Keys.DIGIT_GROUPING]?.let { DigitGroupingStyle.fromKey(it) } ?: defaultGrouping,
            currencyPlacement = prefs[Keys.CURRENCY_PLACEMENT]?.let { CurrencySymbolPlacement.fromKey(it) }
                ?: CurrencySymbolPlacement.PREFIX,
            decimalPrecision = (prefs[Keys.DECIMAL_PRECISION] ?: CountryRegionCatalog.currencyScale(resolvedCurrency)).coerceIn(0, 4),
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS_ENABLED] ?: true,
            soundVolume = (prefs[Keys.SOUND_VOLUME] ?: 0.85f).coerceIn(0.1f, 1.0f),
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK_ENABLED] ?: true,
            hideBalanceOnDashboard = prefs[Keys.HIDE_BALANCE_ON_DASHBOARD] ?: false,
            hideKhataBalances = prefs[Keys.HIDE_KHATA_BALANCES] ?: false,
            hideLockScreenAmounts = prefs[Keys.HIDE_LOCK_SCREEN_AMOUNTS] ?: true,
            notificationVibrationEnabled = prefs[Keys.NOTIFICATION_VIBRATION_ENABLED] ?: true,
            notificationSoundEnabled = prefs[Keys.NOTIFICATION_SOUND_ENABLED] ?: true,
            quietHoursEnabled = prefs[Keys.QUIET_HOURS_ENABLED] ?: false,
            quietHoursWindow = prefs[Keys.QUIET_HOURS_WINDOW] ?: "22:00 – 07:00",
            disabledNotificationIds = disabledSet,
            incomeRemindersEnabled = prefs[Keys.INCOME_REMINDERS_ENABLED] ?: true,
            expenseRemindersEnabled = prefs[Keys.EXPENSE_REMINDERS_ENABLED] ?: true,
            dailyExpenseReminderEnabled = prefs[Keys.DAILY_EXPENSE_REMINDER_ENABLED] ?: true,
            generalActivityRemindersEnabled = prefs[Keys.GENERAL_ACTIVITY_REMINDERS_ENABLED] ?: true,
            welcomeCompleted = prefs[Keys.WELCOME_COMPLETED] ?: false,
            onboardingCompletedUid = legacyOnboardedUid,
            onboardingCompletedUids = multiOnboardedUids,
            preferencesUpdatedAtMs = prefs[Keys.PREFERENCES_UPDATED_AT_MS] ?: 0L,
            notificationSettingsUpdatedAtMs = prefs[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] ?: 0L,
            firstLaunchAdFreeStartEpochMs = prefs[Keys.FIRST_LAUNCH_AD_FREE_START_MS] ?: 0L,
            lastObservedAdFreeClockEpochMs = prefs[Keys.LAST_OBSERVED_AD_FREE_CLOCK_MS] ?: 0L,
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK_ENABLED] ?: false,
            appPinEnabled = prefs[Keys.APP_PIN_ENABLED] ?: false,
            autoLockTimeout = AutoLockTimeout.fromKey(prefs[Keys.AUTO_LOCK_TIMEOUT]),
            preventRecentsPreview = prefs[Keys.PREVENT_RECENTS_PREVIEW] ?: true,
            lastSuccessfulSyncEpochMs = prefs[Keys.LAST_SUCCESSFUL_SYNC_MS] ?: 0L
        )
    }

    /**
     * Emits [PreferencesLoadState.Loaded] strictly after DataStore has read persisted disk state.
     * Prevents cold-start flash of default balances (when hidden) or onboarding screens.
     */
    val preferencesLoadStateFlow: Flow<PreferencesLoadState> = preferencesFlow.map { loaded ->
        PreferencesLoadState.Loaded(loaded)
    }

    suspend fun setThemeFamily(family: FinoraThemeFamily, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.THEME_FAMILY] = family.key
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setThemeMode(mode: ThemeMode, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.THEME_MODE] = mode.key
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setWorkspace(workspace: WorkspaceType, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.ACTIVE_WORKSPACE] = workspace.id
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setLanguage(language: AppLanguage, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.LANGUAGE] = language.code
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setPrimaryCurrency(currencyCode: String, updatedAtMs: Long = System.currentTimeMillis()) {
        val clean = currencyCode.trim().uppercase().take(3)
        if (clean.length == 3) {
            context.finoraPreferencesDataStore.edit {
                it[Keys.PRIMARY_CURRENCY] = clean
                it[Keys.DECIMAL_PRECISION] = CountryRegionCatalog.currencyScale(clean)
                it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
            }
        }
    }

    suspend fun applyCountryRegionConfig(
        config: CountryRegionConfig,
        overrideCurrency: String? = null,
        overrideLanguage: AppLanguage? = null,
        updatedAtMs: Long = System.currentTimeMillis()
    ) {
        val chosenCurrency = overrideCurrency?.trim()?.uppercase()?.takeIf { it.length == 3 } ?: config.defaultCurrency
        val chosenLanguage = overrideLanguage ?: config.defaultLanguage
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs[Keys.COUNTRY_CODE] = config.isoCode
            prefs[Keys.PRIMARY_CURRENCY] = chosenCurrency
            prefs[Keys.LANGUAGE] = chosenLanguage.code
            prefs[Keys.DATE_FORMAT_PATTERN] = config.dateFormatPattern.pattern
            prefs[Keys.TIME_ZONE_ID] = config.defaultTimeZoneId
            prefs[Keys.FIRST_DAY_OF_WEEK] = config.firstDayOfWeek
            prefs[Keys.DIGIT_GROUPING] = config.digitGrouping.key
            prefs[Keys.CURRENCY_PLACEMENT] = config.currencyPlacement.key
            prefs[Keys.DECIMAL_PRECISION] = CountryRegionCatalog.currencyScale(chosenCurrency)
            prefs[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setRegionalFormatting(
        countryCode: String? = null,
        dateFormatPattern: String? = null,
        timeZoneId: String? = null,
        firstDayOfWeek: Int? = null,
        digitGrouping: DigitGroupingStyle? = null,
        currencyPlacement: CurrencySymbolPlacement? = null,
        decimalPrecision: Int? = null,
        updatedAtMs: Long = System.currentTimeMillis()
    ) {
        context.finoraPreferencesDataStore.edit { prefs ->
            countryCode?.trim()?.uppercase()?.takeIf { it.length == 2 }?.let { prefs[Keys.COUNTRY_CODE] = it }
            dateFormatPattern?.trim()?.takeIf { it.isNotEmpty() }?.let { prefs[Keys.DATE_FORMAT_PATTERN] = it }
            timeZoneId?.trim()?.let { prefs[Keys.TIME_ZONE_ID] = it }
            if (firstDayOfWeek != null && (firstDayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY)) {
                prefs[Keys.FIRST_DAY_OF_WEEK] = firstDayOfWeek
            }
            if (digitGrouping != null) prefs[Keys.DIGIT_GROUPING] = digitGrouping.key
            if (currencyPlacement != null) prefs[Keys.CURRENCY_PLACEMENT] = currencyPlacement.key
            if (decimalPrecision != null) prefs[Keys.DECIMAL_PRECISION] = decimalPrecision.coerceIn(0, 4)
            prefs[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setReducedMotion(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.REDUCED_MOTION] = enabled
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setSoundEffectsEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.SOUND_EFFECTS_ENABLED] = enabled
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setSoundVolume(volume: Float, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.SOUND_VOLUME] = volume.coerceIn(0.1f, 1.0f)
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.HAPTIC_FEEDBACK_ENABLED] = enabled
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setHideBalanceOnDashboard(hidden: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.HIDE_BALANCE_ON_DASHBOARD] = hidden
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setHideKhataBalances(hidden: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.HIDE_KHATA_BALANCES] = hidden
            it[Keys.PREFERENCES_UPDATED_AT_MS] = updatedAtMs
        }
    }

    /**
     * Records the first-launch timestamp once and never resets it on subsequent launches or updates.
     * Also advances a monotonic clock high-water mark so rolling back the device clock cannot extend the window.
     */
    suspend fun ensureFirstLaunchAdFreeStartRecorded(nowEpochMs: Long = System.currentTimeMillis()): Long {
        val safeNow = nowEpochMs.coerceAtLeast(1L)
        context.finoraPreferencesDataStore.edit { prefs ->
            val current = prefs[Keys.FIRST_LAUNCH_AD_FREE_START_MS] ?: 0L
            if (current <= 0L) {
                prefs[Keys.FIRST_LAUNCH_AD_FREE_START_MS] = safeNow
            }
            val highWater = prefs[Keys.LAST_OBSERVED_AD_FREE_CLOCK_MS] ?: 0L
            if (safeNow > highWater) {
                prefs[Keys.LAST_OBSERVED_AD_FREE_CLOCK_MS] = safeNow
            }
        }
        return context.finoraPreferencesDataStore.data.first()[Keys.FIRST_LAUNCH_AD_FREE_START_MS] ?: safeNow
    }

    /**
     * Anchors the 24-hour grace period to the earliest trustworthy registration timestamp (cloud userProfile.createdAt),
     * preventing existing accounts older than 24h from receiving repeated ad-free resets on reinstall while
     * preserving the full 24h grace period for genuinely newly registered users.
     */
    suspend fun anchorAdFreeStartWithCloudRegistration(cloudCreatedAtEpochMs: Long) {
        if (cloudCreatedAtEpochMs <= 0L) return
        context.finoraPreferencesDataStore.edit { prefs ->
            val existing = prefs[Keys.FIRST_LAUNCH_AD_FREE_START_MS] ?: 0L
            if (existing <= 0L || cloudCreatedAtEpochMs < existing) {
                prefs[Keys.FIRST_LAUNCH_AD_FREE_START_MS] = cloudCreatedAtEpochMs
            }
        }
    }

    internal suspend fun setFirstLaunchAdFreeStartForTesting(epochMs: Long, lastObservedClockMs: Long = 0L) {
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs[Keys.FIRST_LAUNCH_AD_FREE_START_MS] = epochMs
            if (lastObservedClockMs > 0L) {
                prefs[Keys.LAST_OBSERVED_AD_FREE_CLOCK_MS] = lastObservedClockMs
            } else {
                prefs.remove(Keys.LAST_OBSERVED_AD_FREE_CLOCK_MS)
            }
        }
    }

    suspend fun setHideLockScreenAmounts(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.HIDE_LOCK_SCREEN_AMOUNTS] = enabled
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setNotificationVibrationEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.NOTIFICATION_VIBRATION_ENABLED] = enabled
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setNotificationSoundEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.NOTIFICATION_SOUND_ENABLED] = enabled
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setIncomeRemindersEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.INCOME_REMINDERS_ENABLED] = enabled
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setExpenseRemindersEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.EXPENSE_REMINDERS_ENABLED] = enabled
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setDailyExpenseReminderEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.DAILY_EXPENSE_REMINDER_ENABLED] = enabled
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setGeneralActivityRemindersEnabled(enabled: Boolean, updatedAtMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.GENERAL_ACTIVITY_REMINDERS_ENABLED] = enabled
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.BIOMETRIC_LOCK_ENABLED] = enabled
        }
    }

    suspend fun setAppPinEnabled(enabled: Boolean) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.APP_PIN_ENABLED] = enabled
        }
    }

    suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.AUTO_LOCK_TIMEOUT] = timeout.key
        }
    }

    suspend fun setPreventRecentsPreview(enabled: Boolean) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.PREVENT_RECENTS_PREVIEW] = enabled
        }
    }

    suspend fun recordLastSuccessfulSync(epochMs: Long = System.currentTimeMillis()) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.LAST_SUCCESSFUL_SYNC_MS] = epochMs.coerceAtLeast(0L)
        }
    }

    suspend fun setQuietHours(
        enabled: Boolean,
        window: String = "22:00 – 07:00",
        updatedAtMs: Long = System.currentTimeMillis()
    ) {
        context.finoraPreferencesDataStore.edit {
            it[Keys.QUIET_HOURS_ENABLED] = enabled
            it[Keys.QUIET_HOURS_WINDOW] = window
            it[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    suspend fun setWelcomeCompleted(completed: Boolean) {
        context.finoraPreferencesDataStore.edit { it[Keys.WELCOME_COMPLETED] = completed }
    }

    suspend fun setOnboardingCompletedFor(uid: String) {
        val clean = uid.trim()
        if (clean.isEmpty()) return
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED_UID] = clean
            val existing = prefs[Keys.ONBOARDING_COMPLETED_UIDS].orEmpty()
                .split(",")
                .filter { it.isNotBlank() }
                .toMutableSet()
            existing.add(clean)
            prefs[Keys.ONBOARDING_COMPLETED_UIDS] = existing.joinToString(",")
        }
    }

    /**
     * Merges remote cloud preferences from Firestore `users/{uid}` into local DataStore
     * strictly when the remote preference timestamp is newer than local edits (preventing stale overwrites).
     * Always caches `onboardingCompleted == true` locally so returning launches never flash ProfileSetup.
     */
    suspend fun applyCloudProfilePreferencesIfNewer(
        uid: String,
        remoteUpdatedAtMs: Long,
        preferredLanguage: String?,
        preferredCurrency: String?,
        themePreference: String?,
        themeFamily: String?,
        reducedMotion: Boolean?,
        soundEffectsEnabled: Boolean?,
        soundVolume: Float?,
        hapticFeedbackEnabled: Boolean?,
        hideBalanceOnDashboard: Boolean?,
        activeWorkspaceType: String?,
        onboardingCompleted: Boolean,
        legacyFallbackUpdatedAtMs: Long = 0L,
        hideKhataBalances: Boolean? = null
    ) {
        context.finoraPreferencesDataStore.edit { prefs ->
            if (onboardingCompleted && uid.isNotBlank()) {
                prefs[Keys.ONBOARDING_COMPLETED_UID] = uid
                val existing = prefs[Keys.ONBOARDING_COMPLETED_UIDS].orEmpty()
                    .split(",")
                    .filter { it.isNotBlank() }
                    .toMutableSet()
                existing.add(uid)
                prefs[Keys.ONBOARDING_COMPLETED_UIDS] = existing.joinToString(",")
                prefs[Keys.WELCOME_COMPLETED] = true
            }

            val localTs = prefs[Keys.PREFERENCES_UPDATED_AT_MS] ?: 0L
            // Only fall back to legacy profile.updatedAt when this device has zero local preference
            // timestamp yet (fresh install). Once localTs > 0, require an explicit newer preferencesUpdatedAtMs
            // so ensureUserProfile() touching updatedAt on another device can never overwrite newer local edits.
            val effectiveRemoteTs = when {
                remoteUpdatedAtMs > 0L -> remoteUpdatedAtMs
                localTs == 0L && legacyFallbackUpdatedAtMs > 0L -> legacyFallbackUpdatedAtMs
                else -> 0L
            }
            if (effectiveRemoteTs > localTs) {
                preferredLanguage?.takeIf { it.isNotBlank() }?.let { prefs[Keys.LANGUAGE] = AppLanguage.fromCode(it).code }
                preferredCurrency?.trim()?.uppercase()?.takeIf { it.length == 3 }?.let {
                    prefs[Keys.PRIMARY_CURRENCY] = it
                    prefs[Keys.DECIMAL_PRECISION] = CountryRegionCatalog.currencyScale(it)
                }
                themePreference?.takeIf { it.isNotBlank() }?.let { prefs[Keys.THEME_MODE] = ThemeMode.fromKey(it).key }
                themeFamily?.takeIf { it.isNotBlank() }?.let { prefs[Keys.THEME_FAMILY] = FinoraThemeFamily.fromKey(it).key }
                if (reducedMotion != null) prefs[Keys.REDUCED_MOTION] = reducedMotion
                if (soundEffectsEnabled != null) prefs[Keys.SOUND_EFFECTS_ENABLED] = soundEffectsEnabled
                if (soundVolume != null) prefs[Keys.SOUND_VOLUME] = soundVolume.coerceIn(0.1f, 1.0f)
                if (hapticFeedbackEnabled != null) prefs[Keys.HAPTIC_FEEDBACK_ENABLED] = hapticFeedbackEnabled
                if (hideBalanceOnDashboard != null) prefs[Keys.HIDE_BALANCE_ON_DASHBOARD] = hideBalanceOnDashboard
                if (hideKhataBalances != null) prefs[Keys.HIDE_KHATA_BALANCES] = hideKhataBalances
                activeWorkspaceType?.let { raw ->
                    WorkspaceType.entries.firstOrNull { it.id == raw || it.name == raw }?.let { ws ->
                        prefs[Keys.ACTIVE_WORKSPACE] = ws.id
                    }
                }
                prefs[Keys.PREFERENCES_UPDATED_AT_MS] = effectiveRemoteTs
            }
        }
    }

    /**
     * Applies cloud notification preferences from `users/{uid}/notificationSettings/default`
     * when remote settings are newer than local notification setting edits.
     * Tracked independently from UI preferences so changing theme/language never suppresses
     * incoming notification-settings sync from another device.
     */
    suspend fun applyCloudNotificationSettingsIfNewer(
        remoteUpdatedAtMs: Long,
        categoryEnabled: Map<String, Boolean>,
        quietHoursEnabled: Boolean,
        quietHoursStart: String,
        quietHoursEnd: String,
        hideSensitiveAmountsOnLockScreen: Boolean
    ) {
        context.finoraPreferencesDataStore.edit { prefs ->
            val localNotifTs = prefs[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] ?: 0L
            if (remoteUpdatedAtMs > localNotifTs) {
                prefs[Keys.QUIET_HOURS_ENABLED] = quietHoursEnabled
                prefs[Keys.QUIET_HOURS_WINDOW] = "$quietHoursStart – $quietHoursEnd"
                prefs[Keys.HIDE_LOCK_SCREEN_AMOUNTS] = hideSensitiveAmountsOnLockScreen
                val disabled = NotificationCategory.entries
                    .filter { !it.isMandatorySecurity && categoryEnabled[it.id] == false }
                    .map { it.id }
                prefs[Keys.DISABLED_NOTIFICATIONS] = disabled.joinToString(",")
                prefs[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = remoteUpdatedAtMs
            }
        }
    }

    suspend fun toggleNotificationCategory(
        category: NotificationCategory,
        enabled: Boolean,
        updatedAtMs: Long = System.currentTimeMillis()
    ) {
        if (category.isMandatorySecurity) return
        context.finoraPreferencesDataStore.edit { prefs ->
            val currentCsv = prefs[Keys.DISABLED_NOTIFICATIONS]
            val current = if (currentCsv == null) {
                mutableSetOf(NotificationCategory.SAVINGS_GOAL_UPDATES.id)
            } else {
                currentCsv.split(",").filter { it.isNotBlank() }.toMutableSet()
            }
            if (enabled) current.remove(category.id) else current.add(category.id)
            prefs[Keys.DISABLED_NOTIFICATIONS] = current.joinToString(",")
            prefs[Keys.NOTIFICATION_SETTINGS_UPDATED_AT_MS] = updatedAtMs
        }
    }

    private fun userSyncQueueKey(uid: String) =
        stringPreferencesKey("sync_queue_snapshot_${uid.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)}")

    val syncQueueSnapshotFlow: Flow<String> = context.finoraPreferencesDataStore.data.map { prefs ->
        prefs[Keys.SYNC_QUEUE_SNAPSHOT].orEmpty()
    }

    fun syncQueueSnapshotFlowForUser(uid: String): Flow<String> {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return kotlinx.coroutines.flow.flowOf("")
        val key = userSyncQueueKey(cleanUid)
        return context.finoraPreferencesDataStore.data.map { prefs ->
            prefs[key].orEmpty()
        }
    }

    suspend fun saveSyncQueueSnapshot(snapshot: String) {
        context.finoraPreferencesDataStore.edit { prefs ->
            if (snapshot.isBlank()) {
                prefs.remove(Keys.SYNC_QUEUE_SNAPSHOT)
            } else {
                prefs[Keys.SYNC_QUEUE_SNAPSHOT] = snapshot
            }
        }
    }

    suspend fun saveSyncQueueSnapshotForUser(uid: String, snapshot: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        val key = userSyncQueueKey(cleanUid)
        context.finoraPreferencesDataStore.edit { prefs ->
            // Remove legacy unscoped key so no residual snapshot can ever cross account boundaries
            prefs.remove(Keys.SYNC_QUEUE_SNAPSHOT)
            if (snapshot.isBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = snapshot
            }
        }
    }

    suspend fun clearSyncQueueSnapshot() {
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs.remove(Keys.SYNC_QUEUE_SNAPSHOT)
        }
    }

    suspend fun clearSyncQueueSnapshotForUser(uid: String) {
        val cleanUid = uid.trim()
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs.remove(Keys.SYNC_QUEUE_SNAPSHOT)
            if (cleanUid.isNotEmpty()) {
                prefs.remove(userSyncQueueKey(cleanUid))
            }
        }
    }

    /**
     * Returns a stable, privacy-preserving app-scoped device identifier for this installation.
     * Generated once using cryptographically secure randomness (never hardware IMEI/SSAID)
     * and persisted in app-private DataStore so repeated app launches reuse the same device slot.
     */
    suspend fun getOrCreateInstallationDeviceId(): String {
        val existing = context.finoraPreferencesDataStore.data.first()[Keys.INSTALLATION_DEVICE_ID]
        if (!existing.isNullOrBlank() && Regex("^[a-zA-Z0-9_\\-]{12,128}$").matches(existing)) {
            return existing
        }
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        val encoded = Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        )
        val generated = "dev_android_$encoded"
        context.finoraPreferencesDataStore.edit { prefs ->
            if (prefs[Keys.INSTALLATION_DEVICE_ID].isNullOrBlank()) {
                prefs[Keys.INSTALLATION_DEVICE_ID] = generated
            }
        }
        return context.finoraPreferencesDataStore.data.first()[Keys.INSTALLATION_DEVICE_ID] ?: generated
    }

    suspend fun getLastFcmToken(): String? =
        context.finoraPreferencesDataStore.data.first()[Keys.LAST_FCM_TOKEN]?.takeIf { it.isNotBlank() }

    suspend fun saveLastFcmToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs[Keys.LAST_FCM_TOKEN] = clean
        }
    }

    suspend fun clearLastFcmToken() {
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs.remove(Keys.LAST_FCM_TOKEN)
        }
    }

    private fun seenNotificationsKey(uid: String) =
        stringPreferencesKey("seen_notifs_${uid.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)}")

    suspend fun getSeenNotificationIdsForUser(uid: String): Set<String> {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return emptySet()
        val csv = context.finoraPreferencesDataStore.data.first()[seenNotificationsKey(cleanUid)].orEmpty()
        if (csv.isBlank()) return emptySet()
        return csv.split(",").filter { it.isNotBlank() }.toSet()
    }

    suspend fun recordSeenNotificationId(uid: String, notificationId: String) {
        val cleanUid = uid.trim()
        val cleanId = notificationId.trim()
        if (cleanUid.isEmpty() || cleanId.isEmpty()) return
        val key = seenNotificationsKey(cleanUid)
        context.finoraPreferencesDataStore.edit { prefs ->
            val current = prefs[key].orEmpty()
                .split(",")
                .filter { it.isNotBlank() }
                .toMutableList()
            if (!current.contains(cleanId)) {
                current.add(cleanId)
            }
            val bounded = if (current.size > 100) current.takeLast(100) else current
            prefs[key] = bounded.joinToString(",")
        }
    }

    suspend fun clearSeenNotificationIdsForUser(uid: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs.remove(seenNotificationsKey(cleanUid))
        }
    }

    private fun recurringPaymentsKey(uid: String) =
        stringPreferencesKey("recurring_payments_${uid.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)}")

    fun recurringPaymentsJsonFlowForUser(uid: String): Flow<String> {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return kotlinx.coroutines.flow.flowOf("")
        val key = recurringPaymentsKey(cleanUid)
        return context.finoraPreferencesDataStore.data.map { prefs -> prefs[key].orEmpty() }
    }

    suspend fun saveRecurringPaymentsJsonForUser(uid: String, serializedJson: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        val key = recurringPaymentsKey(cleanUid)
        context.finoraPreferencesDataStore.edit { prefs ->
            if (serializedJson.isBlank()) prefs.remove(key) else prefs[key] = serializedJson
        }
    }

    suspend fun clearRecurringPaymentsForUser(uid: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs.remove(recurringPaymentsKey(cleanUid))
        }
    }

    private fun sanitizedUidKey(prefix: String, uid: String) =
        stringPreferencesKey("${prefix}_${uid.trim().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)}")

    fun jsonCacheFlowForUser(prefix: String, uid: String): Flow<String> {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return kotlinx.coroutines.flow.flowOf("")
        val key = sanitizedUidKey(prefix, cleanUid)
        return context.finoraPreferencesDataStore.data.map { prefs -> prefs[key].orEmpty() }
    }

    suspend fun saveJsonCacheForUser(prefix: String, uid: String, serializedJson: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        val key = sanitizedUidKey(prefix, cleanUid)
        context.finoraPreferencesDataStore.edit { prefs ->
            if (serializedJson.isBlank()) prefs.remove(key) else prefs[key] = serializedJson
        }
    }

    suspend fun clearPhase2LocalCachesForUser(uid: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isEmpty()) return
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs.remove(recurringPaymentsKey(cleanUid))
            prefs.remove(sanitizedUidKey("savings_contributions", cleanUid))
            prefs.remove(sanitizedUidKey("savings_goal_meta", cleanUid))
            prefs.remove(sanitizedUidKey("financial_reminders", cleanUid))
            prefs.remove(sanitizedUidKey("paid_recurring_keys", cleanUid))
        }
    }

    suspend fun getScheduledAlarmsJson(): String =
        context.finoraPreferencesDataStore.data.first()[stringPreferencesKey("scheduled_financial_alarms_v1")].orEmpty()

    suspend fun saveScheduledAlarmsJson(serializedJson: String) {
        val key = stringPreferencesKey("scheduled_financial_alarms_v1")
        context.finoraPreferencesDataStore.edit { prefs ->
            if (serializedJson.isBlank()) prefs.remove(key) else prefs[key] = serializedJson
        }
    }

    suspend fun getSmartActivityReminderState(uid: String): com.example.core.notifications.SmartActivityReminderState {
        val key = sanitizedUidKey("smart_activity_reminder_state_v1", uid.ifBlank { "local_device" })
        val raw = context.finoraPreferencesDataStore.data.first()[key].orEmpty()
        return com.example.core.notifications.SmartActivityReminderState.decodeJson(raw)
    }

    suspend fun saveSmartActivityReminderState(
        uid: String,
        state: com.example.core.notifications.SmartActivityReminderState
    ) {
        val key = sanitizedUidKey("smart_activity_reminder_state_v1", uid.ifBlank { "local_device" })
        context.finoraPreferencesDataStore.edit { prefs ->
            prefs[key] = state.encodeJson()
        }
    }
}
