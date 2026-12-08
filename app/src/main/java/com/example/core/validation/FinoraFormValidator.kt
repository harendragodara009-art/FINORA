package com.example.core.validation

import com.example.core.domain.FinoraDomainEngine
import com.example.core.localization.CountryRegionCatalog
import java.util.Locale

/**
 * Centralized, deterministic per-field validation engine used across FINORA forms.
 * Ensures every missing mandatory field displays a clear red message directly under
 * that field while keeping optional fields strictly optional.
 */
object FinoraFormValidator {
    const val ERROR_REQUIRED = "This field is required"

    data class AccountFormValidation(
        val nameError: String? = null,
        val openingBalanceError: String? = null,
        val currencyError: String? = null
    ) {
        val isValid: Boolean
            get() = nameError == null && openingBalanceError == null && currencyError == null

        val firstInvalidFieldKey: String?
            get() = when {
                nameError != null -> "name"
                openingBalanceError != null -> "openingBalance"
                currencyError != null -> "currency"
                else -> null
            }
    }

    fun validateAccountForm(
        name: String,
        openingBalanceInput: String,
        currency: String,
        supportedCurrencies: List<String> = FinoraDomainEngine.supportedCurrencies
    ): AccountFormValidation {
        val cleanName = name.trim()
        val nameErr = when {
            cleanName.isEmpty() -> ERROR_REQUIRED
            cleanName.length < 2 -> "Enter at least 2 characters"
            cleanName.length > 80 -> "Keep account name under 80 characters"
            else -> null
        }

        val cleanCurrency = currency.trim().uppercase(Locale.US)
        val currencyErr = when {
            cleanCurrency.isEmpty() -> ERROR_REQUIRED
            cleanCurrency.length != 3 || !supportedCurrencies.any { it.equals(cleanCurrency, ignoreCase = true) } ->
                "Select a valid 3-letter currency"
            else -> null
        }

        val scale = if (currencyErr == null) CountryRegionCatalog.currencyScale(cleanCurrency) else 2
        val rawBal = openingBalanceInput.trim()
        val balErr = if (rawBal.isEmpty()) {
            // Opening balance defaults cleanly to 0.00 when blank (optional convenience)
            null
        } else {
            val parsed = FinoraDomainEngine.parseMajorToMinorUnits(rawBal, scale)
            when {
                parsed == null -> "Enter a valid amount (e.g., 5000 or 0.00)"
                kotlin.math.abs(parsed) > 999_999_999_999L -> "Amount exceeds supported limit"
                else -> null
            }
        }

        return AccountFormValidation(
            nameError = nameErr,
            openingBalanceError = balErr,
            currencyError = currencyErr
        )
    }

    data class TransactionFormValidation(
        val titleError: String? = null,
        val amountError: String? = null,
        val accountError: String? = null,
        val toAccountError: String? = null,
        val taxPercentError: String? = null
    ) {
        val isValid: Boolean
            get() = titleError == null &&
                amountError == null &&
                accountError == null &&
                toAccountError == null &&
                taxPercentError == null

        val firstInvalidFieldKey: String?
            get() = when {
                titleError != null -> "title"
                amountError != null -> "amount"
                accountError != null -> "account"
                toAccountError != null -> "toAccount"
                taxPercentError != null -> "taxPercent"
                else -> null
            }
    }

