package com.example.core.firebase

import androidx.annotation.Keep
import com.example.core.model.WorkspaceType
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class WorkspaceRole(val wireValue: String) {
    OWNER("OWNER"),
    ADMIN("ADMIN"),
    MEMBER("MEMBER"),
    VIEWER("VIEWER");

    val canWriteRecords: Boolean
        get() = this == OWNER || this == ADMIN || this == MEMBER

    val canManageMembers: Boolean
        get() = this == OWNER || this == ADMIN

    companion object {
        fun fromWire(raw: String?): WorkspaceRole =
            entries.firstOrNull { it.wireValue == raw } ?: VIEWER
    }
}

enum class MembershipStatus(val wireValue: String) {
    ACTIVE("ACTIVE"),
    INVITED("INVITED"),
    REVOKED("REVOKED");

    companion object {
        fun fromWire(raw: String?): MembershipStatus =
            entries.firstOrNull { it.wireValue == raw } ?: REVOKED
    }
}

enum class ContactImportSource(val wireValue: String, val displayLabel: String) {
    CONTACT_PICKER("CONTACT_PICKER", "Contact Picker"),
    MANUAL("MANUAL", "Manual Entry");

    companion object {
        fun fromWire(raw: String?): ContactImportSource =
            entries.firstOrNull { it.wireValue == raw } ?: MANUAL
    }
}

enum class ContactRelationship(val wireValue: String, val label: String) {
    CUSTOMER("CUSTOMER", "Customer"),
    SUPPLIER("SUPPLIER", "Supplier"),
    FAMILY("FAMILY", "Family"),
    FRIEND("FRIEND", "Friend / Personal"),
    OTHER("OTHER", "Other");

    companion object {
        fun fromWire(raw: String?): ContactRelationship =
            entries.firstOrNull { it.wireValue == raw } ?: OTHER
    }
}

enum class AccountKind(val wireValue: String, val label: String) {
    CASH("CASH", "Cash"),
    BANK("BANK", "Bank Account"),
    WALLET("WALLET", "Digital Wallet"),
    CREDIT_CARD("CREDIT_CARD", "Credit Card"),
    OTHER("OTHER", "Other Account");

    companion object {
        fun fromWire(raw: String?): AccountKind =
            entries.firstOrNull { it.wireValue == raw } ?: OTHER
    }
}

enum class TransactionKind(val wireValue: String, val label: String) {
    INCOME("INCOME", "Income"),
    EXPENSE("EXPENSE", "Expense"),
    TRANSFER("TRANSFER", "Transfer"),
    REFUND("REFUND", "Refund");

    companion object {
        fun fromWire(raw: String?): TransactionKind =
            entries.firstOrNull { it.wireValue == raw } ?: EXPENSE
    }
}

enum class KhataDirection(val wireValue: String, val label: String) {
    GIVEN("GIVEN", "Money Given"),
    RECEIVED("RECEIVED", "Money Received"),
    SETTLEMENT("SETTLEMENT", "Settlement");

