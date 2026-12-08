package com.example.core.model

/**
 * Strict workspace boundaries in FINORA.
 * Personal, Family, and Business workspaces are isolated in Firestore and UI workflows.
 */
enum class WorkspaceType(
    val id: String,
    val badgeCode: String,
    val displayTitle: String,
    val isolationPolicy: String
) {
    PERSONAL(
        id = "ws_personal",
        badgeCode = "PER",
        displayTitle = "Personal Finance",
        isolationPolicy = "Strictly isolated to individual owner UID; never merged with family or business ledgers."
    ),
    FAMILY(
        id = "ws_family",
        badgeCode = "FAM",
        displayTitle = "Family Finance",
        isolationPolicy = "Scoped to shared family workspace members with OWNER, ADMIN, MEMBER, and VIEWER roles."
    ),
    BUSINESS(
        id = "ws_business",
        badgeCode = "BIZ",
        displayTitle = "Business Finance",
        isolationPolicy = "Dedicated business accounting scope for customer/supplier directories, sales, cash book, and invoices."
    )
}