    fun validateTransactionForm(
        title: String,
        amountInput: String,
        currency: String,
        hasFromAccount: Boolean,
        isTransfer: Boolean,
        hasDistinctToAccount: Boolean,
        applyTax: Boolean = false,
        taxPercentInput: String = ""
    ): TransactionFormValidation {
        val cleanTitle = title.trim()
        val titleErr = when {
            cleanTitle.isEmpty() -> ERROR_REQUIRED
            cleanTitle.length > 120 -> "Keep description under 120 characters"
            else -> null
        }

        val scale = CountryRegionCatalog.currencyScale(currency)
        val rawAmt = amountInput.trim()
        val amountErr = when {
            rawAmt.isEmpty() -> ERROR_REQUIRED
            else -> {
                val parsed = FinoraDomainEngine.parseMajorToMinorUnits(rawAmt, scale)
                when {
                    parsed == null -> "Enter a valid numeric amount"
                    parsed <= 0L -> "Amount must be greater than zero"
                    parsed > 999_999_999_999L -> "Amount exceeds supported limit"
                    else -> null
                }
            }
        }

        val accountErr = if (!hasFromAccount) "Select an account first" else null
        val toAccountErr = if (isTransfer && !hasDistinctToAccount) "Select a different destination account" else null

        val taxErr = if (applyTax && !isTransfer) {
            val rawTax = taxPercentInput.trim()
            if (rawTax.isEmpty()) {
                ERROR_REQUIRED
            } else {
                val pct = rawTax.toDoubleOrNull()
                if (pct == null || pct < 0.0 || pct > 100.0) {
                    "Enter a valid tax rate between 0 and 100%"
                } else null
            }
        } else null

        return TransactionFormValidation(
            titleError = titleErr,
            amountError = amountErr,
            accountError = accountErr,
            toAccountError = toAccountErr,
            taxPercentError = taxErr
        )
    }

    data class BudgetFormValidation(
        val categoryError: String? = null,
        val limitError: String? = null,
        val customDateError: String? = null
    ) {
        val isValid: Boolean
            get() = categoryError == null && limitError == null && customDateError == null
    }

    fun validateBudgetForm(
        category: String,
        limitInput: String,
        currency: String,
        isCustomRange: Boolean = false,
        startEpochMs: Long? = null,
        endEpochMs: Long? = null
    ): BudgetFormValidation {
        val catErr = if (category.trim().isEmpty()) ERROR_REQUIRED else null
        val scale = CountryRegionCatalog.currencyScale(currency)
        val raw = limitInput.trim()
        val limitErr = when {
            raw.isEmpty() -> ERROR_REQUIRED
            else -> {
                val parsed = FinoraDomainEngine.parseMajorToMinorUnits(raw, scale)
                when {
                    parsed == null -> "Enter a valid numeric budget limit"
                    parsed <= 0L -> "Budget limit must be greater than zero"
                    else -> null
                }
            }
        }
        val dateErr = if (isCustomRange && (startEpochMs == null || endEpochMs == null || endEpochMs < startEpochMs)) {
            "End date must be on or after start date"
        } else null
        return BudgetFormValidation(catErr, limitErr, dateErr)
    }

    data class SavingsGoalFormValidation(
        val nameError: String? = null,
        val targetError: String? = null
    ) {
        val isValid: Boolean get() = nameError == null && targetError == null
    }

    fun validateSavingsGoalForm(
        name: String,
        targetInput: String,
        currency: String
    ): SavingsGoalFormValidation {
        val cleanName = name.trim()
        val nameErr = when {
            cleanName.isEmpty() -> ERROR_REQUIRED
            cleanName.length < 2 -> "Enter at least 2 characters"
            else -> null
        }
        val scale = CountryRegionCatalog.currencyScale(currency)
        val raw = targetInput.trim()
        val targetErr = when {
            raw.isEmpty() -> ERROR_REQUIRED
            else -> {
                val parsed = FinoraDomainEngine.parseMajorToMinorUnits(raw, scale)
                if (parsed == null || parsed <= 0L) "Enter a target amount greater than zero" else null
            }
        }
        return SavingsGoalFormValidation(nameErr, targetErr)
    }

    data class AuthFormValidation(
        val fullNameError: String? = null,
        val emailError: String? = null,
        val passwordError: String? = null,
        val confirmPasswordError: String? = null
    ) {
        val isValid: Boolean
            get() = fullNameError == null && emailError == null && passwordError == null && confirmPasswordError == null
    }

    private val basicEmailRegex = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    fun validateSignInForm(email: String, password: String): AuthFormValidation {
        val cleanEmail = email.trim()
        val emailErr = when {
            cleanEmail.isEmpty() -> ERROR_REQUIRED
            !basicEmailRegex.matches(cleanEmail) -> "Enter a valid email address"
            else -> null
        }
        val passErr = if (password.isEmpty()) ERROR_REQUIRED else null
        return AuthFormValidation(emailError = emailErr, passwordError = passErr)
    }