    companion object {
        fun fromWire(raw: String?): KhataDirection =
            entries.firstOrNull { it.wireValue == raw } ?: GIVEN
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    val uid: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val preferredLanguage: String = "en",
    val preferredCurrency: String = "INR",
    val themePreference: String = "system",
    val themeFamily: String? = null,
    val reducedMotion: Boolean? = null,
    val soundEffectsEnabled: Boolean? = null,
    val soundVolume: Double? = null,
    val hapticFeedbackEnabled: Boolean? = null,
    val hideBalanceOnDashboard: Boolean? = null,
    val hideKhataBalances: Boolean? = null,
    val activeWorkspaceType: String? = null,
    val preferencesUpdatedAtMs: Long? = null,
    val accountStatus: String = "ACTIVE",
    val onboardingCompleted: Boolean = false,
    val countryRegion: String? = null,
    val ageRange: String? = null,
    val preferredCategories: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationSettingsDoc(
    val userId: String = "",
    val categoryEnabled: Map<String, Boolean> = emptyMap(),
    val quietHoursEnabled: Boolean = false,
    val quietHoursStart: String = "22:00",
    val quietHoursEnd: String = "07:00",
    val timeZone: String = "Asia/Kolkata",
    val hideSensitiveAmountsOnLockScreen: Boolean = true,
    val promotionalOptIn: Boolean = false,
    val updatedAt: Timestamp? = null
)

/**
 * Stored separately under /users/{userId}/onboarding/financialProfile.
 * Questionnaire answers represent optional planning preferences ONLY —
 * NEVER real accounts, balances, or transactions.
 */
@Keep
@IgnoreExtraProperties
data class FinancialProfileOnboardingDoc(
    val userId: String = "",
    val incomeSources: List<String> = emptyList(),
    val incomeRange: String? = null,
    val incomeFrequency: String? = null,
    val spendingRange: String? = null,
    val mainSpendingCategories: List<String> = emptyList(),
    val fixedExpensesSummary: String? = null,
    val estimatedMonthlyBudgetTarget: String? = null,
    val selectedGoals: List<String> = emptyList(),
    val plannedAccountTypes: List<String> = emptyList(),
    val reportingCurrency: String = "INR",
    val monthlyReportDay: Long = 1L,
    val budgetAlertsEnabled: Boolean = true,
    val remindersEnabled: Boolean = true,
    val skippedQuestionnaire: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DeviceSessionDoc(
    @DocumentId val id: String = "",
    val deviceId: String = "",
    val userId: String = "",
    val platform: String = "ANDROID",
    val deviceLabel: String = "",
    val sessionStatus: String = "ACTIVE",
    val registeredAt: Timestamp? = null,
    val lastActiveAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class NotificationDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val categoryId: String = "notif_security",
    val title: String = "",
    val message: String = "",
    val readState: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

enum class InvitationStatus(val wireValue: String, val label: String) {
    PENDING("PENDING", "Pending"),
    ACCEPTED("ACCEPTED", "Accepted"),
    EXPIRED("EXPIRED", "Expired"),
    REVOKED("REVOKED", "Revoked");

    companion object {
        fun fromWire(raw: String?): InvitationStatus =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: PENDING
    }
}

enum class BudgetStatus(val wireValue: String, val label: String) {
    ACTIVE("ACTIVE", "Active"),
    PAUSED("PAUSED", "Paused"),
    ARCHIVED("ARCHIVED", "Archived");

    companion object {
        fun fromWire(raw: String?): BudgetStatus =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: ACTIVE
    }
}

enum class PaymentStatus(val wireValue: String, val label: String) {
    PAID("PAID", "Paid"),
    PENDING("PENDING", "Pending");

    companion object {
        fun fromWire(raw: String?): PaymentStatus =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: PAID
    }
}

enum class PaymentMethod(val wireValue: String, val label: String) {
    CASH("CASH", "Cash"),
    BANK_TRANSFER("BANK_TRANSFER", "Bank Transfer"),
    UPI("UPI", "UPI"),
    CARD("CARD", "Card"),
    CHEQUE("CHEQUE", "Cheque"),
    OTHER("OTHER", "Other");

    companion object {
        fun fromWire(raw: String?): PaymentMethod =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: OTHER
    }
}

@Keep
@IgnoreExtraProperties
data class WorkspaceDoc(
    @DocumentId val id: String = "",
    val name: String = "",
    val type: String = "PERSONAL",
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val currency: String = "INR",
    val businessType: String? = null,
    val countryCode: String? = null,
    val timeZoneId: String? = null,
    val dateFormatPattern: String? = null,
    val businessAddress: String? = null,
    val taxRegistrationNumber: String? = null,
    val taxSystemLabel: String? = null,
    val defaultTaxPercent: Double? = null,
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedType(): WorkspaceType = when (type) {
        "FAMILY" -> WorkspaceType.FAMILY
        "BUSINESS" -> WorkspaceType.BUSINESS
        else -> WorkspaceType.PERSONAL
    }
}

@Keep
@IgnoreExtraProperties
data class WorkspaceMembershipDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val userId: String = "",
    val role: String = "VIEWER",
    val status: String = "ACTIVE",
    val memberDisplayName: String? = null,
    val memberEmailMasked: String? = null,
    val joinedEpochMs: Long? = null,
    val invitedByUid: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedRole(): WorkspaceRole = WorkspaceRole.fromWire(role)
    fun resolvedStatus(): MembershipStatus = MembershipStatus.fromWire(status)
    fun resolvedJoinedEpochMs(): Long = joinedEpochMs ?: (createdAt?.toDate()?.time ?: 0L)
}

@Keep
@IgnoreExtraProperties
data class WorkspaceInvitationDoc(
    @DocumentId val id: String = "",
    val invitationId: String = "",
    val workspaceId: String = "",
    val workspaceName: String = "",
    val invitedByUid: String = "",
    val invitedByRole: String = "OWNER",
    val invitedByName: String? = null,
    val role: String = "MEMBER",
    val targetEmailMasked: String = "",
    val status: String = "PENDING",
    val expiresAtEpochMs: Long = 0L,
    val deliveryStatus: String = "DELIVERY_PROVIDER_NOT_CONFIGURED",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
    val acceptedAt: Timestamp? = null,
    val revokedAt: Timestamp? = null
) {
    fun resolvedId(): String = invitationId.ifBlank { id }
    fun resolvedRole(): WorkspaceRole = WorkspaceRole.fromWire(role)
    fun resolvedStatus(nowEpochMs: Long = System.currentTimeMillis()): InvitationStatus {
        val base = InvitationStatus.fromWire(status)
        return if (base == InvitationStatus.PENDING && expiresAtEpochMs > 0L && nowEpochMs > expiresAtEpochMs) {
            InvitationStatus.EXPIRED
        } else {
            base
        }
    }
}

@Keep
@IgnoreExtraProperties
data class WorkspaceContactDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val fullName: String = "",
    val phoneNumber: String = "",
    val notes: String? = null,
    val relationshipType: String = "OTHER",
    val importSource: String = "MANUAL",
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedImportSource(): ContactImportSource = ContactImportSource.fromWire(importSource)
    fun resolvedRelationship(): ContactRelationship = ContactRelationship.fromWire(relationshipType)
}

@Keep
@IgnoreExtraProperties
data class AccountDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val accountType: String = "BANK",
    val currency: String = "INR",
    val balanceMinor: Long = 0L,
    val openingBalanceMinor: Long = 0L,
    val institutionNote: String? = null,
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedKind(): AccountKind = AccountKind.fromWire(accountType)
}

@Keep
@IgnoreExtraProperties
data class TransactionDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val kind: String = "EXPENSE",
    val title: String = "",
    val category: String = "Other",
    val accountId: String = "",
    val toAccountId: String? = null,
    val amountMinor: Long = 0L,
    val currency: String = "INR",
    val fxRateToInrMicros: Long = 1_000_000L,
    val reportingInrMinor: Long = 0L,
    val notes: String? = null,
    val dateEpochMs: Long = 0L,
    val recurring: Boolean = false,
    val linkedOriginalTxId: String? = null,
    val recurringPaymentId: String? = null,
    val recurringOccurrenceKey: String? = null,
    val paymentStatus: String = "PAID",
    val paymentMethod: String? = null,
    val partyContactId: String? = null,
    val partyName: String? = null,
    val taxPercent: Double? = null,
    val taxMinor: Long? = null,
    val taxInclusive: Boolean? = null,
    val fxSourceLabel: String? = null,
    val fxCapturedAtEpochMs: Long? = null,
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedKind(): TransactionKind = TransactionKind.fromWire(kind)
    fun resolvedPaymentStatus(): PaymentStatus = PaymentStatus.fromWire(paymentStatus)
    fun resolvedPaymentMethod(): PaymentMethod? = paymentMethod?.let { PaymentMethod.fromWire(it) }
}

