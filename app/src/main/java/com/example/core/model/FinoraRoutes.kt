package com.example.core.model

/**
 * Scalable, deep-link-ready route registry for FINORA's multi-page architecture.
 * Covers Personal Finance (16 pages), Family Finance (12 pages), Business Finance (17 pages),
 * Digital Udhar Khata (10 pages), Notification Center, AI Assistant, and Dedicated Settings (15 pages).
 */
object FinoraRoutes {
    // Primary Shell Tabs
    const val PERSONAL_OVERVIEW = "personal/overview"
    const val PERSONAL_TRANSACTIONS = "personal/transactions"
    const val KHATA_OVERVIEW = "khata/overview"
    const val MORE_DIRECTORY = "more/directory"

    // Personal Finance dedicated modules
    const val PERSONAL_INCOME = "personal/income"
    const val PERSONAL_EXPENSES = "personal/expenses"
    const val PERSONAL_EXPENSES_CATEGORY = "personal/expenses?category={category}"
    const val PERSONAL_ACCOUNTS = "personal/accounts"
    const val PERSONAL_ADD_ACCOUNT = "personal/accounts/add"
    const val PERSONAL_ACCOUNT_DETAIL = "personal/accounts/{accountId}"
    const val PERSONAL_BALANCE_DETAILS = "personal/balance_details"
    const val PERSONAL_TRANSACTION_DETAIL = "personal/transactions/{txId}"
    const val PERSONAL_ADD_INCOME = "personal/add_income"
    const val PERSONAL_ADD_EXPENSE = "personal/add_expense"
    const val PERSONAL_TRANSFERS = "personal/transfers"
    const val PERSONAL_RECURRING = "personal/recurring"
    const val PERSONAL_BILLS = "personal/bills"
    const val PERSONAL_CATEGORIES = "personal/categories"
    const val PERSONAL_BUDGETS = "personal/budgets"
    const val PERSONAL_SAVINGS = "personal/savings"
    const val PERSONAL_SAVINGS_DETAIL = "personal/savings/{goalId}"
    const val PERSONAL_CALENDAR = "personal/calendar"
    const val PERSONAL_DEBTS = "personal/debts"
    const val PERSONAL_REPORTS = "personal/reports"
    const val PERSONAL_NET_WORTH = "personal/net_worth"

    // Family Finance dedicated pages
    const val FAMILY_OVERVIEW = "family/overview"
    const val FAMILY_MEMBERS = "family/members"
    const val FAMILY_INVITATIONS = "family/invitations"
    const val FAMILY_SHARED_EXPENSES = "family/shared_expenses"
    const val FAMILY_SPLITTING = "family/splitting"
    const val FAMILY_CONTRIBUTIONS = "family/contributions"
    const val FAMILY_BUDGETS = "family/budgets"
    const val FAMILY_SAVINGS = "family/savings"
    const val FAMILY_BILLS = "family/bills"
    const val FAMILY_ACTIVITY = "family/activity"
    const val FAMILY_ROLES = "family/roles"
    const val FAMILY_REPORTS = "family/reports"

    // Business Finance dedicated pages
    const val BUSINESS_OVERVIEW = "business/overview"
    const val BUSINESS_CUSTOMERS = "business/customers"
    const val BUSINESS_SUPPLIERS = "business/suppliers"
    const val BUSINESS_SALES = "business/sales"
    const val BUSINESS_PURCHASES = "business/purchases"
    const val BUSINESS_CASH_BOOK = "business/cash_book"
    const val BUSINESS_PAYMENTS = "business/payments"
    const val BUSINESS_EXPENSES = "business/expenses"
    const val BUSINESS_INVENTORY = "business/inventory"
    const val BUSINESS_INVOICES = "business/invoices"
    const val BUSINESS_INVOICE_DETAIL = "business/invoices/{invoiceId}"
    const val BUSINESS_CREATE_INVOICE = "business/invoices/create"
    const val BUSINESS_INVOICE_TEMPLATES = "business/invoice_templates"
    const val BUSINESS_GST_SETTINGS = "business/gst_fields"
    const val BUSINESS_OUTSTANDING = "business/outstanding"
    const val BUSINESS_REPORTS = "business/reports"
    const val BUSINESS_SETTINGS = "business/settings"

    // Digital Udhar Khata dedicated pages
    const val KHATA_PEOPLE = "khata/people"
    const val KHATA_ADD_CUSTOMER = "khata/add_customer"
    const val KHATA_GIVEN = "khata/given"
    const val KHATA_RECEIVED = "khata/received"
    const val KHATA_ADD_ENTRY = "khata/add_entry"
    const val KHATA_ADD_ENTRY_FOR_CONTACT = "khata/add_entry/{contactId}"
    const val KHATA_ADD_GIVEN = "khata/add_given"
    const val KHATA_ADD_RECEIVED = "khata/add_received"
    const val KHATA_PERSON_LEDGER = "khata/ledger/{contactId}"
    const val KHATA_HISTORY = "khata/history"
    const val KHATA_SETTLEMENTS = "khata/settlements"
    const val KHATA_REMINDERS = "khata/reminders"
    const val KHATA_REPORTS = "khata/reports"

