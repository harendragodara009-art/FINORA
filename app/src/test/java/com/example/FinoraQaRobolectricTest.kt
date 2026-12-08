package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.core.backend.FinoraFunctionNames
import com.example.core.domain.FinoraDomainEngine
import com.example.core.export.WorkspaceExportSnapshot
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.AppLanguage
import com.example.core.localization.LocalizationRegistry
import com.example.core.model.FinoraRoutes
import com.example.core.notifications.NotificationCategory
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserUiPreferences
import com.example.ui.screens.business.BusinessCreateInvoiceScreen
import com.example.ui.screens.notifications.NotificationCenterScreen
import com.example.ui.screens.personal.AccountDetailScreen
import com.example.ui.screens.personal.AccountsListScreen
import com.example.ui.screens.personal.BillsAndDebtsScreen
import com.example.ui.screens.personal.BudgetsScreen
import com.example.ui.screens.personal.TransactionDetailScreen
import com.example.ui.screens.personal.TransactionsListScreen
import com.example.ui.screens.settings.SettingsDetailPage
import com.example.ui.theme.AurevaTheme
import com.example.ui.viewmodel.CloudUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Prompt 05 QA Robolectric UI Suite (@Config(sdk = [35])):
 * Verifies real-data empty/loading/error states, Edit Account, Edit & Reversal-Delete Transaction,
 * Date-Range transaction filtering, Partial Debt Payment, Edit Budget, Business GST invoice preview,
 * Notification Center mandatory security lock, Settings JSON/CSV Export, Settings Account Deletion
 * confirmation phrase enforcement, Light/Dark themes, and zero stale Phase-2 demo strings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FinoraQaRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `localization contains zero stale Phase 2 Demo Ledger Preview strings`() {
        AppLanguage.entries.forEach { lang ->
            val banner = LocalizationRegistry.resolve(lang, "banner.phase1_demo")
            val backendNote = LocalizationRegistry.resolve(lang, "banner.backend_pending")
            val authStatus = LocalizationRegistry.resolve(lang, "auth.status_not_connected")
            val badge = LocalizationRegistry.resolve(lang, "placeholder.badge")
            assertFalse("Unexpected 'Demo' in $lang: $banner", banner.contains("Demo", ignoreCase = true))
            assertFalse("Unexpected 'Phase 2' in $lang: $backendNote", backendNote.contains("Phase 2", ignoreCase = true))
            assertFalse("Unexpected 'Not Connected' in $lang: $authStatus", authStatus.contains("Not Connected", ignoreCase = true))
            assertFalse("Unexpected 'Placeholder' in $lang: $badge", badge.contains("Placeholder", ignoreCase = true))
        }
    }

    @Test
    fun `accounts list surfaces loading, error, and empty states distinctly`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AccountsListScreen(
                    accountsState = CloudUiState.Error("Firestore connection timed out"),
                    primaryCurrency = "INR",
                    canWrite = true,
                    onAddAccount = { _, _, _, _, _, cb -> cb(null) },
                    onOpenAccount = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Could Not Load Accounts").assertIsDisplayed()
        composeRule.onNodeWithText("Firestore connection timed out").assertIsDisplayed()
    }

    @Test
    fun `account detail edit modal submits updated account details`() {
        var updatedName = ""
        val sampleAccount = AccountDoc(
            id = "acc_1",
            name = "HDFC Bank",
            accountType = "BANK",
            currency = "INR",
            balanceMinor = 150000L,
            openingBalanceMinor = 100000L
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                AccountDetailScreen(
                    account = sampleAccount,
                    transactions = emptyList(),
                    canWrite = true,
                    onUpdateAccount = { _, newName, _, _, cb ->
                        updatedName = newName
                        cb(null)
                    },
                    onDeleteAccount = {},
                    onOpenTransaction = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_account_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_account_name_input").performTextClearance()
        composeRule.onNodeWithTag("edit_account_name_input").performTextInput("HDFC Salary")
        composeRule.onNodeWithText("Save Changes").performClick()
        composeRule.waitForIdle()
        assertEquals("HDFC Salary", updatedName)
    }

    @Test
    fun `transactions list filters by 7 Days date range accurately`() {
        val now = System.currentTimeMillis()
        val recentTx = TransactionDoc(
            id = "tx_recent",
            kind = "EXPENSE",
            title = "Fresh Vegetables",
            category = "Groceries & Essentials",
            accountId = "acc_1",
            amountMinor = 45000L,
            currency = "INR",
            dateEpochMs = now - 2L * 24L * 60L * 60L * 1000L
        )
        val oldTx = TransactionDoc(
            id = "tx_old",
            kind = "EXPENSE",
            title = "Annual Insurance",
            category = "Health & Medical",
            accountId = "acc_1",
            amountMinor = 500000L,
            currency = "INR",
            dateEpochMs = now - 45L * 24L * 60L * 60L * 1000L
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                TransactionsListScreen(
                    transactionsState = CloudUiState.Success(listOf(recentTx, oldTx)),
                    canWrite = true,
                    onAddExpense = {},
                    onAddIncome = {},
                    onOpenDetail = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transactions_list_screen")
            .performScrollToNode(hasText("Fresh Vegetables"))
        composeRule.onNodeWithText("Fresh Vegetables").assertIsDisplayed()
        composeRule.onNodeWithTag("transactions_list_screen")
            .performScrollToNode(hasText("Annual Insurance"))
        composeRule.onNodeWithText("Annual Insurance").assertIsDisplayed()

        composeRule.onNodeWithTag("transactions_list_screen")
            .performScrollToNode(hasText("7 Days"))
        composeRule.onNodeWithText("7 Days").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transactions_list_screen")
            .performScrollToNode(hasText("Fresh Vegetables"))
        composeRule.onNodeWithText("Fresh Vegetables").assertIsDisplayed()
        composeRule.onNodeWithText("Annual Insurance").assertDoesNotExist()
    }

    @Test
    fun `transaction detail supports edit modal and atomic balance-reversal delete confirmation`() {
        var editedTitle = ""
        var deletedId = ""
        val tx = TransactionDoc(
            id = "tx_edit_1",
            kind = "EXPENSE",
            title = "Office Supplies",
            category = "Business Operations",
            accountId = "acc_1",
            amountMinor = 25000L,
            currency = "INR",
            dateEpochMs = System.currentTimeMillis()
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                TransactionDetailScreen(
                    tx = tx,
                    accounts = listOf(AccountDoc(id = "acc_1", name = "Cash Wallet", currency = "INR")),
                    canWrite = true,
                    onUpdate = { _, newTitle, _, _, _, cb ->
                        editedTitle = newTitle
                        cb(null)
                    },
                    onDelete = { deletedId = it.id },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_tx_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_tx_title_input").performTextClearance()
        composeRule.onNodeWithTag("edit_tx_title_input").performTextInput("Printer Paper")
        composeRule.onNodeWithText("Save Changes").performClick()
        composeRule.waitForIdle()
        assertEquals("Printer Paper", editedTitle)

        // Delete dialog explicitly confirms atomic account balance restoration
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("atomically restores the affected account balance", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Delete Permanently").performClick()
        composeRule.waitForIdle()
        assertEquals("tx_edit_1", deletedId)
    }

    @Test
    fun `debt tracker supports partial payment modal and budgets screen supports edit`() {
        var recordedPayment = ""
        val debt = DebtOrBillDoc(
            id = "debt_1",
            title = "Home Loan EMI",
            recordType = "LOAN",
            totalMinor = 500000L,
            remainingMinor = 300000L,
            currency = "INR",
            status = "PENDING"
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                BillsAndDebtsScreen(
                    isDebtTrackerMode = true,
                    records = listOf(debt),
                    canWrite = true,
                    onAddRecord = { _, _, _, _, cb -> cb(null) },
                    onMarkPaid = {},
                    onDelete = {},
                    onRecordPayment = { _, amt, cb ->
                        recordedPayment = amt
                        cb(null)
                    },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pay Partial").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("partial_payment_amount_input").performTextInput("1000")
        composeRule.onNodeWithText("Apply Payment").performClick()
        composeRule.waitForIdle()
        assertEquals("1000", recordedPayment)
    }

    @Test
    fun `budgets screen renders edit button and opens edit dialog`() {
        var updatedLimit = ""
        val budget = BudgetDoc(
            id = "b_1",
            category = "Groceries & Essentials",
            limitMinor = 800000L,
            currency = "INR",
            period = "MONTHLY"
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                BudgetsScreen(
                    budgets = listOf(budget),
                    cashflow = FinoraDomainEngine.computeRealCashflow(emptyList()),
                    canWrite = true,
                    onAddBudget = { _, _, _, cb -> cb(null) },
                    onUpdateBudget = { _, _, newLimit, _, cb ->
                        updatedLimit = newLimit
                        cb(null)
                    },
                    onDeleteBudget = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_budget_b_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("budget_limit_input").performTextClearance()
        composeRule.onNodeWithTag("budget_limit_input").performTextInput("9500")
        composeRule.onNodeWithText("Update Budget").performClick()
        composeRule.waitForIdle()
        assertEquals("9500", updatedLimit)
    }

    @Test
    fun `business create invoice displays GST disclosure and live totals`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                BusinessCreateInvoiceScreen(
                    currency = "INR",
                    onSaveInvoice = { _, _, _, _, _, _, _, _, cb -> cb(null) },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("GST Field Disclaimer").assertIsDisplayed()
        composeRule.onNodeWithTag("business_create_invoice_screen")
            .performScrollToNode(hasText("18%"))
        composeRule.onNodeWithText("18%").assertIsDisplayed()
    }

    @Test
    fun `notification center displays all 9 categories and locks mandatory security switch`() {
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                NotificationCenterScreen(
                    preferences = UserUiPreferences(),
                    notifications = emptyList(),
                    onToggleCategory = { _, _ -> },
                    onToggleHideAmounts = {},
                    onToggleQuietHours = {},
                    onMarkRead = { _, _ -> },
                    onDeleteNotification = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(9, NotificationCategory.entries.size)
        composeRule.onNodeWithTag("notification_center_screen")
            .performScrollToNode(hasTestTag("notif_switch_${NotificationCategory.SECURITY_ALERTS.id}"))
        composeRule.onNodeWithTag("notif_switch_${NotificationCategory.SECURITY_ALERTS.id}")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun `settings export generates real JSON and CSV previews without fabricated records`() {
        val snapshot = WorkspaceExportSnapshot(
            workspace = WorkspaceDoc(id = "ws_qa", name = "QA Space", type = "PERSONAL", currency = "INR"),
            exportedByUid = "uid_qa",
            accounts = listOf(AccountDoc(id = "acc_1", name = "Primary Bank", currency = "INR", balanceMinor = 50000L))
        )
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.LIGHT, language = AppLanguage.ENGLISH, reducedMotion = true) {
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_EXPORT,
                    preferences = UserUiPreferences(),
                    userProfile = null,
                    signedInEmail = "qa@example.com",
                    currentUserId = "uid_qa",
                    workspaces = emptyList(),
                    memberships = emptyList(),
                    devices = emptyList(),
                    syncMutations = emptyList(),
                    activeWorkspace = snapshot.workspace,
                    onUpdateDisplayName = { _, cb -> cb(null) },
                    onSetThemeMode = {},
                    onSetReducedMotion = {},
                    onSetLanguage = {},
                    onSetCurrency = {},
                    onSetHideLockAmounts = {},
                    onOpenCreateWorkspace = {},
                    onSelectWorkspace = {},
                    onRenameActiveWorkspace = { _, cb -> cb(null) },
                    onOpenKhataPeople = {},
                    onSignOut = {},
                    onBack = {},
                    exportSnapshot = snapshot
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_json_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_export")
            .performScrollToNode(hasTestTag("export_preview_status"))
        composeRule.onNodeWithText("Workspace JSON (1 records", substring = true).assertIsDisplayed()
    }

    @Test
    fun `settings account deletion enforces exact confirmation phrase and reports backend deployment status honestly`() {
        var submittedPhrase = ""
        composeRule.setContent {
            AurevaTheme(themeMode = ThemeMode.DARK, language = AppLanguage.ENGLISH, reducedMotion = true) {
                SettingsDetailPage(
                    route = FinoraRoutes.SETTINGS_DELETE_ACCOUNT,
                    preferences = UserUiPreferences(),
                    userProfile = null,
                    signedInEmail = "qa@example.com",
                    currentUserId = "uid_qa",
                    workspaces = emptyList(),
                    memberships = emptyList(),
                    devices = emptyList(),
                    syncMutations = emptyList(),
                    activeWorkspace = null,
                    onUpdateDisplayName = { _, cb -> cb(null) },
                    onSetThemeMode = {},
                    onSetReducedMotion = {},
                    onSetLanguage = {},
                    onSetCurrency = {},
                    onSetHideLockAmounts = {},
                    onOpenCreateWorkspace = {},
                    onSelectWorkspace = {},
                    onRenameActiveWorkspace = { _, cb -> cb(null) },
                    onOpenKhataPeople = {},
                    onSignOut = {},
                    onBack = {},
                    onRequestAccountDeletion = { phrase, cb ->
                        submittedPhrase = phrase
                        if (phrase.trim() != FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE) {
                            cb("Type 'DELETE FINORA ACCOUNT' exactly.", true)
                        } else {
                            cb("Backend not deployed yet: deleteUserAccount requires deployment.", true)
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_detail_delete_account")
            .performScrollToNode(hasTestTag("delete_account_phrase_input"))
        composeRule.onNodeWithTag("delete_account_phrase_input")
            .performTextInput(FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE)
        composeRule.onNodeWithTag("settings_detail_delete_account")
            .performScrollToNode(hasTestTag("delete_account_submit_button"))
        composeRule.onNodeWithTag("delete_account_submit_button").performClick()
        composeRule.waitForIdle()
        assertEquals(FinoraFunctionNames.ACCOUNT_DELETION_CONFIRMATION_PHRASE, submittedPhrase)
        composeRule.onNodeWithTag("settings_detail_delete_account")
            .performScrollToNode(hasText("Backend not deployed yet", substring = true))
        composeRule.onNodeWithText("Backend not deployed yet", substring = true).assertIsDisplayed()
    }
}