    fun validateRegistrationForm(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String
    ): AuthFormValidation {
        val cleanName = fullName.trim()
        val nameErr = when {
            cleanName.isEmpty() -> ERROR_REQUIRED
            cleanName.length < 2 -> "Enter your full name (at least 2 characters)"
            else -> null
        }
        val cleanEmail = email.trim()
        val emailErr = when {
            cleanEmail.isEmpty() -> ERROR_REQUIRED
            !basicEmailRegex.matches(cleanEmail) -> "Enter a valid email address"
            else -> null
        }
        val passErr = when {
            password.isEmpty() -> ERROR_REQUIRED
            password.length < 8 -> "Password must be at least 8 characters"
            else -> null
        }
        val confirmErr = when {
            confirmPassword.isEmpty() -> ERROR_REQUIRED
            confirmPassword != password -> "Passwords do not match"
            else -> null
        }
        return AuthFormValidation(
            fullNameError = nameErr,
            emailError = emailErr,
            passwordError = passErr,
            confirmPasswordError = confirmErr
        )
    }

    data class KhataCustomerValidation(
        val nameError: String? = null,
        val phoneError: String? = null
    ) {
        val isValid: Boolean get() = nameError == null && phoneError == null
    }

    fun validateKhataCustomer(
        fullName: String,
        mobileNumber: String,
        duplicateOwnerName: String? = null
    ): KhataCustomerValidation {
        val cleanName = fullName.trim()
        val nameErr = when {
            cleanName.isEmpty() -> ERROR_REQUIRED
            cleanName.length < 2 -> "Enter at least 2 characters"
            else -> null
        }
        val rawPhone = mobileNumber.trim()
        val normalized = FinoraDomainEngine.normalizePhoneNumber(rawPhone)
        val phoneErr = when {
            rawPhone.isEmpty() -> ERROR_REQUIRED
            !FinoraDomainEngine.isValidPhoneNumber(normalized) -> "Enter a valid mobile number (7–15 digits)"
            !duplicateOwnerName.isNullOrBlank() -> "'$duplicateOwnerName' already uses this mobile number"
            else -> null
        }
        return KhataCustomerValidation(nameErr, phoneErr)
    }

    data class KhataEntryFormValidation(
        val customerError: String? = null,
        val directionError: String? = null,
        val amountError: String? = null,
        val dateError: String? = null
    ) {
        val isValid: Boolean
            get() = customerError == null &&
                directionError == null &&
                amountError == null &&
                dateError == null

        val firstInvalidFieldKey: String?
            get() = when {
                customerError != null -> "customer"
                directionError != null -> "direction"
                amountError != null -> "amount"
                dateError != null -> "date"
                else -> null
            }
    }

    fun validateKhataEntryForm(
        hasCustomer: Boolean,
        hasDirection: Boolean,
        amountInput: String,
        currency: String,
        dateEpochMs: Long
    ): KhataEntryFormValidation {
        val customerErr = if (!hasCustomer) "Select a customer first" else null
        val directionErr = if (!hasDirection) "Select YOU GAVE or YOU RECEIVED" else null
        val scale = CountryRegionCatalog.currencyScale(currency)
        val rawAmt = amountInput.trim()
        val amountErr = when {
            rawAmt.isEmpty() -> ERROR_REQUIRED
            else -> {
                val parsed = FinoraDomainEngine.parseMajorToMinorUnits(rawAmt, scale)
                when {
                    parsed == null -> "Enter a valid numeric amount"
                    parsed <= 0L -> "Amount must be greater than zero"
                    parsed > 999_999_999_999L -> "Amount exceeds supported limit"
                    else -> null
                }
            }
        }
        val dateErr = if (dateEpochMs <= 0L) "Select a valid date" else null
        return KhataEntryFormValidation(
            customerError = customerErr,
            directionError = directionErr,
            amountError = amountErr,
            dateError = dateErr
        )
    }
}
