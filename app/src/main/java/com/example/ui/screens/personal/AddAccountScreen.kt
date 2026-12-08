package com.example.ui.screens.personal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import com.example.ui.icons.AccountBalance
import com.example.ui.icons.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.AccountKind
import com.example.core.validation.FinoraFormValidator
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPillTone
import com.example.ui.components.UnsavedChangesConfirmDialog
import com.example.ui.layout.RegisterUnsavedChangesGuard
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import kotlinx.coroutines.launch

/**
 * Dedicated full-screen Add Account destination.
 * Every Add Account entry point across Dashboard, Accounts empty state, Accounts header,
 * Balance Details, and Add Transaction routes directly to this working screen.
 */
@Composable
fun AddAccountScreen(
    primaryCurrency: String,
    workspaceName: String,
    onSaveAccount: (
        name: String,
        kind: AccountKind,
        openingBalanceInput: String,
        currency: String,
        institutionNote: String?,
        onResult: (String?) -> Unit
    ) -> Unit,
    onAccountCreated: () -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(AccountKind.BANK) }
    var openingBalance by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable(primaryCurrency) {
        mutableStateOf(
            FinoraDomainEngine.supportedCurrencies.firstOrNull {
                it.equals(primaryCurrency, ignoreCase = true)
            } ?: primaryCurrency.ifBlank { "INR" }
        )
    }
    var institutionNote by rememberSaveable { mutableStateOf("") }

    var nameError by remember { mutableStateOf<String?>(null) }
    var openingBalanceError by remember { mutableStateOf<String?>(null) }
    var currencyError by remember { mutableStateOf<String?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val hasUnsavedChanges = !submitting && (
        name.isNotBlank() || openingBalance.isNotBlank() || institutionNote.isNotBlank()
    )
    RegisterUnsavedChangesGuard(
        ownerKey = "add_account_form",
        hasUnsavedChanges = hasUnsavedChanges,
        title = "Discard New Account?",
        message = "You have unsaved account details. Leaving now will discard them."
    )
    val handleBack: () -> Unit = {
        if (hasUnsavedChanges) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = hasUnsavedChanges) { showDiscardDialog = true }

    if (showDiscardDialog) {
        UnsavedChangesConfirmDialog(
            title = "Discard New Account?",
            message = "You have unsaved account details. Leaving now will discard them.",
            onKeepEditing = { showDiscardDialog = false },
            onDiscard = {
                showDiscardDialog = false
                onBack()
            }
        )
    }

    fun submitAccount() {
        if (submitting) return
        val validation = FinoraFormValidator.validateAccountForm(
            name = name,
            openingBalanceInput = openingBalance,
            currency = currency
        )
        nameError = validation.nameError
        openingBalanceError = validation.openingBalanceError
        currencyError = validation.currencyError
        submitError = null

        if (!validation.isValid) {
            feedback.trigger(FinoraFeedbackEvent.ERROR)
            scope.launch {
                val targetItemIndex = when (validation.firstInvalidFieldKey) {
                    "name" -> 1
                    "openingBalance" -> 2
                    "currency" -> 2
                    else -> 1
                }
                listState.animateScrollToItem(targetItemIndex)
            }
            return
        }

        submitting = true
        onSaveAccount(
            name.trim(),
            kind,
            openingBalance.trim(),
            currency.trim().uppercase(),
            institutionNote.trim().ifBlank { null }
        ) { err ->
            submitting = false
            if (err == null) {
                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                onAccountCreated()
            } else {
                feedback.trigger(FinoraFeedbackEvent.ERROR)
                submitError = err
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("add_account_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = workspaceName.uppercase(),
                title = "Add Account",
                subtitle = "Create a real bank, cash, wallet, card, or savings account",
                onBack = handleBack
            )
        }

        item {
            EditorialLedgerSection {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                ) {
                    AurevaTextField(
                        value = name,
                        onValueChange = {
                            name = it.take(80)
                            nameError = null
                            submitError = null
                        },
                        label = "Account Name *",
                        placeholder = "e.g., HDFC Savings, Cash Wallet, Business Current",
                        leadingIcon = Icons.Rounded.AccountBalance,
                        errorText = nameError,
                        testTag = "add_account_name_input"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                        Text(
                            text = "Account Type *",
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.textPrimary
                        )
                        AurevaFilterChips(
                            options = AccountKind.entries.map { it.label },
                            selectedOption = kind.label,
                            onSelect = { label ->
                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                kind = AccountKind.entries.first { it.label == label }
                            }
                        )
                    }
                }
            }
        }

        item {
            EditorialLedgerSection {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
                ) {
                    AurevaTextField(
                        value = openingBalance,
                        onValueChange = {
                            openingBalance = it.take(18)
                            openingBalanceError = null
                            submitError = null
                        },
                        label = "Opening Balance ($currency)",
                        placeholder = "0.00",
                        helperText = "Optional — leave blank to start at 0.00. Only real balances are saved.",
                        errorText = openingBalanceError,
                        leadingIcon = Icons.Rounded.AccountBalanceWallet,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        testTag = "add_account_balance_input"
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                        Text(
                            text = "Currency *",
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.textPrimary
                        )
                        AurevaFilterChips(
                            options = FinoraDomainEngine.supportedCurrencies,
                            selectedOption = currency,
                            onSelect = { code ->
                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                currency = code
                                currencyError = null
                                submitError = null
                            }
                        )
                        if (!currencyError.isNullOrBlank()) {
                            Text(
                                text = currencyError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.destructive,
                                modifier = Modifier.testTag("add_account_currency_error")
                            )
                        }
                    }

                    AurevaTextField(
                        value = institutionNote,
                        onValueChange = { institutionNote = it.take(120) },
                        label = "Bank / Institution Note (Optional)",
                        placeholder = "e.g., Savings ending 4821 or Daily petty cash",
                        testTag = "add_account_note_input"
                    )
                }
            }
        }

        if (!submitError.isNullOrBlank()) {
            item {
                NoticeBanner(
                    title = "Could Not Save Account",
                    message = submitError!!,
                    icon = Icons.Rounded.Info,
                    tone = StatusPillTone.DESTRUCTIVE,
                    modifier = Modifier.testTag("add_account_submit_error")
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaButton(
                    text = if (submitting) "Saving Account..." else "Save Account",
                    onClick = ::submitAccount,
                    variant = AurevaButtonVariant.PRIMARY,
                    size = AurevaButtonSize.LARGE,
                    leadingIcon = Icons.Rounded.CheckCircle,
                    loading = submitting,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "add_account_save_button"
                )
                AurevaButton(
                    text = "Cancel",
                    onClick = handleBack,
                    variant = AurevaButtonVariant.OUTLINE,
                    size = AurevaButtonSize.MEDIUM,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "add_account_cancel_button"
                )
                Spacer(modifier = Modifier.height(AurevaSpacing.sm))
            }
        }
    }
}
