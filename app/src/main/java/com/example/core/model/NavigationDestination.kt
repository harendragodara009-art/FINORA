package com.example.core.model

enum class NavSection {
    CORE,
    LEDGERS_AND_WORKSPACES,
    PLANNING_AND_INSIGHTS,
    INTELLIGENCE_AND_SYSTEM
}

/**
 * All 13 application destinations from the specification plus the Auth Foundation route.
 */
enum class AppDestination(
    val route: String,
    val section: NavSection,
    val showInMobileBottomBar: Boolean = false
) {
    DASHBOARD("dashboard", NavSection.CORE, showInMobileBottomBar = true),
    TRANSACTIONS("transactions", NavSection.CORE, showInMobileBottomBar = true),
    ACCOUNTS("accounts", NavSection.CORE, showInMobileBottomBar = false),
    DIGITAL_KHATA("digital_khata", NavSection.LEDGERS_AND_WORKSPACES, showInMobileBottomBar = true),
    FAMILY_FINANCE("family_finance", NavSection.LEDGERS_AND_WORKSPACES, showInMobileBottomBar = false),
    BUSINESS("business", NavSection.LEDGERS_AND_WORKSPACES, showInMobileBottomBar = false),
    INVOICES("invoices", NavSection.LEDGERS_AND_WORKSPACES, showInMobileBottomBar = false),
    BUDGETS("budgets", NavSection.PLANNING_AND_INSIGHTS, showInMobileBottomBar = true),
    SAVINGS_GOALS("savings_goals", NavSection.PLANNING_AND_INSIGHTS, showInMobileBottomBar = false),
    REPORTS("reports", NavSection.PLANNING_AND_INSIGHTS, showInMobileBottomBar = false),
    AI_ASSISTANT("ai_assistant", NavSection.INTELLIGENCE_AND_SYSTEM, showInMobileBottomBar = false),
    IMPORT_CENTER("import_center", NavSection.INTELLIGENCE_AND_SYSTEM, showInMobileBottomBar = false),
    SETTINGS("settings", NavSection.INTELLIGENCE_AND_SYSTEM, showInMobileBottomBar = false),
    AUTH_FOUNDATION("auth_foundation", NavSection.INTELLIGENCE_AND_SYSTEM, showInMobileBottomBar = false);

    companion object {
        val primaryThirteen: List<AppDestination> = entries.filter { it != AUTH_FOUNDATION }
        val mobilePrimaryBar: List<AppDestination> = entries.filter { it.showInMobileBottomBar }
        val mobileSecondaryMenu: List<AppDestination> = primaryThirteen.filter { !it.showInMobileBottomBar }

        fun fromRoute(route: String?): AppDestination =
            entries.firstOrNull { it.route == route } ?: DASHBOARD
    }
}
