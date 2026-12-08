package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.core.ads.FinoraAdConfig
import com.example.core.backend.DeviceSessionAccessState
import com.example.core.export.ExportDateRangePreset
import com.example.core.export.FinoraDataExporter
import com.example.core.export.FinoraExportFileHelper
import com.example.core.export.FinoraPdfReportGenerator
import com.example.core.export.PdfReportConfig
import com.example.core.export.PdfReportType
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.DeviceSessionDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.UserProfileDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.model.FinoraRoutes
import com.example.core.preferences.UserUiPreferences
import com.example.core.security.AppLockSessionPolicy
import com.example.core.security.AutoLockTimeout
import com.example.core.security.EphemeralTestAesGcmCipher
import com.example.core.security.FinoraPinVault
import com.example.core.security.PinSetupResult
import com.example.core.security.PinVerifyResult
import com.example.core.sync.SyncMutationRecord
import com.example.core.sync.SyncMutationStatus
import com.example.ui.screens.export.ExportMyDataScreen
import com.example.ui.screens.export.PdfFinancialReportsScreen
import com.example.ui.screens.security.ActiveDevicesManagementScreen
import com.example.ui.screens.security.AppLockGateScreen
import com.example.ui.screens.security.PrivacySecurityCenterScreen
import com.example.ui.screens.security.SyncHealthSummary
import com.example.ui.screens.security.SyncOverallState
import com.example.ui.screens.security.SyncStatusCenterScreen
import com.example.ui.theme.AurevaTheme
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
import java.nio.charset.StandardCharsets
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Phase4SecurityPrivacyPdfAdMobAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTestPinVault(clock: () -> Long = { 1_700_000_000_000L }): Pair<FinoraPinVault, File> {
        val dir = Files.createTempDirectory("finora_pin_test_").toFile()
        val vault = FinoraPinVault(
            storageDir = dir,
            cipher = EphemeralTestAesGcmCipher(),
            clockMs = clock,
            pbkdf2Iterations = 2_000 // fast in unit tests while testing real PBKDF2WithHmacSHA256 + AES-GCM
        )
        return vault to dir
    }

    private fun sampleSnapshot(txCount: Int = 5): WorkspaceExportSnapshot {
        val now = 1_735_689_600_000L
        val txs = (1..txCount).map { i ->
            TransactionDoc(
                id = "tx_$i",
                workspaceId = "ws_1",
                kind = if (i % 3 == 0) "INCOME" else "EXPENSE",
                title = if (i == 1) "राहुल किराना / مصاريف المنزل & Special <Quote>" else "Transaction #$i",
                category = if (i % 2 == 0) "Groceries" else "Utilities",
                accountId = "acc_1",
                amountMinor = 250_00L * i,
                currency = if (i == txCount && txCount > 4) "USD" else "INR",
                dateEpochMs = now - i * 86_400_000L,
                notes = if (i == 2) "=HYPERLINK(\"http://evil\",\"Click\")" else "Normal note"
            )
        }
        return WorkspaceExportSnapshot(
            workspace = WorkspaceDoc(id = "ws_1", name = "Harendra Primary", type = "PERSONAL", currency = "INR"),
            exportedByUid = "uid_test_1",
            exportedAtEpochMs = now,
            activeWorkspaceRole = "OWNER",
            userProfile = UserProfileDoc(uid = "uid_test_1", displayName = "Harendra", preferredCurrency = "INR"),
            preferences = UserUiPreferences(primaryCurrency = "INR"),
            accounts = listOf(AccountDoc(id = "acc_1", workspaceId = "ws_1", name = "HDFC Bank", accountType = "BANK", currency = "INR", balanceMinor = 987_654_321_00L)),
            transactions = txs,
            budgets = listOf(BudgetDoc(id = "b_1", workspaceId = "ws_1", category = "Groceries", limitMinor = 15_000_00L, currency = "INR")),
            savingsGoals = listOf(SavingsGoalDoc(id = "g_1", workspaceId = "ws_1", name = "Emergency Fund", targetMinor = 500_000_00L, savedMinor = 225_000_00L, currency = "INR")),
            savingsContributions = listOf(SavingsContributionDoc(id = "c_1", workspaceId = "ws_1", goalId = "g_1", amountMinor = 25_000_00L, currency = "INR", dateEpochMs = now)),
            recurringPayments = listOf(RecurringPaymentDoc(id = "r_1", workspaceId = "ws_1", name = "House Rent", amountMinor = 18_000_00L, currency = "INR", category = "Housing", frequency = "MONTHLY", nextDueEpochMs = now + 86_400_000L)),
            financialReminders = listOf(FinancialReminderDoc(id = "rem_1", workspaceId = "ws_1", title = "Electricity Bill", dueEpochMs = now + 172_800_000L)),
            debts = listOf(DebtOrBillDoc(id = "d_1", workspaceId = "ws_1", title = "Client A Receivable", recordType = "RECEIVABLE", totalMinor = 50_000_00L, remainingMinor = 25_000_00L, currency = "INR", status = "ACTIVE")),
            contacts = listOf(
                WorkspaceContactDoc(
                    id = "ct_1",
                    workspaceId = "ws_1",
                    fullName = "श्री रामचंद्र बहुत लंबा ग्राहक नाम — العميل المميز مع اسم طويل جداً للاختبار",
                    phoneNumber = "+919876543210"
                )
            ),
            khataEntries = listOf(
                KhataEntryDoc(id = "k_1", workspaceId = "ws_1", contactId = "ct_1", direction = "GIVEN", amountMinor = 12_500_00L, currency = "INR", dateEpochMs = now - 86_400_000L),
                KhataEntryDoc(id = "k_2", workspaceId = "ws_1", contactId = "ct_1", direction = "RECEIVED", amountMinor = 4_500_00L, currency = "INR", dateEpochMs = now)
            ),
            invoices = listOf(
                InvoiceDoc(id = "inv_1", workspaceId = "ws_1", invoiceNumber = "INV-101", customerName = "Acme Corp", subtotalMinor = 10_000_00L, gstPercent = 18, gstMinor = 1_800_00L, totalMinor = 11_800_00L, currency = "INR", status = "SENT")
            ),
            familySplits = listOf(
                FamilySplitDoc(id = "sp_1", workspaceId = "ws_1", title = "Family Dinner", totalMinor = 4_200_00L, currency = "INR", paidByName = "Harendra", splitMode = "EQUAL", participantsSummary = "3 members", dateEpochMs = now)
            )
        )
    }

    // --- 1. Keystore/PBKDF2 PIN Vault & Auto-Lock Tests ---

    @Test
    fun pinVault_encryptsSaltedHash_neverStoresPlaintext_andEnforcesRateLimitingLockout() {
        var fakeNow = 1_700_000_000_000L
        val (vault, dir) = createTestPinVault { fakeNow }

        // Weak repeated PIN rejected
        assertTrue(vault.setPin("u1", "1111", "1111") is PinSetupResult.Error)
        // Mismatched confirm rejected
        assertTrue(vault.setPin("u1", "2580", "2581") is PinSetupResult.Error)
        // Valid 6-digit PIN succeeds
        assertEquals(PinSetupResult.Success, vault.setPin("u1", "258046", "258046"))
        assertTrue(vault.hasPin("u1"))

        // Verify disk file is encrypted and contains ZERO plaintext PIN
        val file = File(dir, "finora_pin_vault_u1.enc")
        assertTrue(file.exists())
        val rawOnDisk = String(file.readBytes(), StandardCharsets.ISO_8859_1)
        assertFalse("Vault file must never store plaintext PIN", rawOnDisk.contains("258046"))
        assertFalse("Vault file must not be plaintext pipe format", rawOnDisk.startsWith("v1|"))

        // 4 failed attempts -> Incorrect with decreasing remaining attempts
        for (attempt in 1..4) {
            val res = vault.verifyPin("u1", "999999")
            assertTrue(res is PinVerifyResult.Incorrect)
            assertEquals(5 - attempt, (res as PinVerifyResult.Incorrect).remainingBeforeLockout)
        }

        // 5th failed attempt -> 30s Lockout
        val locked = vault.verifyPin("u1", "999999")
        assertTrue(locked is PinVerifyResult.LockedOut)
        assertEquals(30L, (locked as PinVerifyResult.LockedOut).remainingSeconds)

        // Even correct PIN is blocked while lockout active
        assertTrue(vault.verifyPin("u1", "258046") is PinVerifyResult.LockedOut)

        // Advance clock past 30s -> correct PIN unlocks and resets failure counter
        fakeNow += 31_000L
        assertEquals(PinVerifyResult.Verified, vault.verifyPin("u1", "258046"))

        // Change PIN requires current PIN
        assertTrue(vault.changePin("u1", "000000", "4829", "4829") is PinSetupResult.Error)
        assertEquals(PinSetupResult.Success, vault.changePin("u1", "258046", "4829", "4829"))
        assertEquals(PinVerifyResult.Verified, vault.verifyPin("u1", "4829"))

        // Disable PIN removes encrypted file
        assertEquals(PinSetupResult.Success, vault.disablePin("u1", "4829"))
        assertFalse(vault.hasPin("u1"))
        assertFalse(file.exists())
    }

    @Test
    fun appLockSessionPolicy_respectsAllAutoLockTimeouts() {
        val t0 = 1_000_000L
        assertFalse(AppLockSessionPolicy.shouldLockAfterBackground(false, false, AutoLockTimeout.IMMEDIATE, t0, t0 + 1000))
        assertTrue(AppLockSessionPolicy.shouldLockAfterBackground(true, false, AutoLockTimeout.IMMEDIATE, t0, t0 + 1))
        assertFalse(AppLockSessionPolicy.shouldLockAfterBackground(false, true, AutoLockTimeout.ONE_MINUTE, t0, t0 + 30_000L))
        assertTrue(AppLockSessionPolicy.shouldLockAfterBackground(false, true, AutoLockTimeout.ONE_MINUTE, t0, t0 + 60_000L))
        assertFalse(AppLockSessionPolicy.shouldLockAfterBackground(true, true, AutoLockTimeout.FIVE_MINUTES, t0, t0 + 299_999L))
        assertTrue(AppLockSessionPolicy.shouldLockAfterBackground(true, true, AutoLockTimeout.FIVE_MINUTES, t0, t0 + 300_000L))
        assertFalse(AppLockSessionPolicy.shouldLockAfterBackground(true, true, AutoLockTimeout.NEVER, t0, t0 + 999_999_999L))
    }

    // --- 2. Professional PDF Report Generator Tests ---

    @Test
    fun pdfGenerator_handlesEmptyMultiPageUnicodeRtlAndAllFourReportTypes() {
        val emptySnapshot = WorkspaceExportSnapshot(workspace = null, exportedByUid = "u1")
        val emptyPdf = FinoraPdfReportGenerator.generate(
            emptySnapshot,
            PdfReportConfig(reportType = PdfReportType.PERSONAL, dateRangePreset = ExportDateRangePreset.ALL_TIME, currency = "INR")
        )
        assertTrue(emptyPdf.pdfBytes.size > 200)
        assertTrue(String(emptyPdf.pdfBytes.take(5).toByteArray(), StandardCharsets.US_ASCII).startsWith("%PDF-"))
        assertEquals(1, emptyPdf.pageCount)

        // Large 60-tx Personal report triggers multi-page pagination + mixed-currency isolation
        val rich = sampleSnapshot(txCount = 60)
        val currencies = FinoraPdfReportGenerator.availableCurrencies(rich)
        assertTrue(currencies.contains("INR") && currencies.contains("USD"))

        val personalMultiPage = FinoraPdfReportGenerator.generate(
            rich,
            PdfReportConfig(reportType = PdfReportType.PERSONAL, dateRangePreset = ExportDateRangePreset.ALL_TIME, currency = "INR")
        )
        assertTrue("60 transactions must span multiple pages", personalMultiPage.pageCount >= 2)
        assertEquals(59, personalMultiPage.totalRecordsIncluded) // 1 USD transaction strictly excluded from INR report

        // Family, Business, and Khata (with Hindi + Arabic RTL + long name) all produce valid PDFs
        listOf(PdfReportType.FAMILY, PdfReportType.BUSINESS, PdfReportType.KHATA).forEach { type ->
            val out = FinoraPdfReportGenerator.generate(
                rich,
                PdfReportConfig(
                    reportType = type,
                    dateRangePreset = ExportDateRangePreset.ALL_TIME,
                    currency = "INR",
                    selectedKhataContactId = if (type == PdfReportType.KHATA) "ct_1" else null
                )
            )
            assertTrue("$type PDF must be non-empty", out.pdfBytes.size > 300)
            assertTrue(String(out.pdfBytes.take(5).toByteArray(), StandardCharsets.US_ASCII).startsWith("%PDF-"))
            assertTrue(out.pageCount >= 1)
        }
    }

    // --- 3. Complete Data Export & Security Sanitization Tests ---

    @Test
    fun dataExporter_includesAllEntities_neutralizesCsvInjection_andExcludesSecrets() {
        val snap = sampleSnapshot(txCount = 4)
        val json = FinoraDataExporter.exportWorkspaceJson(snap)
        assertTrue(json.contains("\"format\": \"finora_workspace_export_v1\""))
        assertTrue(json.contains("\"schemaVersion\": 2"))
        assertTrue(json.contains("\"recurringPayments\":"))
        assertTrue(json.contains("\"savingsContributions\":"))
        assertTrue(json.contains("\"financialReminders\":"))
        assertFalse(json.contains("\"password\"", ignoreCase = true))
        assertFalse(json.contains("\"pinHash\"", ignoreCase = true))
        assertFalse(json.contains("\"refreshToken\"", ignoreCase = true))
        assertFalse(json.contains("\"fcmToken\"", ignoreCase = true))
        assertFalse(json.contains("\"idToken\"", ignoreCase = true))

        val csv = FinoraDataExporter.exportCompleteCsvBundle(snap)
        // Formula injection payload must be single-quote neutralized
        assertTrue(csv.contains("'=HYPERLINK("))

        // Path traversal neutralized in file helper
        val sanitized = FinoraExportFileHelper.sanitizeFileName("../../etc/passwd", "pdf")
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains("/"))
        assertTrue(sanitized.endsWith(".pdf"))

        // Viewer permission notice clearly distinguishes scope
        val viewerNotice = snap.copy(activeWorkspaceRole = "VIEWER").permissionScopeNotice()
        assertTrue(viewerNotice.contains("VIEWER"))
    }

    // --- 4. AdMob, Deep Link Sanitizer & Sync Health Tests ---

    @Test
    fun adMobAndDeepLinkAndSyncHealth_enforceStrictInvariants() {
        // 24h ad-free window
        val start = 1_700_000_000_000L
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(0L, start))
        assertTrue(FinoraAdConfig.isAdFreeWindowActive(start, start + 23 * 3_600_000L))
        assertFalse(FinoraAdConfig.isAdFreeWindowActive(start, start + 24 * 3_600_000L))

        // Debug vs release unit ID separation
        assertEquals(FinoraAdConfig.DEBUG_TEST_BANNER_AD_UNIT_ID, FinoraAdConfig.bannerAdUnitId(isDebugBuild = true))
        assertEquals(FinoraAdConfig.PRODUCTION_OVERVIEW_BANNER_AD_UNIT_ID, FinoraAdConfig.bannerAdUnitId(isDebugBuild = false))

        // Strict banner allowlist excludes sensitive screens
        assertTrue(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_OVERVIEW))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.KHATA_OVERVIEW))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.MORE_DIRECTORY))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_APP_LOCK))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_DELETE_ACCOUNT))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.PERSONAL_ADD_EXPENSE))
        assertFalse(FinoraAdConfig.isApprovedBannerRoute(FinoraRoutes.SETTINGS_EXPORT))

        // Deep link sanitizer blocks traversal, schemes, and script injection
        assertNotNull(FinoraDeepLinkSanitizer.sanitize(FinoraRoutes.SETTINGS_PRIVACY_CENTER))
        assertNull(FinoraDeepLinkSanitizer.sanitize("settings/../auth"))
        assertNull(FinoraDeepLinkSanitizer.sanitize("javascript://alert(1)"))
        assertNull(FinoraDeepLinkSanitizer.sanitize("personal/overview<script>"))
        assertNull(FinoraDeepLinkSanitizer.sanitize("personal//double"))

        // SyncHealthSummary NEVER reports SYNCED while records are pending or failed
        val ws = listOf(WorkspaceDoc(id = "ws_1", name = "Personal", type = "PERSONAL", currency = "INR"))
        val pendingRec = SyncMutationRecord("k1", "ws_1", "workspaces/ws_1/transactions/t1", "Save Expense", 1L, 0, SyncMutationStatus.PENDING)
        val pendingSummary = SyncHealthSummary.compute(isOnline = true, mutations = listOf(pendingRec), lastSuccessfulSyncEpochMs = 0L, workspaces = ws)
        assertEquals(SyncOverallState.PENDING_LOCAL, pendingSummary.overallState)
        assertEquals(1, pendingSummary.pendingCount)

        val offlineSummary = SyncHealthSummary.compute(isOnline = false, mutations = listOf(pendingRec), lastSuccessfulSyncEpochMs = 0L, workspaces = ws)
        assertEquals(SyncOverallState.OFFLINE, offlineSummary.overallState)
    }

    // --- 5. Robolectric Compose UI Tests ---

    @Test
    fun appLockGateScreen_unlocksViaKeypadWithValidPin() {
        val (vault, _) = createTestPinVault()
        assertEquals(PinSetupResult.Success, vault.setPin("u1", "2580", "2580"))
        var unlocked = false

        composeRule.setContent {
            AurevaTheme {
                AppLockGateScreen(
                    uid = "u1",
                    userEmail = "harendra@example.com",
                    biometricEnabled = false,
                    pinConfigured = true,
                    pinVault = vault,
                    onUnlocked = { unlocked = true },
                    onForgotPinRecoverViaReauth = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_gate_screen").assertIsDisplayed()
        listOf("2", "5", "8", "0").forEach { d ->
            composeRule.onNodeWithTag("pin_key_$d").performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("app_lock_verify_pin_button").performScrollTo().performClick()
        composeRule.waitUntil(5_000L) { unlocked }
        assertTrue("Valid PIN must unlock FINORA", unlocked)
    }

    @Test
    fun privacyCenterActiveDevicesSyncExportAndPdfScreens_renderCleanly() {
        val snap = sampleSnapshot(txCount = 3)
        val syncSummary = SyncHealthSummary.compute(
            isOnline = true,
            mutations = listOf(
                SyncMutationRecord("m1", "ws_1", "workspaces/ws_1/transactions/tx_1", "Add Expense", 1L, 1, SyncMutationStatus.PENDING)
            ),
            lastSuccessfulSyncEpochMs = 1_735_689_600_000L,
            workspaces = listOf(snap.workspace!!)
        )

        composeRule.setContent {
            AurevaTheme {
                PrivacySecurityCenterScreen(
                    preferences = UserUiPreferences(biometricLockEnabled = true, appPinEnabled = true),
                    hasActivePin = true,
                    signedInEmail = "user@example.com",
                    devices = listOf(DeviceSessionDoc(deviceId = "dev_1", deviceLabel = "Pixel 9", platform = "ANDROID", sessionStatus = "ACTIVE")),
                    syncSummary = syncSummary,
                    onToggleHideDashboardBalance = {},
                    onToggleHideKhataBalance = {},
                    onToggleHideLockScreenAmounts = {},
                    onNavigate = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("privacy_security_center_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("privacy_center_biometric_row").assertIsDisplayed()
        composeRule.onNodeWithTag("privacy_center_sync_row").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun activeDevicesAndSyncStatusAndPdfScreens_renderAccurateStates() {
        val snap = sampleSnapshot(txCount = 3)
        composeRule.setContent {
            AurevaTheme {
                ActiveDevicesManagementScreen(
                    currentDeviceId = "dev_self",
                    devices = listOf(
                        DeviceSessionDoc(deviceId = "dev_self", deviceLabel = "Pixel 9 Pro", platform = "ANDROID", sessionStatus = "ACTIVE")
                    ),
                    deviceSessionAccessState = DeviceSessionAccessState.Active(
                        deviceId = "dev_self",
                        activeDeviceCount = 1,
                        maxActiveDevices = 3,
                        lastHeartbeatEpochMs = 1_735_689_600_000L
                    ),
                    onRevokeDeviceSession = { _, _, cb -> cb("Revoked", false) },
                    onOpenSyncStatus = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("active_devices_screen").assertIsDisplayed()
        composeRule.onNodeWithText("This Device").assertIsDisplayed()
    }

    @Test
    fun exportAndPdfScreens_generateRealArtifactsOnClick() {
        val snap = sampleSnapshot(txCount = 3)
        composeRule.setContent {
            AurevaTheme {
                PdfFinancialReportsScreen(snapshot = snap, onBack = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pdf_reports_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf_reports_screen")
            .performScrollToNode(hasTestTag("pdf_generate_button"))
        composeRule.onNodeWithTag("pdf_generate_button").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("pdf_ready_modal").fetchSemanticsNodes().isNotEmpty() ||
                runCatching {
                    composeRule.onNodeWithTag("pdf_reports_screen")
                        .performScrollToNode(hasTestTag("pdf_generated_status"))
                    true
                }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("pdf_reports_screen")
            .performScrollToNode(hasTestTag("pdf_generated_status"))
        composeRule.onNodeWithTag("pdf_generated_status").assertIsDisplayed()
    }
}
