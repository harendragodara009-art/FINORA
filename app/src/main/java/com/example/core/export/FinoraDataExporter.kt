package com.example.core.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.core.firebase.AccountDoc
import com.example.core.firebase.BudgetDoc
import com.example.core.firebase.DebtOrBillDoc
import com.example.core.firebase.FamilySplitDoc
import com.example.core.firebase.FinancialReminderDoc
import com.example.core.firebase.InventoryItemDoc
import com.example.core.firebase.InvoiceDoc
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.RecurringPaymentDoc
import com.example.core.firebase.SavingsContributionDoc
import com.example.core.firebase.SavingsGoalDoc
import com.example.core.firebase.TransactionDoc
import com.example.core.firebase.UserProfileDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.money.MoneyAmount
import com.example.core.preferences.UserUiPreferences
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ExportDateRangePreset(val label: String) {
    ALL_TIME("All Time"),
    THIS_MONTH("This Month"),
    LAST_30_DAYS("Last 30 Days"),
    LAST_90_DAYS("Last 90 Days"),
    THIS_YEAR("This Year");

    fun resolveBoundsEpochMs(nowEpochMs: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply { timeInMillis = nowEpochMs }
        return when (this) {
            ALL_TIME -> 0L to Long.MAX_VALUE
            THIS_MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis to nowEpochMs
            }
            LAST_30_DAYS -> (nowEpochMs - 30L * 86_400_000L).coerceAtLeast(0L) to nowEpochMs
            LAST_90_DAYS -> (nowEpochMs - 90L * 86_400_000L).coerceAtLeast(0L) to nowEpochMs
            THIS_YEAR -> {
                cal.set(Calendar.MONTH, Calendar.JANUARY)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis to nowEpochMs
            }
        }
    }
}

data class WorkspaceExportSnapshot(
    val workspace: WorkspaceDoc?,
    val exportedByUid: String,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val activeWorkspaceRole: String = "OWNER",
    val userProfile: UserProfileDoc? = null,
    val preferences: UserUiPreferences? = null,
    val accounts: List<AccountDoc> = emptyList(),
    val transactions: List<TransactionDoc> = emptyList(),
    val budgets: List<BudgetDoc> = emptyList(),
    val savingsGoals: List<SavingsGoalDoc> = emptyList(),
    val savingsContributions: List<SavingsContributionDoc> = emptyList(),
    val recurringPayments: List<RecurringPaymentDoc> = emptyList(),
    val financialReminders: List<FinancialReminderDoc> = emptyList(),
    val debts: List<DebtOrBillDoc> = emptyList(),
    val contacts: List<WorkspaceContactDoc> = emptyList(),
    val khataEntries: List<KhataEntryDoc> = emptyList(),
    val invoices: List<InvoiceDoc> = emptyList(),
    val familySplits: List<FamilySplitDoc> = emptyList(),
    val inventory: List<InventoryItemDoc> = emptyList()
) {
    val totalRecords: Int
        get() = accounts.size + transactions.size + budgets.size + savingsGoals.size +
            savingsContributions.size + recurringPayments.size + financialReminders.size +
            debts.size + contacts.size + khataEntries.size + invoices.size +
            familySplits.size + inventory.size

    fun filteredByDateRange(startEpochMs: Long, endEpochMs: Long): WorkspaceExportSnapshot {
        if (startEpochMs <= 0L && endEpochMs == Long.MAX_VALUE) return this
        return copy(
            transactions = transactions.filter { it.dateEpochMs in startEpochMs..endEpochMs },
            savingsContributions = savingsContributions.filter { it.dateEpochMs in startEpochMs..endEpochMs },
            khataEntries = khataEntries.filter { it.dateEpochMs in startEpochMs..endEpochMs },
            familySplits = familySplits.filter { it.dateEpochMs in startEpochMs..endEpochMs },
            financialReminders = financialReminders.filter { it.dueEpochMs in startEpochMs..endEpochMs }
        )
    }

    fun permissionScopeNotice(): String {
        val wsType = workspace?.type ?: "PERSONAL"
        return when {
            activeWorkspaceRole.equals("VIEWER", ignoreCase = true) ->
                "Read-only VIEWER export: includes only records you are authorized to view in this $wsType workspace. Private personal workspaces of other members and security credentials are excluded."
            wsType == "FAMILY" || wsType == "BUSINESS" ->
                "Shared $wsType export ($activeWorkspaceRole): includes authorized records in '${workspace?.name ?: wsType}'. Other members' personal workspaces, tokens, PIN hashes, and credentials are strictly excluded."
            else ->
                "Personal export: includes your authorized profile, preferences, accounts, transactions, budgets, savings, recurring payments, reminders, and Khata records. Security tokens, passwords, and PIN vaults are strictly excluded."
        }
    }
}

