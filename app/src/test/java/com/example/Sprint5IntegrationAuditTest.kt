package com.example

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.ads.FinoraAdConfig
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.AppLanguage
import com.example.core.model.FinoraRoutes
import com.example.core.notifications.FinoraNotificationManager
import com.example.core.notifications.NotificationCategory
import com.example.core.notifications.NotificationPayloadProcessor
import com.example.core.notifications.SmartFinancialActivityReminderEngine
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.AppLockSessionPolicy
import com.example.core.security.BiometricAvailability
import com.example.core.security.EphemeralTestAesGcmCipher
import com.example.core.security.FinoraPinVault
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.security.AppLockSettingsScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * Sprint 5 Integration Audit & Regression Suite:
 * Verifies fixes and cross-module integration invariants across Dashboard,
 * Mid-session App Lock enrollment, Deep Links, AdMob placement/24h grace,
 * Notification channel vibration routing, and Android manifest/authority parity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Sprint5IntegrationAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTestPinVault(): FinoraPinVault {
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "finora_s5_vault_${UUID.randomUUID()}"
        ).apply { mkdirs() }
        return FinoraPinVault(storageDir = dir, cipher = EphemeralTestAesGcmCipher())
    }

    @Test
    fun brandNewDashboard_hidesEmptyFinancialSummaryWhileActiveUserSeesRealSummary() {
        val workspace = WorkspaceDoc(
            id = "ws_s5_brand_new",
            name = "Personal Finance",
            type = "PERSONAL",
            currency = "INR"
        )
        var isActiveUser by mutableStateOf(false)
        val activeAccounts = listOf(
            AccountDoc(
                id = "acc_1",
                workspaceId = workspace.id,
                name = "Main Bank",
                accountType = "BANK",
                currency = "INR",
                balanceMinor = 125_000_00L
            )
        )
        val activeTxs = listOf(
            TransactionDoc(
                id = "tx_inc_1",
                workspaceId = workspace.id,
                accountId = "acc_1",
                kind = "INCOME",
                amountMinor = 50_000_00L,
                currency = "INR",
                title = "Salary",
                category = "Salary",
                dateEpochMs = System.currentTimeMillis()
            ),
            TransactionDoc(
                id = "tx_exp_1",
                workspaceId = workspace.id,
                accountId = "acc_1",
                kind = "EXPENSE",
                amountMinor = 12_000_00L,
                currency = "INR",
                title = "Groceries",
                category = "Food",
                dateEpochMs = System.currentTimeMillis()
            )
        )

        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                val accounts = if (isActiveUser) activeAccounts else emptyList()
                val txs = if (isActiveUser) activeTxs else emptyList()
                PersonalOverviewScreen(
                    workspace = workspace,
                    role = WorkspaceRole.OWNER,
                    canWrite = true,
                    accountsState = CloudUiState.Success(accounts),
                    transactionsState = CloudUiState.Success(txs),
                    khataEntriesState = CloudUiState.Success(emptyList()),
                    cashflow = FinoraDomainEngine.computeRealCashflow(
                        txs.map {
                            FinoraDomainEngine.TxCalculationInput(
                                kind = it.kind,
                                reportingInrMinor = it.amountMinor,
                                category = it.category,
                                dateEpochMs = it.dateEpochMs
                            )
                        }
                    ),
                    primaryCurrency = "INR",
                    onNavigate = {},
                    workspacesLoading = false,
                    userDisplayName = "Harendra"
                )
            }
        }
        composeRule.waitForIdle()

        // Brand-new user MUST NOT see misleading empty FINANCIAL SUMMARY / period filter / empty charts
        assertEquals(0, composeRule.onAllNodesWithText("FINANCIAL SUMMARY").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("overview_open_income_module").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("overview_open_expenses_module").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasTestTag("overview_add_first_account_cta"))
        composeRule.onNodeWithTag("overview_add_first_account_cta").assertIsDisplayed()

        // Transition to an active user with real data -> FINANCIAL SUMMARY and Income/Expense modules appear
        composeRule.runOnUiThread { isActiveUser = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasTestTag("overview_open_income_module"))
        composeRule.onNodeWithTag("overview_open_income_module").assertIsDisplayed()
        composeRule.onNodeWithTag("personal_overview_screen")
            .performScrollToNode(hasTestTag("overview_open_expenses_module"))
        composeRule.onNodeWithTag("overview_open_expenses_module").assertIsDisplayed()
    }

    @Test
    fun midSessionAppLockEnrollment_preservesUnlockedSessionSoRecoveryCodeStepCompletes() {
        val vault = createTestPinVault()
        val uid = "uid_sprint5_mid_session"
        var prefs by mutableStateOf(UserUiPreferences(biometricLockEnabled = false, appPinEnabled = false))
        var sessionUnlocked by mutableStateOf(false)
        var gateInterruptedEnrollment by mutableStateOf(false)

        composeRule.setContent {
            val hasActivePin = prefs.appPinEnabled && vault.hasPin(uid)
            val isAppLockEnabled = AppLockSessionPolicy.isAnyLockEnabled(
                biometricEnabled = prefs.biometricLockEnabled,
                pinConfigured = hasActivePin
            )
            // Exact MainActivity Sprint 5 session-unlock invariant
            LaunchedEffect(uid, isAppLockEnabled) {
                if (!isAppLockEnabled) {
                    sessionUnlocked = true
                }
            }

            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                if (isAppLockEnabled && !sessionUnlocked) {
                    gateInterruptedEnrollment = true
                } else {
                    AppLockSettingsScreen(
                        uid = uid,
                        preferences = prefs,
                        pinVault = vault,
                        onSetBiometricEnabled = { enabled ->
                            prefs = prefs.copy(biometricLockEnabled = enabled)
                        },
                        onSetPinConfigured = { enabled ->
                            prefs = prefs.copy(appPinEnabled = enabled)
                        },
                        onSetAutoLockTimeout = { prefs = prefs.copy(autoLockTimeout = it) },
                        onSetPreventRecentsPreview = { prefs = prefs.copy(preventRecentsPreview = it) },
                        onBack = {},
                        biometricAvailabilityOverride = BiometricAvailability.AVAILABLE,
                        onAuthenticateBiometricOverride = { onSuccess, _, _ -> onSuccess() }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("Active session without App Lock must be marked unlocked", sessionUnlocked)

        // Step 1: Enable Biometric -> launches Mandatory Backup PIN step
        composeRule.onNodeWithTag("app_lock_biometric_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_pin_wizard_create").assertIsDisplayed()

        // Step 2: Create & confirm 4-digit backup PIN (writes PIN + flips appPinEnabled = true)
        listOf("2", "4", "6", "8").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_confirm_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        listOf("2", "4", "6", "8").forEach { d ->
            composeRule.onNodeWithTag("wizard_pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_pin_wizard_create_confirm_button").performScrollTo().performClick()

        // Step 3: One-Time Recovery Code screen MUST remain mounted and NOT be interrupted by AppLockGateScreen
        composeRule.waitUntil(timeoutMillis = 8_000L) {
            composeRule.onAllNodesWithTag("app_lock_settings_recovery_code_screen").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(
            "AppLockGateScreen must NOT interrupt Step 3 Recovery Code display during mid-session enrollment",
            gateInterruptedEnrollment
        )
        composeRule.onNodeWithTag("app_lock_settings_recovery_code_screen").assertIsDisplayed()
        assertTrue(prefs.appPinEnabled)
        assertTrue(vault.hasPin(uid))
    }

    @Test
    fun deepLinkSanitizerAndNotificationProcessor_enforceStrictRouteAllowlist() {
        val validRoutes = listOf(
            FinoraRoutes.PERSONAL_CALENDAR,
            FinoraRoutes.PERSONAL_INCOME,
            FinoraRoutes.PERSONAL_EXPENSES,
            FinoraRoutes.PERSONAL_RECURRING,
            FinoraRoutes.PERSONAL_REPORTS,
            FinoraRoutes.KHATA_OVERVIEW,
            FinoraRoutes.khataPersonLedger("party_abc_123")
        )
        validRoutes.forEach { route ->
            assertEquals(route, FinoraDeepLinkSanitizer.sanitize(route))
            assertEquals(route, NotificationPayloadProcessor.resolveSafeDeepLink(route))
        }

        val invalidRoutes = listOf(
            "https://evil.example/phish",
            "personal/../settings/security",
            "file:///etc/passwd",
            "javascript:alert(1)",
            "unknown/unlisted/route"
        )
        invalidRoutes.forEach { bad ->
            assertNull("Sanitizer must reject '$bad'", FinoraDeepLinkSanitizer.sanitize(bad))
            assertEquals(
                "NotificationProcessor must fall back to NOTIFICATIONS for '$bad'",
                FinoraRoutes.NOTIFICATIONS,
                NotificationPayloadProcessor.resolveSafeDeepLink(bad)
            )
        }
    }

    @Test
    fun adMobConfig_enforcesSingleOverviewPlacementAnd24hGraceWithRollbackProtection() {
        assertEquals(setOf(FinoraRoutes.PERSONAL_OVERVIEW), FinoraAdConfig.APPROVED_BANNER_ROUTES)
        assertTrue(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_OVERVIEW))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.KHATA_OVERVIEW))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_PDF_REPORTS))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_CALENDAR))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_SECURITY))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute("auth"))

        assertEquals(FinoraAdConfig.DEBUG_TEST_BANNER_AD_UNIT_ID, FinoraAdConfig.bannerAdUnitId(isDebugBuild = true))
        assertEquals(FinoraAdConfig.PRODUCTION_OVERVIEW_BANNER_AD_UNIT_ID, FinoraAdConfig.bannerAdUnitId(isDebugBuild = false))

        val start = 1_700_000_000_000L
        val twelveHours = 12L * 60L * 60L * 1000L
        val twentyFourHours = 24L * 60L * 60L * 1000L
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(firstLaunchEpochMs = 0L, nowEpochMs = start))
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(firstLaunchEpochMs = start, nowEpochMs = start + twelveHours))
        assertFalse(FinoraAdConfig.isAdFreeWindowActive(firstLaunchEpochMs = start, nowEpochMs = start + twentyFourHours))
        // Clock rolled back after 25 hours -> monotonic guard keeps ad-free window expired
        assertFalse(
            FinoraAdConfig.isAdFreeWindowActive(
                firstLaunchEpochMs = start,
                nowEpochMs = start + twelveHours,
                lastObservedEpochMs = start + twentyFourHours + 3_600_000L
            )
        )
    }

    @Test
    fun notificationChannelRouting_resolvesDistinctSoundAndVibrationVariants() {
        val cat = NotificationCategory.SECURITY_ALERTS
        assertEquals(cat.id, FinoraNotificationManager.channelIdFor(cat, soundEnabled = true, vibrationEnabled = true))
        assertEquals("${cat.id}_novib", FinoraNotificationManager.channelIdFor(cat, soundEnabled = true, vibrationEnabled = false))
        assertEquals("${cat.id}_vibonly", FinoraNotificationManager.channelIdFor(cat, soundEnabled = false, vibrationEnabled = true))
        assertEquals("${cat.id}_silent", FinoraNotificationManager.channelIdFor(cat, soundEnabled = false, vibrationEnabled = false))

        val smartBase = SmartFinancialActivityReminderEngine.SMART_CHANNEL_CATEGORY_ID
        assertEquals(smartBase, FinoraNotificationManager.channelIdForBase(smartBase, soundEnabled = true, vibrationEnabled = true))
        assertEquals("${smartBase}_novib", FinoraNotificationManager.channelIdForBase(smartBase, soundEnabled = true, vibrationEnabled = false))
        assertEquals("${smartBase}_vibonly", FinoraNotificationManager.channelIdForBase(smartBase, soundEnabled = false, vibrationEnabled = true))
        assertEquals("${smartBase}_silent", FinoraNotificationManager.channelIdForBase(smartBase, soundEnabled = false, vibrationEnabled = false))
    }

    @Test
    fun androidIdentity_preservesApplicationIdAndDeclaredFileProviderAuthority() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.aistudio.aureva.kxqmzp", BuildConfig.APPLICATION_ID)
        val expectedAuthority = "${context.packageName}.fileprovider"
        val providerInfo = context.packageManager.resolveContentProvider(
            expectedAuthority,
            PackageManager.GET_META_DATA
        )
        assertNotNull("FileProvider must be registered for $expectedAuthority", providerInfo)
        assertFalse("FileProvider must not be exported", providerInfo!!.exported)
    }
}