    // Notification Center & AI Assistant
    const val NOTIFICATIONS = "notifications"
    const val AI_ASSISTANT = "ai_assistant"

    // Dedicated Settings Section
    const val SETTINGS_HUB = "settings"
    const val SETTINGS_PROFILE = "settings/profile"
    const val SETTINGS_SECURITY = "settings/security"
    const val SETTINGS_APP_LOCK = "settings/app_lock"
    const val SETTINGS_PRIVACY_CENTER = "settings/privacy_center"
    const val SETTINGS_DEVICES = "settings/devices"
    const val SETTINGS_SYNC_STATUS = "settings/sync_status"
    const val SETTINGS_APPEARANCE = "settings/appearance"
    const val SETTINGS_LANGUAGE = "settings/language"
    const val SETTINGS_CURRENCY = "settings/currency"
    const val SETTINGS_REGIONAL = "settings/regional"
    const val SETTINGS_NOTIFICATIONS = "settings/notifications"
    const val SETTINGS_SOUND_HAPTICS = "settings/sound_haptics"
    const val SETTINGS_PRIVACY = "settings/privacy"
    const val SETTINGS_CONTACTS = "settings/contacts"
    const val SETTINGS_WORKSPACES = "settings/workspaces"
    const val SETTINGS_EXPORT = "settings/export"
    const val SETTINGS_PDF_REPORTS = "settings/pdf_reports"
    const val SETTINGS_DELETE_ACCOUNT = "settings/delete_account"
    const val SETTINGS_HELP = "settings/help"
    const val SETTINGS_ABOUT = "settings/about"

    enum class ShellTopBarMode {
        DASHBOARD_FULL,
        COMPACT_PRIMARY,
        SUBSCREEN_HIDDEN
    }

    fun accountDetail(accountId: String) = "personal/accounts/$accountId"
    fun transactionDetail(txId: String) = "personal/transactions/$txId"
    fun savingsGoalDetail(goalId: String) = "personal/savings/$goalId"
    fun invoiceDetail(invoiceId: String) = "business/invoices/$invoiceId"
    fun khataPersonLedger(contactId: String) = "khata/ledger/$contactId"
    fun khataAddEntryFor(contactId: String) = "khata/add_entry/$contactId"
    fun expensesCategory(category: String): String =
        "personal/expenses?category=${java.net.URLEncoder.encode(category, "UTF-8")}"

    /**
     * Context-aware top bar visibility:
     * - Overview Dashboard shows the full brand + workspace selector + notifications + settings bar.
     * - Other primary tabs (Ledger, Khata, AI, More) show a clean compact contextual top bar with Settings & Notifications.
     * - Dedicated subscreens, forms, detail views, and settings pages use their own EditorialPageHeader
     *   to avoid duplicate stacked headers and visual clutter.
     */
    fun topBarModeForRoute(route: String?): ShellTopBarMode {
        return when (route) {
            null, "", PERSONAL_OVERVIEW -> ShellTopBarMode.DASHBOARD_FULL
            PERSONAL_TRANSACTIONS, KHATA_OVERVIEW, AI_ASSISTANT, MORE_DIRECTORY -> ShellTopBarMode.COMPACT_PRIMARY
            else -> ShellTopBarMode.SUBSCREEN_HIDDEN
        }
    }

    /**
     * Maps any route in FINORA to its owning primary bottom navigation tab so active
     * tab highlighting and top-tab switching always reflect the real current destination.
     */
    fun tabForRoute(route: String?): String {
        if (route.isNullOrBlank()) return PERSONAL_OVERVIEW
        return when {
            route == PERSONAL_TRANSACTIONS ||
                route == PERSONAL_INCOME ||
                route == PERSONAL_EXPENSES ||
                route.startsWith("personal/expenses") ||
                route == PERSONAL_TRANSFERS ||
                route == PERSONAL_ADD_INCOME ||
                route == PERSONAL_ADD_EXPENSE ||
                route.startsWith("personal/transactions/") -> PERSONAL_TRANSACTIONS
            route.startsWith("khata/") -> KHATA_OVERVIEW
            route == AI_ASSISTANT -> AI_ASSISTANT
            route.startsWith("more/") ||
                route.startsWith("family/") ||
                route.startsWith("business/") ||
                route.startsWith("settings") ||
                route == NOTIFICATIONS -> MORE_DIRECTORY
            else -> PERSONAL_OVERVIEW
        }
    }
}
