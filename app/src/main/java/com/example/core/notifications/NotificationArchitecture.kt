package com.example.core.notifications

enum class NotificationCategory(
    val id: String,
    val title: String,
    val description: String,
    val defaultEnabled: Boolean,
    val isMandatorySecurity: Boolean = false
) {
    BILL_DUE_REMINDERS(
        id = "notif_bill_due",
        title = "Bill Reminders",
        description = "Advance alerts before utility, rent, or credit card due dates.",
        defaultEnabled = true
    ),
    BUDGET_WARNINGS(
        id = "notif_budget_warn",
        title = "Budget Alerts",
        description = "Threshold alerts at 75%, 90%, and 100% of category budgets.",
        defaultEnabled = true
    ),
    SAVINGS_GOAL_UPDATES(
        id = "notif_savings_goal",
        title = "Savings Milestones",
        description = "Milestone progress notifications toward personal and shared goals.",
        defaultEnabled = false
    ),
    UDHAR_PAYMENT_REMINDERS(
        id = "notif_udhar_due",
        title = "Udhar Reminders",
        description = "Polite follow-up reminders for receivable and payable Khata balances.",
        defaultEnabled = true
    ),
    INVOICE_DUE_REMINDERS(
        id = "notif_invoice_due",
        title = "Invoice Due Reminders",
        description = "Upcoming and overdue client invoice payment reminders in Business workspace.",
        defaultEnabled = true
    ),
    FAMILY_WORKSPACE_ACTIVITY(
        id = "notif_family_activity",
        title = "Family Workspace Activity",
        description = "Shared expense additions, contribution updates, and role changes.",
        defaultEnabled = true
    ),
    BUSINESS_PAYMENT_REMINDERS(
        id = "notif_business_payments",
        title = "Business Payment Reminders",
        description = "Supplier payables, customer settlements, and cash book reminders.",
        defaultEnabled = true
    ),
    SECURITY_ALERTS(
        id = "notif_security",
        title = "Security Alerts",
        description = "New device sign-ins, 3-device limit warnings, and session revocations.",
        defaultEnabled = true,
        isMandatorySecurity = true
    ),
    SYNC_STATUS(
        id = "notif_sync_status",
        title = "Sync Failures",
        description = "Alerts if offline queued changes require conflict review or retry.",
        defaultEnabled = true
    )
}

data class NotificationPreferencesState(
    val categoryEnabled: Map<NotificationCategory, Boolean> =
        NotificationCategory.entries.associateWith { it.defaultEnabled },
    val hideSensitiveAmountsOnLockScreen: Boolean = true,
    val pushDeliveryConfigured: Boolean = false
)