@Keep
@IgnoreExtraProperties
data class BudgetDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String? = null,
    val category: String = "",
    val limitMinor: Long = 0L,
    val currency: String = "INR",
    val period: String = "MONTHLY",
    val status: String = "ACTIVE",
    val startDateEpochMs: Long? = null,
    val endDateEpochMs: Long? = null,
    val notes: String? = null,
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedTitle(): String = name?.trim()?.takeIf { it.isNotEmpty() } ?: category
    fun resolvedStatus(): BudgetStatus = BudgetStatus.fromWire(status)
}

enum class SavingsGoalStatus(val wireValue: String, val label: String) {
    ACTIVE("ACTIVE", "Active"),
    PAUSED("PAUSED", "Paused"),
    COMPLETED("COMPLETED", "Completed"),
    ARCHIVED("ARCHIVED", "Archived");

    companion object {
        fun fromWire(raw: String?): SavingsGoalStatus =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: ACTIVE
    }
}

enum class SavingsContributionMode(val wireValue: String, val label: String) {
    MANUAL("MANUAL", "Manual Progress"),
    ACCOUNT_TRANSFER("ACCOUNT_TRANSFER", "Account-Funded Allocation");

    companion object {
        fun fromWire(raw: String?): SavingsContributionMode =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

object SavingsGoalCategories {
    val defaults: List<String> = listOf(
        "Emergency Fund",
        "Education",
        "Travel",
        "Technology",
        "Vehicle",
        "Home",
        "Personal",
        "Other"
    )
}

@Keep
@IgnoreExtraProperties
data class SavingsGoalDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val targetMinor: Long = 0L,
    val savedMinor: Long = 0L,
    val currency: String = "INR",
    val targetDateLabel: String? = null,
    val targetDateEpochMs: Long? = null,
    val description: String? = null,
    val category: String = "Personal",
    val status: String = "ACTIVE",
    val createdEpochMs: Long = 0L,
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedStatus(): SavingsGoalStatus {
        val explicit = status.trim().uppercase()
        return when {
            explicit == "ARCHIVED" -> SavingsGoalStatus.ARCHIVED
            explicit == "PAUSED" -> SavingsGoalStatus.PAUSED
            explicit == "COMPLETED" -> SavingsGoalStatus.COMPLETED
            targetMinor > 0L && savedMinor >= targetMinor -> SavingsGoalStatus.COMPLETED
            else -> SavingsGoalStatus.ACTIVE
        }
    }
}

@Keep
@IgnoreExtraProperties
data class SavingsContributionDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val goalId: String = "",
    val amountMinor: Long = 0L,
    val currency: String = "INR",
    val fundingMode: String = "MANUAL", // MANUAL | ACCOUNT_TRANSFER
    val sourceAccountId: String? = null,
    val dateEpochMs: Long = 0L,
    val note: String? = null,
    val isInitialContribution: Boolean = false,
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedFundingMode(): SavingsContributionMode = SavingsContributionMode.fromWire(fundingMode)
}