/**
 * Pure, real-data JSON & RFC-4180 CSV exporter for FINORA workspaces.
 * - Exports strictly authorized real Firestore records (never injects fake rows when empty).
 * - Never exports auth tokens, refresh tokens, passwords, PINs, Keystore material, or FCM tokens.
 * - Never logs exported financial contents.
 * - Neutralizes CSV spreadsheet formula injection (=, +, -, @, tab, CR) and quotes RFC-4180 fields cleanly.
 */
object FinoraDataExporter {

    private fun formatIsoUtc(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochMs))
    }

    /**
     * Escapes a CSV cell per RFC-4180 and neutralizes leading formula-triggering characters
     * (=, +, -, @, tab, CR) so exported spreadsheets are safe in Excel / Google Sheets.
     */
    fun escapeCsvCell(raw: String?): String {
        val text = raw.orEmpty()
        val neutralized = if (text.isNotEmpty() && text[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$text"
        } else {
            text
        }
        val needsQuoting = neutralized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuoting) {
            "\"${neutralized.replace("\"", "\"\"")}\""
        } else {
            neutralized
        }
    }

    fun exportTransactionsCsv(snapshot: WorkspaceExportSnapshot): String {
        val accountNames = snapshot.accounts.associate { it.id to it.name }
        val sb = StringBuilder()
        sb.appendLine("transaction_id,date_utc,kind,title,category,account,to_account,amount_minor,currency,formatted_amount,payment_status,recurring,notes")
        snapshot.transactions.forEach { tx ->
            val formatted = MoneyAmount(tx.amountMinor, tx.currency).format()
            val row = listOf(
                tx.id,
                formatIsoUtc(tx.dateEpochMs),
                tx.kind,
                tx.title,
                tx.category,
                accountNames[tx.accountId] ?: tx.accountId,
                tx.toAccountId?.let { accountNames[it] ?: it }.orEmpty(),
                tx.amountMinor.toString(),
                tx.currency,
                formatted,
                tx.paymentStatus,
                tx.recurring.toString(),
                tx.notes.orEmpty()
            ).joinToString(",") { escapeCsvCell(it) }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    fun exportKhataCsv(snapshot: WorkspaceExportSnapshot): String {
        val contactNames = snapshot.contacts.associate { it.id to it.fullName }
        val contactPhones = snapshot.contacts.associate { it.id to it.phoneNumber }
        val sb = StringBuilder()
        sb.appendLine("entry_id,date_utc,contact_name,phone_number,direction,amount_minor,currency,formatted_amount,settled,note")
        snapshot.khataEntries.forEach { entry ->
            val formatted = MoneyAmount(entry.amountMinor, entry.currency).format()
            val row = listOf(
                entry.id,
                formatIsoUtc(entry.dateEpochMs),
                contactNames[entry.contactId] ?: entry.contactId,
                contactPhones[entry.contactId].orEmpty(),
                entry.direction,
                entry.amountMinor.toString(),
                entry.currency,
                formatted,
                entry.settled.toString(),
                entry.note.orEmpty()
            ).joinToString(",") { escapeCsvCell(it) }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    fun exportInvoicesCsv(snapshot: WorkspaceExportSnapshot): String {
        val sb = StringBuilder()
        sb.appendLine("invoice_id,invoice_number,customer_name,gstin,subtotal_minor,gst_percent,gst_minor,total_minor,currency,formatted_total,status,due_date,notes")
        snapshot.invoices.forEach { inv ->
            val formattedTotal = MoneyAmount(inv.totalMinor, inv.currency).format()
            val row = listOf(
                inv.id,
                inv.invoiceNumber,
                inv.customerName,
                inv.gstinOptional.orEmpty(),
                inv.subtotalMinor.toString(),
                inv.gstPercent.toString(),
                inv.gstMinor.toString(),
                inv.totalMinor.toString(),
                inv.currency,
                formattedTotal,
                inv.status,
                inv.dueDateLabel.orEmpty(),
                inv.notes.orEmpty()
            ).joinToString(",") { escapeCsvCell(it) }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    fun exportSavingsAndRecurringCsv(snapshot: WorkspaceExportSnapshot): String {
        val sb = StringBuilder()
        sb.appendLine("record_type,id,name,category,amount_or_saved_minor,target_minor,currency,schedule_or_status,date_utc,notes")
        snapshot.savingsGoals.forEach { goal ->
            val row = listOf(
                "SAVINGS_GOAL",
                goal.id,
                goal.name,
                goal.category,
                goal.savedMinor.toString(),
                goal.targetMinor.toString(),
                goal.currency,
                goal.status,
                goal.targetDateEpochMs?.let { formatIsoUtc(it) }.orEmpty(),
                goal.description.orEmpty()
            ).joinToString(",") { escapeCsvCell(it) }
            sb.appendLine(row)
        }
        snapshot.savingsContributions.forEach { c ->
            val row = listOf(
                "SAVINGS_CONTRIBUTION",
                c.id,
                c.goalId,
                c.fundingMode,
                c.amountMinor.toString(),
                "",
                c.currency,
                if (c.isInitialContribution) "INITIAL" else "CONTRIBUTION",
                formatIsoUtc(c.dateEpochMs),
                c.note.orEmpty()
            ).joinToString(",") { escapeCsvCell(it) }
            sb.appendLine(row)
        }
        snapshot.recurringPayments.forEach { r ->
            val row = listOf(
                "RECURRING_PAYMENT",
                r.id,
                r.name,
                r.category,
                r.amountMinor.toString(),
                "",
                r.currency,
                "${r.frequency}/${if (r.active) "ACTIVE" else "PAUSED"}",
                formatIsoUtc(r.nextDueEpochMs),
                r.notes.orEmpty()
            ).joinToString(",") { escapeCsvCell(it) }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    fun exportCompleteCsvBundle(snapshot: WorkspaceExportSnapshot): String {
        val sb = StringBuilder()
        sb.appendLine("# FINORA COMPLETE WORKSPACE CSV EXPORT (v2)")
        sb.appendLine("# Workspace: ${escapeCsvCell(snapshot.workspace?.name ?: "No Active Workspace")} (${snapshot.workspace?.type ?: "PERSONAL"})")
        sb.appendLine("# Exported UTC: ${formatIsoUtc(snapshot.exportedAtEpochMs)}")
        sb.appendLine("# Security Note: Passwords, tokens, and PIN vaults are strictly excluded.")
        sb.appendLine()
        sb.appendLine("=== TRANSACTIONS ===")
        sb.append(exportTransactionsCsv(snapshot))
        sb.appendLine()
        sb.appendLine("=== KHATA LEDGER ===")
        sb.append(exportKhataCsv(snapshot))
        sb.appendLine()
        sb.appendLine("=== SAVINGS & RECURRING ===")
        sb.append(exportSavingsAndRecurringCsv(snapshot))
        sb.appendLine()
        sb.appendLine("=== INVOICES ===")
        sb.append(exportInvoicesCsv(snapshot))
        return sb.toString()
    }

    fun exportWorkspaceJson(snapshot: WorkspaceExportSnapshot): String {
        val ws = snapshot.workspace
        val profile = snapshot.userProfile
        val prefs = snapshot.preferences
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"format\": \"finora_workspace_export_v1\",\n")
        sb.append("  \"schemaVersion\": 2,\n")
        sb.append("  \"exportedAtUtc\": ${jsonStr(formatIsoUtc(snapshot.exportedAtEpochMs))},\n")
        sb.append("  \"exportedByUid\": ${jsonStr(snapshot.exportedByUid)},\n")
        sb.append("  \"workspaceRole\": ${jsonStr(snapshot.activeWorkspaceRole)},\n")
        sb.append("  \"privacyDisclosure\": ${jsonStr(snapshot.permissionScopeNotice())},\n")
        sb.append("  \"profile\": {\n")
        sb.append("    \"displayName\": ${jsonStr(profile?.displayName.orEmpty())},\n")
        sb.append("    \"preferredLanguage\": ${jsonStr(profile?.preferredLanguage ?: prefs?.language?.code ?: "en")},\n")
        sb.append("    \"preferredCurrency\": ${jsonStr(profile?.preferredCurrency ?: prefs?.primaryCurrency ?: "INR")},\n")
        sb.append("    \"countryRegion\": ${jsonStr(profile?.countryRegion ?: prefs?.countryCode ?: "IN")}\n")
        sb.append("  },\n")
        sb.append("  \"settings\": {\n")
        sb.append("    \"themeFamily\": ${jsonStr(prefs?.themeFamily?.key ?: "emerald_prestige")},\n")
        sb.append("    \"themeMode\": ${jsonStr(prefs?.themeMode?.key ?: "light")},\n")
        sb.append("    \"dateFormatPattern\": ${jsonStr(prefs?.dateFormatPattern ?: "dd/MM/yyyy")},\n")
        sb.append("    \"hideBalanceOnDashboard\": ${prefs?.hideBalanceOnDashboard ?: false},\n")
        sb.append("    \"hideLockScreenAmounts\": ${prefs?.hideLockScreenAmounts ?: true}\n")
        sb.append("  },\n")
        sb.append("  \"workspace\": {\n")
        sb.append("    \"id\": ${jsonStr(ws?.id.orEmpty())},\n")
        sb.append("    \"name\": ${jsonStr(ws?.name ?: "No Active Workspace")},\n")
        sb.append("    \"type\": ${jsonStr(ws?.type ?: "PERSONAL")},\n")
        sb.append("    \"currency\": ${jsonStr(ws?.currency ?: "INR")}\n")
        sb.append("  },\n")
        sb.append("  \"recordCounts\": {\n")
        sb.append("    \"accounts\": ${snapshot.accounts.size},\n")
        sb.append("    \"transactions\": ${snapshot.transactions.size},\n")
        sb.append("    \"budgets\": ${snapshot.budgets.size},\n")
        sb.append("    \"savingsGoals\": ${snapshot.savingsGoals.size},\n")
        sb.append("    \"savingsContributions\": ${snapshot.savingsContributions.size},\n")
        sb.append("    \"recurringPayments\": ${snapshot.recurringPayments.size},\n")
        sb.append("    \"financialReminders\": ${snapshot.financialReminders.size},\n")
        sb.append("    \"debts\": ${snapshot.debts.size},\n")
        sb.append("    \"contacts\": ${snapshot.contacts.size},\n")
        sb.append("    \"khataEntries\": ${snapshot.khataEntries.size},\n")
        sb.append("    \"invoices\": ${snapshot.invoices.size},\n")
        sb.append("    \"familySplits\": ${snapshot.familySplits.size},\n")
        sb.append("    \"inventory\": ${snapshot.inventory.size}\n")
        sb.append("  },\n")

        sb.append("  \"accounts\": [")
        snapshot.accounts.forEachIndexed { i, acc ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(acc.id)},\"name\":${jsonStr(acc.name)},\"accountType\":${jsonStr(acc.accountType)},\"currency\":${jsonStr(acc.currency)},\"balanceMinor\":${acc.balanceMinor},\"openingBalanceMinor\":${acc.openingBalanceMinor}}")
        }
        sb.append(if (snapshot.accounts.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"transactions\": [")
        snapshot.transactions.forEachIndexed { i, tx ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(tx.id)},\"kind\":${jsonStr(tx.kind)},\"title\":${jsonStr(tx.title)},\"category\":${jsonStr(tx.category)},\"accountId\":${jsonStr(tx.accountId)},\"amountMinor\":${tx.amountMinor},\"currency\":${jsonStr(tx.currency)},\"paymentStatus\":${jsonStr(tx.paymentStatus)},\"dateUtc\":${jsonStr(formatIsoUtc(tx.dateEpochMs))},\"recurring\":${tx.recurring}}")
        }
        sb.append(if (snapshot.transactions.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"budgets\": [")
        snapshot.budgets.forEachIndexed { i, b ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(b.id)},\"category\":${jsonStr(b.category)},\"limitMinor\":${b.limitMinor},\"currency\":${jsonStr(b.currency)},\"period\":${jsonStr(b.period)}}")
        }
        sb.append(if (snapshot.budgets.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"savingsGoals\": [")
        snapshot.savingsGoals.forEachIndexed { i, g ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(g.id)},\"name\":${jsonStr(g.name)},\"category\":${jsonStr(g.category)},\"targetMinor\":${g.targetMinor},\"savedMinor\":${g.savedMinor},\"currency\":${jsonStr(g.currency)},\"status\":${jsonStr(g.status)}}")
        }
        sb.append(if (snapshot.savingsGoals.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"savingsContributions\": [")
        snapshot.savingsContributions.forEachIndexed { i, c ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(c.id)},\"goalId\":${jsonStr(c.goalId)},\"amountMinor\":${c.amountMinor},\"currency\":${jsonStr(c.currency)},\"fundingMode\":${jsonStr(c.fundingMode)},\"dateUtc\":${jsonStr(formatIsoUtc(c.dateEpochMs))}}")
        }
        sb.append(if (snapshot.savingsContributions.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"recurringPayments\": [")
        snapshot.recurringPayments.forEachIndexed { i, r ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(r.id)},\"name\":${jsonStr(r.name)},\"category\":${jsonStr(r.category)},\"amountMinor\":${r.amountMinor},\"currency\":${jsonStr(r.currency)},\"frequency\":${jsonStr(r.frequency)},\"nextDueUtc\":${jsonStr(formatIsoUtc(r.nextDueEpochMs))},\"active\":${r.active}}")
        }
        sb.append(if (snapshot.recurringPayments.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"financialReminders\": [")
        snapshot.financialReminders.forEachIndexed { i, rem ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(rem.id)},\"title\":${jsonStr(rem.title)},\"dueUtc\":${jsonStr(formatIsoUtc(rem.dueEpochMs))},\"completed\":${rem.completed},\"enabled\":${rem.enabled}}")
        }
        sb.append(if (snapshot.financialReminders.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"debts\": [")
        snapshot.debts.forEachIndexed { i, d ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(d.id)},\"title\":${jsonStr(d.title)},\"recordType\":${jsonStr(d.recordType)},\"totalMinor\":${d.totalMinor},\"remainingMinor\":${d.remainingMinor},\"currency\":${jsonStr(d.currency)},\"status\":${jsonStr(d.status)}}")
        }
        sb.append(if (snapshot.debts.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"contacts\": [")
        snapshot.contacts.forEachIndexed { i, c ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(c.id)},\"fullName\":${jsonStr(c.fullName)},\"phoneNumber\":${jsonStr(c.phoneNumber)},\"relationshipType\":${jsonStr(c.relationshipType)}}")
        }
        sb.append(if (snapshot.contacts.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"khataEntries\": [")
        snapshot.khataEntries.forEachIndexed { i, k ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(k.id)},\"contactId\":${jsonStr(k.contactId)},\"direction\":${jsonStr(k.direction)},\"amountMinor\":${k.amountMinor},\"currency\":${jsonStr(k.currency)},\"settled\":${k.settled},\"dateUtc\":${jsonStr(formatIsoUtc(k.dateEpochMs))}}")
        }
        sb.append(if (snapshot.khataEntries.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"invoices\": [")
        snapshot.invoices.forEachIndexed { i, inv ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(inv.id)},\"invoiceNumber\":${jsonStr(inv.invoiceNumber)},\"customerName\":${jsonStr(inv.customerName)},\"subtotalMinor\":${inv.subtotalMinor},\"gstPercent\":${inv.gstPercent},\"gstMinor\":${inv.gstMinor},\"totalMinor\":${inv.totalMinor},\"currency\":${jsonStr(inv.currency)},\"status\":${jsonStr(inv.status)}}")
        }
        sb.append(if (snapshot.invoices.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"familySplits\": [")
        snapshot.familySplits.forEachIndexed { i, spl ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(spl.id)},\"title\":${jsonStr(spl.title)},\"totalMinor\":${spl.totalMinor},\"currency\":${jsonStr(spl.currency)},\"paidByName\":${jsonStr(spl.paidByName)},\"splitMode\":${jsonStr(spl.splitMode)},\"settled\":${spl.settled}}")
        }
        sb.append(if (snapshot.familySplits.isEmpty()) "],\n" else "\n  ],\n")

        sb.append("  \"inventory\": [")
        snapshot.inventory.forEachIndexed { i, item ->
            if (i > 0) sb.append(",")
            sb.append("\n    {\"id\":${jsonStr(item.id)},\"name\":${jsonStr(item.name)},\"sku\":${jsonStr(item.sku.orEmpty())},\"quantity\":${item.quantity},\"unitPriceMinor\":${item.unitPriceMinor},\"currency\":${jsonStr(item.currency)}}")
        }
        sb.append(if (snapshot.inventory.isEmpty()) "]\n" else "\n  ]\n")
        sb.append("}\n")
        return sb.toString()
    }

    private fun jsonStr(value: String): String {
        val escaped = buildString(value.length + 2) {
            append('"')
            value.forEach { ch ->
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) {
                        append("\\u%04x".format(Locale.US, ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
            append('"')
        }
        return escaped
    }
}

/**
 * Safe cache writer and scoped FileProvider URI resolver for CSV, JSON, and PDF exports.
 * Strictly confines all generated files inside `cacheDir/exports/` and strips path separators.
 */
object FinoraExportFileHelper {
    private const val EXPORT_SUBDIR = "exports"

    fun sanitizeFileName(rawName: String, fallbackExt: String): String {
        val cleaned = rawName.trim()
            .replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            .replace("..", "_")
            .trimStart('.', '_')
            .take(80)
            .ifBlank { "finora_export_${System.currentTimeMillis()}.$fallbackExt" }
        return if (cleaned.endsWith(".$fallbackExt", ignoreCase = true)) cleaned else "$cleaned.$fallbackExt"
    }

    fun writeBytesToScopedCache(context: Context, fileName: String, ext: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, EXPORT_SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        // Keep temporary sensitive financial exports tightly bounded (max 5 cached files)
        val existing = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        existing.drop(5).forEach { runCatching { it.delete() } }

        val safeName = sanitizeFileName(fileName, ext)
        val target = File(dir, safeName)
        val canonicalDirPrefix = dir.canonicalPath.trimEnd(File.separatorChar) + File.separator
        require(target.canonicalPath.startsWith(canonicalDirPrefix)) { "Invalid export path" }
        target.writeBytes(bytes)
        return target
    }

    /**
     * Purges all temporary exported CSV/JSON/PDF artifacts from scoped app cache (e.g., on sign-out).
     */
    fun clearExportCache(context: Context): Int {
        val dir = File(context.cacheDir, EXPORT_SUBDIR)
        if (!dir.exists() || !dir.isDirectory) return 0
        var removed = 0
        dir.listFiles()?.forEach { file ->
            if (runCatching { file.delete() }.getOrDefault(false)) {
                removed++
            }
        }
        return removed
    }

    fun fileProviderUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
