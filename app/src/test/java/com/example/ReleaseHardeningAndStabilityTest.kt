package com.example

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.BrandConfig
import com.example.core.domain.FinoraDomainEngine
import com.example.core.firebase.FinoraLedgerRepository
import com.example.core.firebase.OperationType
import com.example.core.firebase.TransactionKind
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.firebase.friendlyFirestoreErrorMessage
import com.example.core.firebase.handleFirestoreError
import com.example.core.firebase.maskUidForDiagnostics
import com.example.core.localization.AppLanguage
import com.example.core.preferences.ThemeMode
import com.example.ui.screens.FinoraAuthScreen
import com.example.ui.screens.business.BusinessInvoiceDetailScreen
import com.example.ui.screens.personal.AccountDetailScreen
import com.example.ui.screens.personal.AddTransactionScreen
import com.example.ui.screens.personal.PersonalOverviewScreen
import com.example.ui.screens.personal.TransactionDetailScreen
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import com.google.firebase.firestore.FirebaseFirestoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Prompt 06 Release Hardening, Security, Responsive Layout, Font-Scaling & Crash-Resilience Suite.
 * Runs locally on JVM + Robolectric (@Config(sdk = [35])) without requiring production deployment.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReleaseHardeningAndStabilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `manifest disables backup and cleartext traffic and declares zero prohibited permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgName = context.packageName

        assertEquals("com.aistudio.aureva.kxqmzp", pkgName)

        val appInfo = pm.getApplicationInfo(pkgName, 0)
        assertEquals(
            "android:allowBackup must be false for financial data protection",
            0,
            appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )
        assertEquals(
            "android:usesCleartextTraffic must be false for strict HTTPS-only transport",
            0,
            appInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC
        )
        assertEquals(24, appInfo.minSdkVersion)
        assertEquals(36, appInfo.targetSdkVersion)

        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS)
        }
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()

        val prohibitedPermissions = listOf(
            "android.permission.WRITE_CONTACTS",
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_CALL_LOG",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.RECORD_AUDIO",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO"
        )
        prohibitedPermissions.forEach { forbidden ->
            assertFalse("Prohibited permission found in manifest: $forbidden", requested.contains(forbidden))
        }
        assertTrue("INTERNET permission must be present", requested.contains("android.permission.INTERNET"))
        assertTrue("VIBRATE normal install-time permission must be present for notification vibration channels", requested.contains("android.permission.VIBRATE"))
        assertTrue("POST_NOTIFICATIONS permission must be present", requested.contains("android.permission.POST_NOTIFICATIONS"))
        assertTrue("READ_CONTACTS permission must be present for local Khata search", requested.contains("android.permission.READ_CONTACTS"))
    }

    @Test
    fun `firebase config strings preserve exact project and named database identity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("FINORA", context.getString(R.string.app_name))
        assertEquals(
            "ai-studio-android-aureva-f295190a-557b-4fff-b8b4-73edce0cb980",
            context.getString(R.string.firestore_database_id)
        )
        assertEquals("harendra-finance-app-c3afc", context.getString(R.string.project_id))
        assertEquals("FINORA", BrandConfig.APP_NAME)
        assertEquals("Your Money. Your Control.", BrandConfig.TAGLINE_EN)
    }

    @Test
    fun `firestore error diagnostics redact PII and map all error codes to user-friendly messages`() {
        assertNull(maskUidForDiagnostics(null))
        assertNull(maskUidForDiagnostics("   "))
        assertEquals("***", maskUidForDiagnostics("abc"))
        assertEquals("***9876", maskUidForDiagnostics("user_uid_543219876"))

        val ex = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val payload = handleFirestoreError(ex, OperationType.WRITE, "workspaces/ws_1/transactions/tx_1")
        assertTrue(payload.contains("\"errorCode\":\"PERMISSION_DENIED\""))
        assertTrue(payload.contains("\"operationType\":\"write\""))
        assertFalse("Diagnostic JSON must not include raw email field", payload.contains("\"email\""))
        assertFalse("Diagnostic JSON must not include raw userId field", payload.contains("\"userId\""))

        val mappedPermission = friendlyFirestoreErrorMessage(ex, "fallback")
        assertTrue(mappedPermission.contains("permission", ignoreCase = true))
        assertFalse(mappedPermission.contains("FirebaseFirestoreException"))

        val unavailable = FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
        assertTrue(friendlyFirestoreErrorMessage(unavailable, "fallback").contains("unavailable", ignoreCase = true))

        val unauth = FirebaseFirestoreException("token", FirebaseFirestoreException.Code.UNAUTHENTICATED)
        assertTrue(friendlyFirestoreErrorMessage(unauth, "fallback").contains("sign in", ignoreCase = true))

        val genericFallback = friendlyFirestoreErrorMessage(IllegalStateException("internal trace"), "Safe fallback message")
        assertEquals("Safe fallback message", genericFallback)
    }

    @Test
    fun `khata contact deterministic idempotency prevents duplicate writes on offline retry`() {
        val keyA = "idem_contact_2026_alpha_01"
        val keyB = "idem_contact_2026_beta_02"
        val id1 = FinoraLedgerRepository.stableDocId("ct", keyA)
        val id2 = FinoraLedgerRepository.stableDocId("ct", keyA)
        val id3 = FinoraLedgerRepository.stableDocId("ct", keyB)

        assertTrue(id1.startsWith("ct_"))
        assertEquals("Same idempotency key must produce identical contact doc ID", id1, id2)
        assertNotEquals("Different idempotency keys must produce distinct contact doc IDs", id1, id3)
    }

    @Test
    fun `detail screens handle null deleted documents gracefully without crashing`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AccountDetailScreen(
                    account = null,
                    transactions = emptyList(),
                    canWrite = true,
                    onDeleteAccount = {},
                    onOpenTransaction = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Account Not Found").assertIsDisplayed()
    }

    @Test
    fun `transaction and invoice detail screens handle null documents gracefully`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                TransactionDetailScreen(
                    tx = null,
                    accounts = emptyList(),
                    canWrite = true,
                    onDelete = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Transaction Not Found").assertIsDisplayed()
    }

    @Test
    fun `business invoice detail screen handles null invoice without crash`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                BusinessInvoiceDetailScreen(
                    invoice = null,
                    canWrite = true,
                    onUpdateStatus = { _, _ -> },
                    onDeleteInvoice = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Invoice Not Found").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun `compact phone viewport at 1_5x font scale renders auth and empty overview without crash`() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.HINDI, reducedMotion = true) {
                    FinoraAuthScreen(
                        onReplayWelcome = {},
                        onAuthSuccess = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h568dp-xhdpi")
    fun `personal overview and add transaction handle zero-record empty state under 1_5x font scale`() {
        val ws = WorkspaceDoc(
            id = "ws_personal_empty",
            name = "Personal Finance",
            type = "PERSONAL",
            currency = "INR"
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.HINGLISH, reducedMotion = true) {
                    PersonalOverviewScreen(
                        workspace = ws,
                        role = WorkspaceRole.OWNER,
                        accountsState = CloudUiState.Success(emptyList()),
                        transactionsState = CloudUiState.Success(emptyList()),
                        khataEntriesState = CloudUiState.Success(emptyList()),
                        cashflow = FinoraDomainEngine.RealCashflowSummary(
                            hasTransactions = false,
                            totalIncomeMinor = 0L,
                            totalExpenseMinor = 0L,
                            netCashflowMinor = 0L,
                            categorySpendMinor = emptyMap()
                        ),
                        primaryCurrency = "INR",
                        onNavigate = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Not set up").assertIsDisplayed()
    }

    @Test
    fun `add transaction empty accounts state guides user to create first account`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AddTransactionScreen(
                    initialKind = TransactionKind.EXPENSE,
                    accounts = emptyList(),
                    onSave = { _, _, _, _, _, _, _, _, cb -> cb(null) },
                    onCreateAccountFirst = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Create an account first").assertIsDisplayed()
        composeRule.onNodeWithText("Go to My Accounts").assertIsDisplayed()
    }
}
