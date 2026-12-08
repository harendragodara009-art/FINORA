package com.example.ui.layout

import androidx.compose.material.icons.Icons
import com.example.ui.icons.AccountBalance
import com.example.ui.icons.Analytics
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.Book
import com.example.ui.icons.BusinessCenter
import com.example.ui.icons.CloudUpload
import com.example.ui.icons.Dashboard
import com.example.ui.icons.Groups
import androidx.compose.material.icons.outlined.Lock
import com.example.ui.icons.PieChart
import com.example.ui.icons.ReceiptLong
import com.example.ui.icons.Savings
import androidx.compose.material.icons.outlined.Settings
import com.example.ui.icons.SwapHoriz
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.core.model.AppDestination

fun AppDestination.icon(selected: Boolean): ImageVector = when (this) {
    AppDestination.DASHBOARD -> if (selected) Icons.Rounded.Dashboard else Icons.Outlined.Dashboard
    AppDestination.TRANSACTIONS -> if (selected) Icons.Rounded.SwapHoriz else Icons.Outlined.SwapHoriz
    AppDestination.ACCOUNTS -> if (selected) Icons.Rounded.AccountBalance else Icons.Outlined.AccountBalance
    AppDestination.DIGITAL_KHATA -> if (selected) Icons.Rounded.Book else Icons.Outlined.Book
    AppDestination.FAMILY_FINANCE -> if (selected) Icons.Rounded.Groups else Icons.Outlined.Groups
    AppDestination.BUSINESS -> if (selected) Icons.Rounded.BusinessCenter else Icons.Outlined.BusinessCenter
    AppDestination.INVOICES -> if (selected) Icons.Rounded.ReceiptLong else Icons.Outlined.ReceiptLong
    AppDestination.BUDGETS -> if (selected) Icons.Rounded.PieChart else Icons.Outlined.PieChart
    AppDestination.SAVINGS_GOALS -> if (selected) Icons.Rounded.Savings else Icons.Outlined.Savings
    AppDestination.REPORTS -> if (selected) Icons.Rounded.Analytics else Icons.Outlined.Analytics
    AppDestination.AI_ASSISTANT -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
    AppDestination.IMPORT_CENTER -> if (selected) Icons.Rounded.CloudUpload else Icons.Outlined.CloudUpload
    AppDestination.SETTINGS -> if (selected) Icons.Rounded.Settings else Icons.Outlined.Settings
    AppDestination.AUTH_FOUNDATION -> if (selected) Icons.Rounded.Lock else Icons.Outlined.Lock
}