@Keep
@IgnoreExtraProperties
data class FinancialReminderDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val notes: String? = null,
    val dueEpochMs: Long = 0L,
    val leadMinutes: Long = 0L,
    val enabled: Boolean = true,
    val completed: Boolean = false,
    val linkedEntityType: String? = null,
    val linkedEntityId: String? = null,
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DebtOrBillDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val recordType: String = "BILL_REMINDER", // LOAN, CREDIT_DUE, BILL_REMINDER, RECEIVABLE, PAYABLE
    val totalMinor: Long = 0L,
    val remainingMinor: Long = 0L,
    val currency: String = "INR",
    val dueDateLabel: String? = null,
    val dueEpochMs: Long? = null,
    val status: String = "ACTIVE", // ACTIVE, PAID
    val contactId: String? = null,
    val partyName: String? = null,
    val notes: String? = null,
    val lastSettlementIdempotencyKey: String? = null,
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class KhataEntryDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val contactId: String = "",
    val direction: String = "GIVEN", // GIVEN, RECEIVED, SETTLEMENT
    val amountMinor: Long = 0L,
    val currency: String = "INR",
    val note: String? = null,
    val dateEpochMs: Long = 0L,
    val settled: Boolean = false,
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedDirection(): KhataDirection = KhataDirection.fromWire(direction)
}

@Keep
@IgnoreExtraProperties
data class InvoiceDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceNumber: String = "",
    val customerName: String = "",
    val contactId: String? = null,
    val subtotalMinor: Long = 0L,
    val gstPercent: Long = 0L,
    val gstMinor: Long = 0L,
    val totalMinor: Long = 0L,
    val currency: String = "INR",
    val status: String = "DRAFT", // DRAFT, SENT, PARTIAL, PAID, OVERDUE
    val dueDateLabel: String? = null,
    val gstinOptional: String? = null,
    val notes: String? = null,
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FamilySplitDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val title: String = "",
    val totalMinor: Long = 0L,
    val currency: String = "INR",
    val paidByName: String = "",
    val splitMode: String = "EQUAL", // EQUAL, CUSTOM
    val participantsSummary: String = "",
    val settled: Boolean = false,
    val dateEpochMs: Long = 0L,
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InventoryItemDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val sku: String? = null,
    val quantity: Long = 0L,
    val unitPriceMinor: Long = 0L,
    val currency: String = "INR",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

enum class RecurringFrequency(val wireValue: String, val label: String) {
    WEEKLY("WEEKLY", "Weekly"),
    MONTHLY("MONTHLY", "Monthly"),
    QUARTERLY("QUARTERLY", "Quarterly"),
    YEARLY("YEARLY", "Yearly");

    companion object {
        fun fromWire(raw: String?): RecurringFrequency =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: MONTHLY
    }
}

@Keep
@IgnoreExtraProperties
data class RecurringPaymentDoc(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val amountMinor: Long = 0L,
    val currency: String = "INR",
    val category: String = "Subscriptions",
    val frequency: String = "MONTHLY",
    val nextDueEpochMs: Long = 0L,
    val reminderEnabled: Boolean = true,
    val active: Boolean = true,
    val notes: String? = null,
    val lastPaidOccurrenceKey: String? = null,
    val lastPaidEpochMs: Long? = null,
    val idempotencyKey: String = "",
    val revision: Long = 1L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedFrequency(): RecurringFrequency = RecurringFrequency.fromWire(frequency)
}
