package com.example

import com.example.core.config.BrandConfig
import com.example.core.localization.AppLanguage
import com.example.core.localization.LocalizationRegistry
import com.example.core.model.FinoraRoutes
import com.example.core.model.WorkspaceType
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationPreferencesState
import com.example.core.permissions.PermissionManager
import com.example.core.services.AiResponseState
import com.example.core.services.PlaceholderAiRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoundationDomainTest {

    @Test
    fun `brand config defines FINORA identity and 3 device limit`() {
        assertEquals("FINORA", BrandConfig.APP_NAME)
        assertEquals("FINORA", BrandConfig.WORDMARK_UPPER)
        assertEquals("Your Money. Your Control.", BrandConfig.TAGLINE_EN)
        assertEquals("INR", BrandConfig.PRIMARY_REPORTING_CURRENCY)
        assertEquals(3, BrandConfig.MAX_ACTIVE_DEVICES)
    }

    @Test
    fun `localization resolves English Hindi Hinglish and falls back cleanly`() {
        assertEquals("Dashboard", LocalizationRegistry.resolve(AppLanguage.ENGLISH, "nav.dashboard"))
        assertEquals("डैशबोर्ड", LocalizationRegistry.resolve(AppLanguage.HINDI, "nav.dashboard"))
        assertEquals("Len-Den", LocalizationRegistry.resolve(AppLanguage.HINGLISH, "nav.transactions"))
        assertEquals("missing.translation.key", LocalizationRegistry.resolve(AppLanguage.HINDI, "missing.translation.key"))
    }

    @Test
    fun `finora route registry maps distinct pages across personal family business khata and settings`() {
        assertEquals("personal/overview", FinoraRoutes.PERSONAL_OVERVIEW)
        assertEquals("family/overview", FinoraRoutes.FAMILY_OVERVIEW)
        assertEquals("business/overview", FinoraRoutes.BUSINESS_OVERVIEW)
        assertEquals("khata/overview", FinoraRoutes.KHATA_OVERVIEW)
        assertEquals("settings/appearance", FinoraRoutes.SETTINGS_APPEARANCE)
        assertEquals("notifications", FinoraRoutes.NOTIFICATIONS)
    }

    @Test
    fun `permission manager prohibits SMS Call Logs Location and Microphone`() {
        assertTrue(PermissionManager.prohibitedIds.containsAll(setOf("sms", "call_logs", "location", "microphone")))
        assertEquals(11, PermissionManager.allSpecs.size)
    }

    @Test
    fun `notification architecture covers all 9 categories and hides lock screen amounts by default`() {
        val defaults = NotificationPreferencesState()
        assertTrue(defaults.hideSensitiveAmountsOnLockScreen)
        assertFalse(defaults.pushDeliveryConfigured)
        assertEquals(9, NotificationCategory.entries.size)
        assertTrue(NotificationCategory.SECURITY_ALERTS.isMandatorySecurity)
        assertTrue(NotificationCategory.entries.contains(NotificationCategory.BUDGET_WARNINGS))
        assertTrue(NotificationCategory.entries.contains(NotificationCategory.UDHAR_PAYMENT_REMINDERS))
    }

    @Test
    fun `placeholder AI repository clearly labels preview status without fabricating user balances`() = runTest {
        val repo = PlaceholderAiRepository()
        assertFalse(repo.isLiveBackendConnected)
        val result = repo.askAssistant("Summarize my spending", WorkspaceType.BUSINESS)
        assertTrue(result is AiResponseState.SamplePreview)
        val preview = result as AiResponseState.SamplePreview
        assertEquals(WorkspaceType.BUSINESS, preview.workspace)
        assertTrue(preview.requiresFirebaseNotice.contains("Firebase"))
    }
}
