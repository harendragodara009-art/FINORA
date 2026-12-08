package com.example.ui.screens.khata

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import com.example.ui.icons.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.ContactPhone
import com.example.ui.icons.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import com.example.ui.icons.History
import com.example.ui.icons.Link
import com.example.ui.icons.NotificationsActive
import com.example.ui.icons.People
import com.example.ui.icons.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import com.example.ui.icons.PieChart
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.icons.Shield
import com.example.ui.icons.Visibility
import com.example.ui.icons.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.contacts.ContactAccessState
import com.example.core.contacts.DeviceContactParser
import com.example.core.contacts.DeviceContactRecord
import com.example.core.contacts.DeviceContactsRepository
import com.example.core.domain.FinoraDomainEngine
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.firebase.ContactImportSource
import com.example.core.firebase.ContactRelationship
import com.example.core.firebase.KhataDirection
import com.example.core.firebase.KhataEntryDoc
import com.example.core.firebase.WorkspaceContactDoc
import com.example.core.firebase.WorkspaceDoc
import com.example.core.localization.CountryRegionCatalog
import com.example.core.model.FinoraRoutes
import com.example.core.money.MoneyAmount
import com.example.core.validation.FinoraFormValidator
import com.example.ui.components.AnimatedFinoraAmount
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaSearchField
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialMetricItem
import com.example.ui.components.EditorialMetricStrip
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.FinoraGradientHeroCard
import com.example.ui.components.FinoraLoadingSkeleton
import com.example.ui.components.NoticeBanner
import com.example.ui.components.RealCategoryBreakdownView
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.components.UnsavedChangesConfirmDialog
import com.example.ui.layout.RegisterUnsavedChangesGuard
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatKhataDate(epochMs: Long): String {
    if (epochMs <= 0L) return "Recorded"
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(epochMs))
}

private fun initialsForName(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts.first().first()}${parts.last().first()}".uppercase()
    }
}

private fun avatarAccentFor(name: String): Color {
    val palette = listOf(
        AurevaPalette.Emerald,
        AurevaPalette.AccentBlue,
        AurevaPalette.AccentOrange,
        AurevaPalette.AccentPurple,
        AurevaPalette.AccentTeal,
        AurevaPalette.AccentRose
    )
    return palette[(name.hashCode() and Int.MAX_VALUE) % palette.size]
}

@Composable
private fun KhataHubTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(AurevaRadii.lg))
            .clickable {
                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                onClick()
            }
            .testTag(testTag),
        color = extended.cardSurface,
        shape = RoundedCornerShape(AurevaRadii.lg),
        border = BorderStroke(1.dp, extended.subtleBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AurevaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(AurevaRadii.md))
                    .background(tint.copy(alpha = if (extended.isDark) 0.22f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = extended.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun KhataOverviewScreen(
    workspace: WorkspaceDoc?,
    contacts: List<WorkspaceContactDoc>,
    entries: List<KhataEntryDoc>,
    canWrite: Boolean,
    onNavigate: (String) -> Unit,
    hideBalance: Boolean = false,
    onToggleHideBalance: ((Boolean) -> Unit)? = null,
    contactsLoading: Boolean = false,
    isAdFreePeriod: Boolean = false,
    onSaveGuidedEntry: ((
        existingContactId: String?,
        personName: String,
        personPhone: String,
        relationship: ContactRelationship,
        importSource: ContactImportSource,
        direction: KhataDirection,
        amountInput: String,
        note: String?,
        dateEpochMs: Long,
        onResult: (createdContactId: String?, error: String?) -> Unit
    ) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val currency = workspace?.currency ?: "INR"

    var selectedPartyTab by remember { mutableStateOf("All") }
    var selectedBalanceFilter by remember { mutableStateOf("All Balances") }
    var searchQuery by remember { mutableStateOf("") }

    val listState = rememberLazyListState()
    val fabExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 80 }
    }

    val balancesByContact = remember(contacts, entries) {
        contacts.associate { contact ->
            val personEntries = entries.filter { it.contactId == contact.id }
            val net = FinoraDomainEngine.computeKhataNetBalance(
                personEntries.map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
            )
            contact.id to net
        }
    }
    val lastActivityByContact = remember(contacts, entries) {
        contacts.associate { contact ->
            val latestEntryMs = entries.asSequence()
                .filter { it.contactId == contact.id }
                .maxOfOrNull { it.dateEpochMs }
            val createdMs = contact.createdAt?.toDate()?.time ?: 0L
            contact.id to (latestEntryMs ?: createdMs)
        }
    }
    val totalReceivable = remember(balancesByContact) {
        balancesByContact.values.filter { it > 0L }.sum()
    }
    val totalPayable = remember(balancesByContact) {
        balancesByContact.values.filter { it < 0L }.sumOf { -it }
    }
    val netPosition = totalReceivable - totalPayable

    val filteredPeople = remember(contacts, balancesByContact, lastActivityByContact, selectedPartyTab, selectedBalanceFilter, searchQuery) {
        val q = searchQuery.trim()
        contacts.filter { person ->
            val rel = person.resolvedRelationship()
            val tabOk = when (selectedPartyTab) {
                "Customers" -> rel == ContactRelationship.CUSTOMER
                "Suppliers" -> rel == ContactRelationship.SUPPLIER
                "Friends & Family" -> rel == ContactRelationship.FRIEND || rel == ContactRelationship.FAMILY || rel == ContactRelationship.OTHER
                else -> true
            }
            val net = balancesByContact[person.id] ?: 0L
            val balanceOk = when (selectedBalanceFilter) {
                "You will receive" -> net > 0L
                "You will pay" -> net < 0L
                "Settled" -> net == 0L
                else -> true
            }
            val searchOk = q.isBlank() ||
                person.fullName.contains(q, ignoreCase = true) ||
                person.phoneNumber.contains(q, ignoreCase = true)
            tabOk && balanceOk && searchOk
        }.sortedWith(
            compareByDescending<WorkspaceContactDoc> { lastActivityByContact[it.id] ?: 0L }
                .thenBy { it.fullName.lowercase() }
        )
    }

    val netPositionText = when {
        entries.isEmpty() -> "No entries yet"
        hideBalance -> "••••••"
        else -> FinoraDomainEngine.formatSignedMinor(netPosition, currency)
    }
    val receiveAmountText = if (hideBalance) "••••" else MoneyAmount(totalReceivable, currency).format()
    val payAmountText = if (hideBalance) "••••" else MoneyAmount(totalPayable, currency).format()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("khata_overview_screen"),
            contentPadding = PaddingValues(
                start = AurevaSpacing.md,
                end = AurevaSpacing.md,
                top = AurevaSpacing.sm,
                bottom = if (canWrite) 96.dp else AurevaSpacing.lg
            ),
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
        ) {
            // 1. Clean Khata Header with quick Insights & Manage Contacts actions
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Digital Khata",
                            style = MaterialTheme.typography.headlineSmall,
                            color = extended.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${workspace?.name ?: "Active Workspace"} • ${contacts.size} ${if (contacts.size == 1) "party" else "parties"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canWrite) {
                            AurevaButton(
                                text = "Add Customer",
                                onClick = {
                                    if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                    onNavigate(FinoraRoutes.KHATA_ADD_CUSTOMER)
                                },
                                variant = AurevaButtonVariant.PRIMARY,
                                size = AurevaButtonSize.SMALL,
                                leadingIcon = Icons.Rounded.PersonAdd,
                                testTag = "khata_header_add_customer_button"
                            )
                        }
                        Surface(
                            onClick = {
                                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                onNavigate(FinoraRoutes.KHATA_REPORTS)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = extended.cardSurface,
                            border = BorderStroke(1.dp, extended.subtleBorder),
                            modifier = Modifier
                                .size(AurevaControlSize.minTouchTarget)
                                .testTag("khata_header_insights_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PieChart,
                                    contentDescription = "Khata Insights & Reports",
                                    tint = extended.brandEmerald,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                onNavigate(FinoraRoutes.KHATA_PEOPLE)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = extended.cardSurface,
                            border = BorderStroke(1.dp, extended.subtleBorder),
                            modifier = Modifier
                                .size(AurevaControlSize.minTouchTarget)
                                .testTag("khata_header_people_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.People,
                                    contentDescription = "Manage Khata Contacts",
                                    tint = extended.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Net Khata Position Hero Card (Receivable / Payable / Net Position)
            item {
                FinoraGradientHeroCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Net Khata Position",
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.heroOnGradient.copy(alpha = 0.86f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(AurevaRadii.pill)
                            ) {
                                Text(
                                    text = when {
                                        entries.isEmpty() -> "Ready"
                                        netPosition > 0L -> "Net Receivable"
                                        netPosition < 0L -> "Net Payable"
                                        else -> "Balanced"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.heroOnGradient,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (onToggleHideBalance != null) {
                                IconButton(
                                    onClick = {
                                        if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                        onToggleHideBalance(!hideBalance)
                                    },
                                    modifier = Modifier
                                        .size(AurevaControlSize.minTouchTarget)
                                        .testTag("khata_toggle_balance_button")
                                ) {
                                    Icon(
                                        imageVector = if (hideBalance) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (hideBalance) "Show Khata balances" else "Hide Khata balances",
                                        tint = extended.heroOnGradient
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    AnimatedFinoraAmount(
                        amountText = netPositionText,
                        style = FinancialTextStyles.heroAmount,
                        color = extended.heroOnGradient,
                        modifier = Modifier.testTag("khata_net_position_text")
                    )
                    Spacer(modifier = Modifier.height(AurevaSpacing.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Surface(
                            onClick = { selectedBalanceFilter = if (selectedBalanceFilter == "You will receive") "All Balances" else "You will receive" },
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(AurevaRadii.md),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("khata_summary_receive_card")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "You Will Receive",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.heroOnGradient.copy(alpha = 0.84f)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = receiveAmountText,
                                    style = FinancialTextStyles.metricAmount,
                                    color = extended.heroOnGradient
                                )
                            }
                        }
                        Surface(
                            onClick = { selectedBalanceFilter = if (selectedBalanceFilter == "You will pay") "All Balances" else "You will pay" },
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(AurevaRadii.md),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("khata_summary_pay_card")
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "You Will Pay",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.heroOnGradient.copy(alpha = 0.84f)
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = payAmountText,
                                    style = FinancialTextStyles.metricAmount,
                                    color = extended.heroOnGradient
                                )
                            }
                        }
                    }
                }
            }

            // 3. Party Tabs (All / Customers / Suppliers / Friends & Family)
            item {
                AurevaFilterChips(
                    options = listOf("All", "Customers", "Suppliers", "Friends & Family"),
                    selectedOption = selectedPartyTab,
                    onSelect = {
                        feedback.trigger(FinoraFeedbackEvent.SELECTION)
                        selectedPartyTab = it
                    }
                )
            }

            // 4. Search & Balance Status Filters directly above people list
            item {
                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                    AurevaSearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Search people by name or phone",
                        testTag = "khata_overview_search"
                    )
                    AurevaFilterChips(
                        options = listOf("All Balances", "You will receive", "You will pay", "Settled"),
                        selectedOption = selectedBalanceFilter,
                        onSelect = {
                            feedback.trigger(FinoraFeedbackEvent.SELECTION)
                            selectedBalanceFilter = it
                        }
                    )
                }
            }

            // 5. Customers & Suppliers List (Prioritized, stable individual keys so no customer hides another)
            if (contactsLoading && contacts.isEmpty()) {
                item(key = "khata_loading_state") {
                    FinoraLoadingSkeleton(
                        lines = 3,
                        modifier = Modifier.testTag("khata_contacts_loading_skeleton")
                    )
                }
            } else if (contacts.isEmpty()) {
                item(key = "khata_empty_state") {
                    EditorialEmptyState(
                        title = "No Khata customers yet",
                        message = "Tap Add Customer to save a customer's name and phone number first, anytime.",
                        primaryActionLabel = if (canWrite) "Add First Customer" else null,
                        onPrimaryAction = if (canWrite) {
                            { onNavigate(FinoraRoutes.KHATA_ADD_CUSTOMER) }
                        } else null,
                        actionTestTag = "khata_empty_add_customer_button"
                    )
                }
            } else if (filteredPeople.isEmpty()) {
                item(key = "khata_filtered_empty_state") {
                    EditorialEmptyState(
                        title = "No matching customers",
                        message = "Try clearing your search or switching the party or balance filter."
                    )
                }
            } else {
                item(key = "khata_customers_header") {
                    EditorialSectionHeader(
                        eyebrow = "CUSTOMERS & PARTIES",
                        title = "${filteredPeople.size} ${if (filteredPeople.size == 1) "Customer" else "Customers"}",
                        actionLabel = "Manage",
                        onAction = { onNavigate(FinoraRoutes.KHATA_PEOPLE) }
                    )
                }
                items(
                    items = filteredPeople,
                    key = { person -> "khata_party_${person.id}" }
                ) { person ->
                    val net = balancesByContact[person.id] ?: 0L
                    val lastMs = lastActivityByContact[person.id] ?: 0L
                    val statusText = when {
                        net > 0L -> "Customer owes you"
                        net < 0L -> "You owe customer"
                        else -> "Settled"
                    }
                    val statusColor = when {
                        net > 0L -> extended.positive
                        net < 0L -> AurevaPalette.AccentOrange
                        else -> extended.textMuted
                    }
                    val statusIcon = when {
                        net > 0L -> Icons.Rounded.ArrowDownward
                        net < 0L -> Icons.Rounded.ArrowUpward
                        else -> Icons.Rounded.CheckCircle
                    }
                    val amountLabel = when {
                        hideBalance -> "••••"
                        net == 0L -> MoneyAmount(0L, currency).format()
                        else -> MoneyAmount(kotlin.math.abs(net), currency).format()
                    }
                    val avatarColor = avatarAccentFor(person.fullName)
                    EditorialLedgerSection(
                        modifier = Modifier
                            .clickable {
                                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                onNavigate(FinoraRoutes.khataPersonLedger(person.id))
                            }
                            .testTag("khata_party_row_${person.id}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AurevaSpacing.md, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(avatarColor.copy(alpha = if (extended.isDark) 0.24f else 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = initialsForName(person.fullName),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = avatarColor
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = person.fullName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = extended.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${person.phoneNumber} • ${person.resolvedRelationship().label}" +
                                                if (lastMs > 0L) " • ${formatKhataDate(lastMs)}" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = amountLabel,
                                        style = FinancialTextStyles.tableAmount,
                                        color = statusColor
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = statusIcon,
                                            contentDescription = null,
                                            tint = statusColor,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = statusText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor
                                        )
                                    }
                                }
                            }
                            if (canWrite) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        onClick = {
                                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                            onNavigate(FinoraRoutes.khataAddEntryFor(person.id))
                                        },
                                        shape = RoundedCornerShape(AurevaRadii.pill),
                                        color = extended.brandEmeraldContainer,
                                        border = BorderStroke(1.dp, extended.brandEmerald.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .height(AurevaControlSize.minTouchTarget)
                                            .testTag("khata_party_quick_add_${person.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Add entry for ${person.fullName}",
                                                tint = extended.brandEmerald,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Add Entry",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = extended.brandEmerald
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                            onNavigate(FinoraRoutes.khataPersonLedger(person.id))
                                        },
                                        shape = RoundedCornerShape(AurevaRadii.pill),
                                        color = extended.elevatedSurface,
                                        border = BorderStroke(1.dp, extended.subtleBorder),
                                        modifier = Modifier
                                            .height(AurevaControlSize.minTouchTarget)
                                            .testTag("khata_party_open_ledger_${person.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.History,
                                                contentDescription = "View ledger for ${person.fullName}",
                                                tint = extended.textSecondary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "Ledger",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = extended.textSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Secondary Khata Statistics & Insights section (strictly below Customers list)
            item(key = "khata_secondary_insights") {
                val givenCount = entries.count { it.direction == "GIVEN" }
                val receivedCount = entries.count { it.direction == "RECEIVED" }
                EditorialSectionHeader(
                    eyebrow = "INSIGHTS & TOOLS",
                    title = "Khata Statistics",
                    actionLabel = "Full Report",
                    onAction = { onNavigate(FinoraRoutes.KHATA_REPORTS) }
                )
                EditorialLedgerSection(
                    modifier = Modifier.testTag("khata_secondary_insights_section")
                ) {
                    EditorialListRow(
                        title = "Total Parties & Activity",
                        subtitle = "${contacts.size} saved • $givenCount given • $receivedCount received",
                        leadingIcon = Icons.Rounded.PieChart,
                        leadingTint = extended.brandEmerald,
                        showChevron = true,
                        onClick = { onNavigate(FinoraRoutes.KHATA_REPORTS) }
                    )
                    EditorialListRow(
                        title = "Payment History & CSV",
                        subtitle = "Date filters & customer statements",
                        leadingIcon = Icons.Rounded.History,
                        leadingTint = AurevaPalette.AccentOrange,
                        showChevron = true,
                        showBottomDivider = false,
                        onClick = { onNavigate(FinoraRoutes.KHATA_HISTORY) }
                    )
                }
            }
        }

        // 7. Floating Add Customer FAB launching dedicated Customer-First Add Customer screen
        if (canWrite) {
            ExtendedFloatingActionButton(
                onClick = {
                    if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                    onNavigate(FinoraRoutes.KHATA_ADD_CUSTOMER)
                },
                expanded = fabExpanded,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.PersonAdd,
                        contentDescription = "Add Customer to Khata"
                    )
                },
                text = {
                    Text(
                        text = "Add Customer",
                        style = MaterialTheme.typography.labelLarge
                    )
                },
                containerColor = extended.brandEmerald,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(AurevaRadii.pill),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = AurevaSpacing.md, bottom = AurevaSpacing.md)
                    .testTag("khata_add_customer_fab")
            )
        }
    }
}

data class PendingPickedContact(
    val id: String,
    val name: String,
    val phone: String,
    val relationship: ContactRelationship = ContactRelationship.OTHER,
    val notes: String = ""
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KhataPeopleScreen(
    workspace: WorkspaceDoc?,
    contacts: List<WorkspaceContactDoc>,
    canWrite: Boolean,
    onAddContact: (String, String, String?, ContactImportSource, ContactRelationship, (String?) -> Unit) -> Unit,
    onUpdateContact: (WorkspaceContactDoc, String, String, String?, ContactRelationship, (String?) -> Unit) -> Unit,
    onDeleteContact: (WorkspaceContactDoc) -> Unit,
    onOpenLedger: (String) -> Unit,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val contactsRepo = remember(context) { DeviceContactsRepository(context) }
    var wasDeniedExplicitly by remember { mutableStateOf(false) }
    var accessState by remember { mutableStateOf(contactsRepo.currentAccessState(false)) }
    var deviceContacts by remember { mutableStateOf<List<DeviceContactRecord>>(emptyList()) }
    var loadingDeviceContacts by remember { mutableStateOf(false) }
    var deviceContactSearch by remember { mutableStateOf("") }
    var showRationaleDialog by remember { mutableStateOf(false) }

    // Existing Khata party linking mode (when linking an existing Khata person to a phone contact)
    var linkingTargetParty by remember { mutableStateOf<WorkspaceContactDoc?>(null) }

    var search by remember { mutableStateOf("") }
    val stagedQueue = remember { mutableStateListOf<PendingPickedContact>() }
    var showFormModal by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<WorkspaceContactDoc?>(null) }
    var draftName by remember { mutableStateOf("") }
    var draftPhone by remember { mutableStateOf("") }
    var draftNotes by remember { mutableStateOf("") }
    var draftRelationship by remember { mutableStateOf(ContactRelationship.FRIEND) }
    var draftSource by remember { mutableStateOf(ContactImportSource.MANUAL) }
    var formError by remember { mutableStateOf<String?>(null) }
    var submittingForm by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<WorkspaceContactDoc?>(null) }

    fun loadPhoneContacts(forceRefresh: Boolean = false) {
        if (!contactsRepo.hasReadContactsPermission()) {
            contactsRepo.clearCacheOnRevocation()
            deviceContacts = emptyList()
            accessState = contactsRepo.currentAccessState(wasDeniedExplicitly)
            return
        }
        loadingDeviceContacts = true
        scope.launch {
            contactsRepo.loadContacts(forceRefresh = forceRefresh).fold(
                onSuccess = { loaded ->
                    deviceContacts = loaded
                    accessState = ContactAccessState.GRANTED
                    loadingDeviceContacts = false
                },
                onFailure = {
                    deviceContacts = emptyList()
                    accessState = contactsRepo.currentAccessState(wasDeniedExplicitly)
                    loadingDeviceContacts = false
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        if (contactsRepo.hasReadContactsPermission()) {
            loadPhoneContacts(forceRefresh = false)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, contactsRepo) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (contactsRepo.hasReadContactsPermission()) {
                    if (accessState != ContactAccessState.GRANTED || deviceContacts.isEmpty()) {
                        wasDeniedExplicitly = false
                        accessState = ContactAccessState.GRANTED
                        loadPhoneContacts(forceRefresh = false)
                    }
                } else {
                    contactsRepo.clearCacheOnRevocation()
                    deviceContacts = emptyList()
                    accessState = contactsRepo.currentAccessState(wasDeniedExplicitly)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readContactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            wasDeniedExplicitly = false
            accessState = ContactAccessState.GRANTED
            loadPhoneContacts(forceRefresh = true)
        } else {
            wasDeniedExplicitly = true
            contactsRepo.clearCacheOnRevocation()
            deviceContacts = emptyList()
            accessState = contactsRepo.currentAccessState(wasDeniedExplicitly = true)
        }
    }

    val launchContactPicker = rememberKhataContactPicker { resolvedName, displayPhone, normalizedPhone, statusHint ->
        editingContact = linkingTargetParty
        draftName = resolvedName.ifBlank { linkingTargetParty?.fullName.orEmpty() }
        val chosenPhone = displayPhone.ifBlank { normalizedPhone }
        draftPhone = chosenPhone.ifBlank { linkingTargetParty?.phoneNumber.orEmpty() }
        draftNotes = linkingTargetParty?.notes.orEmpty()
        draftRelationship = linkingTargetParty?.resolvedRelationship() ?: ContactRelationship.FRIEND
        draftSource = ContactImportSource.CONTACT_PICKER
        formError = if (chosenPhone.isBlank()) statusHint else null
        showFormModal = true
    }

    if (showRationaleDialog) {
        AurevaModalDialog(
            title = "Find People Faster in Khata",
            subtitle = "Private, on-device contact search",
            icon = Icons.Rounded.ContactPhone,
            onDismiss = { showRationaleDialog = false },
            primaryActionLabel = "Allow Contacts",
            onPrimaryAction = {
                showRationaleDialog = false
                readContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
            secondaryActionLabel = "Not Now",
            onSecondaryAction = { showRationaleDialog = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                Text(
                    text = DeviceContactParser.PERMISSION_RATIONALE,
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.textPrimary
                )
                Text(
                    text = "Your full phonebook stays strictly on your device and is never uploaded. Only the individual person you choose to add is saved to your Khata.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textSecondary
                )
            }
        }
    }

    if (pendingDelete != null) {
        val target = pendingDelete!!
        EditorialDestructiveConfirmDialog(
            title = "Remove '${target.fullName}'?",
            message = "This removes this person from '${workspace?.name ?: "this workspace"}'.",
            onConfirm = {
                onDeleteContact(target)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        )
    }

    if (showFormModal) {
        val isEditing = editingContact != null
        val duplicateParty = remember(draftPhone, contacts, editingContact) {
            DeviceContactParser.findDuplicateKhataParty(
                existingParties = contacts,
                candidatePhone = draftPhone,
                ignoreContactId = editingContact?.id
            )
        }

        AurevaModalDialog(
            title = if (isEditing) "Update Khata Person" else "Add Person to Khata",
            subtitle = "Review or edit details before saving",
            icon = Icons.Rounded.ContactPhone,
            onDismiss = {
                showFormModal = false
                linkingTargetParty = null
            },
            primaryActionLabel = if (isEditing) "Save Changes" else "Save Person",
            primaryLoading = submittingForm,
            onPrimaryAction = {
                if (submittingForm) return@AurevaModalDialog
                if (duplicateParty != null) {
                    formError = "'${duplicateParty.fullName}' already uses this phone number in Khata."
                    return@AurevaModalDialog
                }
                submittingForm = true
                if (isEditing) {
                    onUpdateContact(editingContact!!, draftName, draftPhone, draftNotes, draftRelationship) { err ->
                        submittingForm = false
                        if (err == null) {
                            feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            showFormModal = false
                            linkingTargetParty = null
                        } else {
                            formError = err
                        }
                    }
                } else {
                    onAddContact(draftName, draftPhone, draftNotes, draftSource, draftRelationship) { err ->
                        submittingForm = false
                        if (err == null) {
                            feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            showFormModal = false
                            linkingTargetParty = null
                        } else {
                            formError = err
                        }
                    }
                }
            },
            secondaryActionLabel = if (!isEditing) "Add to Queue" else "Cancel",
            onSecondaryAction = {
                if (!isEditing) {
                    val norm = FinoraDomainEngine.normalizePhoneNumber(draftPhone)
                    if (draftName.trim().isEmpty() || !FinoraDomainEngine.isValidPhoneNumber(norm)) {
                        formError = "Enter a valid name and 7–15 digit phone number."
                    } else if (duplicateParty != null) {
                        formError = "'${duplicateParty.fullName}' already uses this phone number in Khata."
                    } else {
                        stagedQueue.add(
                            PendingPickedContact(
                                id = "${System.currentTimeMillis()}_${stagedQueue.size}",
                                name = draftName.trim(),
                                phone = norm,
                                relationship = draftRelationship,
                                notes = draftNotes.trim()
                            )
                        )
                        showFormModal = false
                    }
                } else {
                    showFormModal = false
                    linkingTargetParty = null
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                AurevaTextField(
                    value = draftName,
                    onValueChange = { draftName = it; formError = null },
                    label = "Full Name *",
                    placeholder = "e.g., Ramesh Sharma",
                    testTag = "khata_contact_name_input"
                )
                AurevaTextField(
                    value = draftPhone,
                    onValueChange = { draftPhone = it; formError = null },
                    label = "Phone Number *",
                    placeholder = "+91 98765 43210",
                    errorText = formError ?: duplicateParty?.let { "Already saved in Khata as '${it.fullName}'" },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    testTag = "khata_contact_phone_input"
                )
                Text("Relationship", style = MaterialTheme.typography.labelMedium, color = extended.textSecondary)
                AurevaFilterChips(
                    options = ContactRelationship.entries.map { it.label },
                    selectedOption = draftRelationship.label,
                    onSelect = { label -> draftRelationship = ContactRelationship.entries.first { it.label == label } }
                )
                AurevaTextField(
                    value = draftNotes,
                    onValueChange = { draftNotes = it.take(300) },
                    label = "Notes (Optional)",
                    placeholder = "e.g., Kirana supplier"
                )
            }
        }
    }

    val matchingDeviceContacts = remember(deviceContacts, deviceContactSearch) {
        DeviceContactParser.searchContacts(deviceContacts, deviceContactSearch, limit = 12)
    }

    val filtered = remember(contacts, search) {
        if (search.isBlank()) contacts
        else contacts.filter {
            it.fullName.contains(search, ignoreCase = true) ||
                it.phoneNumber.contains(search, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("khata_people_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "DIGITAL UDHAR KHATA",
                title = "People & Contacts",
                subtitle = "Search phone contacts locally or add people manually",
                onBack = onBack
            )
        }

        // Device Contacts Integration Card (Local-Only READ_CONTACTS + Clean Fallbacks)
        if (canWrite) {
            item {
                if (accessState != ContactAccessState.GRANTED) {
                    EditorialLedgerSection(modifier = Modifier.testTag("khata_contacts_rationale_card")) {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                Icon(Icons.Rounded.ContactPhone, contentDescription = null, tint = extended.brandEmerald)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (accessState == ContactAccessState.DENIED || accessState == ContactAccessState.REVOKED) {
                                            "Contacts Access Disabled"
                                        } else {
                                            "Quick Fill from Phone Contacts"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = DeviceContactParser.PERMISSION_RATIONALE,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                            }
                            Text(
                                text = "Private by design: your full phonebook stays on this phone and is never uploaded.",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.brandEmerald
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                            ) {
                                AurevaButton(
                                    text = "Allow Contacts Access",
                                    onClick = { showRationaleDialog = true },
                                    variant = AurevaButtonVariant.PRIMARY,
                                    size = AurevaButtonSize.SMALL,
                                    leadingIcon = Icons.Rounded.ContactPhone,
                                    testTag = "khata_allow_contacts_button"
                                )
                                AurevaButton(
                                    text = "Pick Single Contact",
                                    onClick = { launchContactPicker() },
                                    variant = AurevaButtonVariant.OUTLINE,
                                    size = AurevaButtonSize.SMALL,
                                    testTag = "khata_import_contacts_button"
                                )
                                AurevaButton(
                                    text = "Add Manually",
                                    onClick = {
                                        editingContact = null
                                        linkingTargetParty = null
                                        draftName = ""
                                        draftPhone = ""
                                        draftNotes = ""
                                        draftRelationship = ContactRelationship.FRIEND
                                        draftSource = ContactImportSource.MANUAL
                                        formError = null
                                        showFormModal = true
                                    },
                                    variant = AurevaButtonVariant.OUTLINE,
                                    size = AurevaButtonSize.SMALL,
                                    leadingIcon = Icons.Rounded.PersonAdd,
                                    testTag = "khata_add_manual_button"
                                )
                                if (accessState == ContactAccessState.DENIED || accessState == ContactAccessState.REVOKED) {
                                    AurevaButton(
                                        text = "Open Settings",
                                        onClick = {
                                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.fromParts("package", context.packageName, null)
                                            }
                                            runCatching { context.startActivity(intent) }
                                        },
                                        variant = AurevaButtonVariant.GHOST,
                                        size = AurevaButtonSize.SMALL
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Permission granted: live local search + multi-number autofill + refresh!
                    EditorialLedgerSection(modifier = Modifier.testTag("khata_device_contacts_panel")) {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (linkingTargetParty != null) {
                                            "Select Contact to Link with ${linkingTargetParty!!.fullName}"
                                        } else {
                                            "Phone Contacts (${deviceContacts.size})"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = extended.textPrimary
                                    )
                                    Text(
                                        text = "Tap any number to auto-fill Name & Phone (searched locally only)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { loadPhoneContacts(forceRefresh = true) },
                                        modifier = Modifier.testTag("khata_refresh_contacts_button")
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh contacts", tint = extended.brandEmerald)
                                    }
                                    AurevaButton(
                                        text = "Manual",
                                        onClick = {
                                            editingContact = null
                                            linkingTargetParty = null
                                            draftName = ""
                                            draftPhone = ""
                                            draftNotes = ""
                                            draftRelationship = ContactRelationship.FRIEND
                                            draftSource = ContactImportSource.MANUAL
                                            formError = null
                                            showFormModal = true
                                        },
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.SMALL,
                                        testTag = "khata_add_manual_button"
                                    )
                                }
                            }

                            if (linkingTargetParty != null) {
                                AurevaButton(
                                    text = "Cancel Linking",
                                    onClick = { linkingTargetParty = null },
                                    variant = AurevaButtonVariant.GHOST,
                                    size = AurevaButtonSize.SMALL
                                )
                            }

                            AurevaSearchField(
                                query = deviceContactSearch,
                                onQueryChange = { deviceContactSearch = it },
                                placeholder = "Search phonebook by name or number",
                                modifier = Modifier.testTag("khata_device_contacts_search_input")
                            )

                            if (loadingDeviceContacts) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = extended.brandEmerald)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Loading device contacts...", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                }
                            } else if (matchingDeviceContacts.isEmpty()) {
                                Text(
                                    text = if (deviceContacts.isEmpty()) "No phone contacts with valid numbers found on this device." else "No matching phone contacts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                    matchingDeviceContacts.forEach { dc ->
                                        Surface(
                                            shape = RoundedCornerShape(AurevaRadii.md),
                                            color = extended.elevatedSurface.copy(alpha = 0.55f),
                                            border = BorderStroke(1.dp, extended.subtleBorder)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(AurevaSpacing.sm),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = dc.displayName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = extended.textPrimary
                                                )
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    dc.phones.forEach { phone ->
                                                        val existing = DeviceContactParser.findDuplicateKhataParty(
                                                            contacts,
                                                            phone.normalizedNumber,
                                                            ignoreContactId = linkingTargetParty?.id
                                                        )
                                                        Surface(
                                                            onClick = {
                                                                feedback.trigger(FinoraFeedbackEvent.TAP)
                                                                if (existing != null && linkingTargetParty == null) {
                                                                    onOpenLedger(existing.id)
                                                                } else {
                                                                    editingContact = linkingTargetParty
                                                                    draftName = dc.displayName
                                                                    draftPhone = phone.rawNumber
                                                                    draftNotes = linkingTargetParty?.notes.orEmpty()
                                                                    draftRelationship = linkingTargetParty?.resolvedRelationship() ?: ContactRelationship.FRIEND
                                                                    draftSource = ContactImportSource.CONTACT_PICKER
                                                                    formError = null
                                                                    showFormModal = true
                                                                }
                                                            },
                                                            shape = RoundedCornerShape(AurevaRadii.pill),
                                                            color = if (existing != null && linkingTargetParty == null) extended.brandEmeraldContainer else extended.cardSurface,
                                                            border = BorderStroke(1.dp, extended.brandEmerald.copy(alpha = 0.45f))
                                                        ) {
                                                            Text(
                                                                text = buildString {
                                                                    append("${phone.label}: ${phone.rawNumber}")
                                                                    if (existing != null && linkingTargetParty == null) append(" • In Khata")
                                                                },
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = extended.brandEmerald,
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Batch review queue
        if (stagedQueue.isNotEmpty()) {
            item {
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                    ) {
                        Text(
                            text = "REVIEW QUEUE (${stagedQueue.size} READY)",
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.brandGoldInk
                        )
                        stagedQueue.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${item.name} • ${item.phone}", style = MaterialTheme.typography.bodySmall, color = extended.textPrimary)
                                IconButton(onClick = { stagedQueue.remove(item) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove staged contact", tint = extended.destructive)
                                }
                            }
                        }
                        AurevaButton(
                            text = "Save All (${stagedQueue.size})",
                            onClick = {
                                val toImport = stagedQueue.toList()
                                stagedQueue.clear()
                                toImport.forEach { staged ->
                                    onAddContact(
                                        staged.name,
                                        staged.phone,
                                        staged.notes,
                                        ContactImportSource.CONTACT_PICKER,
                                        staged.relationship
                                    ) { _ -> }
                                }
                            },
                            size = AurevaButtonSize.SMALL
                        )
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "SAVED IN KHATA", title = "Your Khata People (${contacts.size})")
            AurevaSearchField(query = search, onQueryChange = { search = it }, placeholder = "Search saved Khata people")
        }

        if (filtered.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = if (contacts.isEmpty()) "No people added yet" else "No matching people",
                    message = "Select someone from your phone contacts or add them manually to start their Khata ledger."
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    filtered.forEachIndexed { idx, person ->
                        val linkedDeviceContact = remember(deviceContacts, person) {
                            DeviceContactParser.findMatchingDeviceContact(deviceContacts, person)
                        }
                        Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(person.fullName, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                        if (linkedDeviceContact != null) {
                                            StatusPill(text = "Linked", tone = StatusPillTone.EMERALD)
                                        }
                                    }
                                    Text(
                                        text = "${person.phoneNumber} • ${person.resolvedRelationship().label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                    if (!person.notes.isNullOrBlank()) {
                                        Text(person.notes, style = MaterialTheme.typography.bodySmall, color = extended.textMuted)
                                    }
                                }
                                Row {
                                    AurevaButton(
                                        text = "Ledger",
                                        onClick = { onOpenLedger(person.id) },
                                        variant = AurevaButtonVariant.GHOST,
                                        size = AurevaButtonSize.SMALL
                                    )
                                    if (canWrite) {
                                        if (linkedDeviceContact == null && accessState == ContactAccessState.GRANTED) {
                                            IconButton(onClick = { linkingTargetParty = person }) {
                                                Icon(Icons.Rounded.Link, contentDescription = "Link to phone contact", tint = extended.brandEmerald)
                                            }
                                        }
                                        IconButton(onClick = {
                                            editingContact = person
                                            draftName = person.fullName
                                            draftPhone = person.phoneNumber
                                            draftNotes = person.notes.orEmpty()
                                            draftRelationship = person.resolvedRelationship()
                                            formError = null
                                            showFormModal = true
                                        }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit contact", tint = extended.textSecondary)
                                        }
                                        IconButton(onClick = { pendingDelete = person }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete contact", tint = extended.destructive)
                                        }
                                    }
                                }
                            }
                        }
                        if (idx < filtered.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }
    }
}

@Composable
fun KhataAddEntryScreen(
    contacts: List<WorkspaceContactDoc>,
    preselectedContactId: String? = null,
    initialDirection: KhataDirection? = null,
    lockDirection: Boolean = false,
    currency: String = "INR",
    onSaveEntry: (String, KhataDirection, String, String?, Long, (String?) -> Unit) -> Unit,
    onAddPersonFirst: () -> Unit,
    onBack: () -> Unit,
    onEntrySavedNavigateToLedger: ((String) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    var selectedContact by remember(contacts, preselectedContactId) {
        mutableStateOf(
            contacts.firstOrNull { it.id == preselectedContactId } ?: contacts.firstOrNull()
        )
    }
    var direction by remember(initialDirection, lockDirection) {
        mutableStateOf(
            if (lockDirection) (initialDirection ?: KhataDirection.GIVEN) else initialDirection
        )
    }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var selectedDateLabel by remember { mutableStateOf("Today") }
    var customerError by remember { mutableStateOf<String?>(null) }
    var directionError by remember { mutableStateOf<String?>(null) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val entryDateEpochMs = remember(selectedDateLabel) {
        val now = System.currentTimeMillis()
        when (selectedDateLabel) {
            "Yesterday" -> now - 86_400_000L
            "2 Days Ago" -> now - 2 * 86_400_000L
            else -> now
        }
    }
    val formattedDate = remember(entryDateEpochMs) { formatKhataDate(entryDateEpochMs) }
    val currencySymbol = remember(currency) { CountryRegionCatalog.currencySymbol(currency) }
    val parsedAmountMinor = remember(amount, currency) {
        val scale = CountryRegionCatalog.currencyScale(currency)
        FinoraDomainEngine.parseMajorToMinorUnits(amount.trim(), scale)?.takeIf { it > 0L }
    }

    val gaveAccent = AurevaPalette.AccentOrange
    val receivedAccent = extended.positive

    val hasUnsavedChanges = !submitting && (
        amount.isNotBlank() || note.isNotBlank() || selectedDateLabel != "Today"
    )
    RegisterUnsavedChangesGuard(
        ownerKey = "khata_add_entry_form",
        hasUnsavedChanges = hasUnsavedChanges,
        title = "Discard Khata Entry?",
        message = "You have unsaved details on this Khata transaction. Leaving now will discard them."
    )
    val handleBack: () -> Unit = {
        if (hasUnsavedChanges) showDiscardDialog = true else onBack()
    }
    BackHandler(enabled = hasUnsavedChanges) { showDiscardDialog = true }

    if (showDiscardDialog) {
        UnsavedChangesConfirmDialog(
            title = "Discard Khata Entry?",
            message = "You have unsaved details on this Khata transaction. Leaving now will discard them.",
            onKeepEditing = { showDiscardDialog = false },
            onDiscard = {
                showDiscardDialog = false
                onBack()
            }
        )
    }

    val pageTitle = when {
        lockDirection && direction == KhataDirection.GIVEN -> "You Gave"
        lockDirection && direction == KhataDirection.RECEIVED -> "You Received"
        else -> "New Khata Transaction"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("khata_add_entry_screen"),
        contentPadding = PaddingValues(
            start = AurevaSpacing.md,
            end = AurevaSpacing.md,
            top = AurevaSpacing.sm,
            bottom = AurevaSpacing.xl
        ),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "DIGITAL KHATA",
                title = pageTitle,
                subtitle = "Record money given or received cleanly",
                onBack = handleBack
            )
        }
        if (contacts.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "Add a customer first",
                    message = "Save a customer's Full Name and Mobile Number before recording a Khata transaction.",
                    primaryActionLabel = "Add Customer",
                    onPrimaryAction = onAddPersonFirst
                )
            }
        } else {
            // Top anchor: Selected Customer Name & Phone Number
            item {
                val activePerson = selectedContact
                if (activePerson != null) {
                    val avatarColor = avatarAccentFor(activePerson.fullName)
                    EditorialLedgerSection(
                        modifier = Modifier.testTag("khata_entry_selected_customer_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(avatarColor.copy(alpha = if (extended.isDark) 0.24f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = initialsForName(activePerson.fullName),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = avatarColor
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = activePerson.fullName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = extended.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Phone,
                                        contentDescription = null,
                                        tint = extended.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = activePerson.phoneNumber,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                            }
                            StatusPill(
                                text = activePerson.resolvedRelationship().label,
                                tone = StatusPillTone.EMERALD
                            )
                        }
                    }
                }
                if (preselectedContactId == null && contacts.size > 1) {
                    Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                    AurevaFilterChips(
                        options = contacts.map { "${it.fullName} (${it.phoneNumber.takeLast(4)})" },
                        selectedOption = selectedContact?.let { "${it.fullName} (${it.phoneNumber.takeLast(4)})" } ?: "",
                        onSelect = { label ->
                            feedback.trigger(FinoraFeedbackEvent.SELECTION)
                            selectedContact = contacts.firstOrNull { "${it.fullName} (${it.phoneNumber.takeLast(4)})" == label }
                            customerError = null
                        }
                    )
                }
                if (!customerError.isNullOrBlank()) {
                    Text(
                        text = customerError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.destructive,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .testTag("khata_entry_customer_error")
                    )
                }
            }

            // Clear Two-Option Segmented Control: YOU GAVE vs YOU RECEIVED
            if (!lockDirection) {
                item {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                        modifier = Modifier.testTag("khata_direction_segmented")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            val isGiven = direction == KhataDirection.GIVEN
                            Surface(
                                onClick = {
                                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                    direction = KhataDirection.GIVEN
                                    directionError = null
                                    submitError = null
                                },
                                color = if (isGiven) gaveAccent.copy(alpha = if (extended.isDark) 0.24f else 0.14f) else extended.cardSurface,
                                shape = RoundedCornerShape(AurevaRadii.lg),
                                border = BorderStroke(
                                    width = if (isGiven) 2.dp else 1.dp,
                                    color = when {
                                        isGiven -> gaveAccent
                                        directionError != null -> extended.destructive
                                        else -> extended.subtleBorder
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("khata_entry_dir_given")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isGiven) gaveAccent else gaveAccent.copy(alpha = 0.15f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowUpward,
                                                contentDescription = "You gave money",
                                                tint = if (isGiven) Color.White else gaveAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Text(
                                            text = "YOU GAVE",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (isGiven) gaveAccent else extended.textPrimary
                                        )
                                    }
                                    Text(
                                        text = "Money out",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isGiven) gaveAccent else extended.textSecondary
                                    )
                                }
                            }

                            val isReceived = direction == KhataDirection.RECEIVED
                            Surface(
                                onClick = {
                                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                    direction = KhataDirection.RECEIVED
                                    directionError = null
                                    submitError = null
                                },
                                color = if (isReceived) receivedAccent.copy(alpha = if (extended.isDark) 0.24f else 0.14f) else extended.cardSurface,
                                shape = RoundedCornerShape(AurevaRadii.lg),
                                border = BorderStroke(
                                    width = if (isReceived) 2.dp else 1.dp,
                                    color = when {
                                        isReceived -> receivedAccent
                                        directionError != null -> extended.destructive
                                        else -> extended.subtleBorder
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("khata_entry_dir_received")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isReceived) receivedAccent else receivedAccent.copy(alpha = 0.15f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowDownward,
                                                contentDescription = "You received money",
                                                tint = if (isReceived) Color.White else receivedAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Text(
                                            text = "YOU RECEIVED",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (isReceived) receivedAccent else extended.textPrimary
                                        )
                                    }
                                    Text(
                                        text = "Money in",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isReceived) receivedAccent else extended.textSecondary
                                    )
                                }
                            }
                        }

                        if (!directionError.isNullOrBlank()) {
                            Text(
                                text = directionError.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.destructive,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .testTag("khata_entry_direction_error")
                            )
                        }
                    }
                }
            }

            // Prominent Amount Field
            item {
                AurevaTextField(
                    value = amount,
                    onValueChange = {
                        amount = it
                        amountError = null
                        submitError = null
                    },
                    label = "Amount ($currencySymbol) *",
                    placeholder = "0.00",
                    errorText = amountError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    testTag = "khata_entry_amount_input"
                )
            }

            // Date Selection + Optional Note
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm),
                    modifier = Modifier.testTag("khata_entry_date_section")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = extended.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Date",
                                style = MaterialTheme.typography.titleSmall,
                                color = extended.textPrimary
                            )
                        }
                        Text(
                            text = formattedDate,
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.brandEmerald
                        )
                    }
                    AurevaFilterChips(
                        options = listOf("Today", "Yesterday", "2 Days Ago"),
                        selectedOption = selectedDateLabel,
                        onSelect = {
                            feedback.trigger(FinoraFeedbackEvent.SELECTION)
                            selectedDateLabel = it
                            dateError = null
                        }
                    )
                    if (!dateError.isNullOrBlank()) {
                        Text(
                            text = dateError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.destructive,
                            modifier = Modifier.testTag("khata_entry_date_error")
                        )
                    }
                    AurevaTextField(
                        value = note,
                        onValueChange = { note = it.take(260) },
                        label = "Note (Optional)",
                        placeholder = when (direction) {
                            KhataDirection.GIVEN -> "e.g., Grocery goods on credit or invoice #104"
                            KhataDirection.RECEIVED -> "e.g., Cash or UPI payment received"
                            else -> "Add an optional reference or bill note"
                        },
                        testTag = "khata_entry_note_input"
                    )
                }
            }

            // Compact Confirmation Summary before saving
            item {
                val activePerson = selectedContact
                val dirLabel = when (direction) {
                    KhataDirection.GIVEN -> "You Gave"
                    KhataDirection.RECEIVED -> "You Received"
                    else -> "Not selected"
                }
                val dirColor = when (direction) {
                    KhataDirection.GIVEN -> gaveAccent
                    KhataDirection.RECEIVED -> receivedAccent
                    else -> extended.textMuted
                }
                val formattedSummaryAmount = if (parsedAmountMinor != null) {
                    MoneyAmount(parsedAmountMinor, currency).format()
                } else {
                    "—"
                }
                EditorialLedgerSection(
                    modifier = Modifier.testTag("khata_entry_confirmation_summary")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "CONFIRMATION SUMMARY",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = extended.textSecondary
                        )
                        HorizontalDivider(color = extended.subtleBorder)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Customer", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                            Text(
                                text = activePerson?.fullName ?: "Not selected",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = extended.textPrimary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Direction", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                            Text(
                                text = dirLabel,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = dirColor
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Amount", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                            Text(
                                text = formattedSummaryAmount,
                                style = FinancialTextStyles.tableAmount,
                                color = if (parsedAmountMinor != null) dirColor else extended.textMuted
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Date", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                            Text(
                                text = formattedDate,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = extended.textPrimary
                            )
                        }
                    }
                }
            }

            if (!submitError.isNullOrBlank()) {
                item {
                    NoticeBanner(
                        title = "Unable to save entry",
                        message = submitError.orEmpty(),
                        icon = Icons.Rounded.Shield,
                        tone = StatusPillTone.DESTRUCTIVE
                    )
                }
            }

            // Save Action
            item {
                val actionTitle = when (direction) {
                    KhataDirection.GIVEN -> "Save — YOU GAVE"
                    KhataDirection.RECEIVED -> "Save — YOU RECEIVED"
                    else -> "Save Transaction"
                }
                AurevaButton(
                    text = actionTitle,
                    onClick = {
                        val validation = FinoraFormValidator.validateKhataEntryForm(
                            hasCustomer = selectedContact != null,
                            hasDirection = direction != null,
                            amountInput = amount,
                            currency = currency,
                            dateEpochMs = entryDateEpochMs
                        )
                        customerError = validation.customerError
                        directionError = validation.directionError
                        amountError = validation.amountError
                        dateError = validation.dateError
                        if (!validation.isValid) {
                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                            return@AurevaButton
                        }
                        val person = selectedContact ?: return@AurevaButton
                        val chosenDir = direction ?: return@AurevaButton
                        submitting = true
                        submitError = null
                        onSaveEntry(
                            person.id,
                            chosenDir,
                            amount.trim(),
                            note.trim().ifBlank { null },
                            entryDateEpochMs
                        ) { err ->
                            submitting = false
                            if (err == null) {
                                feedback.trigger(FinoraFeedbackEvent.KHATA_ENTRY)
                                if (onEntrySavedNavigateToLedger != null) {
                                    onEntrySavedNavigateToLedger(person.id)
                                } else {
                                    onBack()
                                }
                            } else {
                                feedback.trigger(FinoraFeedbackEvent.ERROR)
                                submitError = err
                            }
                        }
                    },
                    loading = submitting,
                    size = AurevaButtonSize.LARGE,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "khata_save_entry_button"
                )
            }
        }
    }
}

@Composable
fun KhataPersonLedgerScreen(
    contact: WorkspaceContactDoc?,
    entries: List<KhataEntryDoc>,
    currency: String,
    canWrite: Boolean,
    onAddEntry: () -> Unit,
    onMarkSettled: (KhataEntryDoc, Boolean) -> Unit,
    onDeleteEntry: (KhataEntryDoc) -> Unit,
    onBack: () -> Unit,
    hideBalance: Boolean = false,
    onToggleHideBalance: ((Boolean) -> Unit)? = null,
    onUpdateEntryNote: ((KhataEntryDoc, String?, (String?) -> Unit) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val gaveAccent = AurevaPalette.AccentOrange
    val receivedAccent = extended.positive

    val personEntries = remember(contact, entries) {
        if (contact == null) emptyList()
        else entries.filter { it.contactId == contact.id }.sortedByDescending { it.dateEpochMs }
    }
    val runningMap = remember(personEntries) {
        FinoraDomainEngine.computeKhataRunningBalances(
            personEntries.map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
        )
    }
    val netBalance = remember(personEntries) {
        FinoraDomainEngine.computeKhataNetBalance(
            personEntries.map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
        )
    }
    val totalGivenMinor = remember(personEntries) {
        personEntries.filter { it.resolvedDirection() == KhataDirection.GIVEN }.sumOf { it.amountMinor }
    }
    val totalReceivedMinor = remember(personEntries) {
        personEntries.filter { it.resolvedDirection() == KhataDirection.RECEIVED }.sumOf { it.amountMinor }
    }
    var pendingDeleteEntry by remember { mutableStateOf<KhataEntryDoc?>(null) }
    var editingNoteEntry by remember { mutableStateOf<KhataEntryDoc?>(null) }
    var editNoteDraft by remember { mutableStateOf("") }
    var editNoteError by remember { mutableStateOf<String?>(null) }
    var savingNote by remember { mutableStateOf(false) }

    if (editingNoteEntry != null && onUpdateEntryNote != null) {
        val target = editingNoteEntry!!
        val targetDirText = if (target.resolvedDirection() == KhataDirection.GIVEN) "YOU GAVE" else "YOU RECEIVED"
        AurevaModalDialog(
            title = "Edit Entry Note",
            subtitle = "$targetDirText • ${MoneyAmount(target.amountMinor, target.currency).format()}",
            icon = Icons.Rounded.Edit,
            onDismiss = { if (!savingNote) editingNoteEntry = null },
            primaryActionLabel = "Save Note",
            primaryLoading = savingNote,
            onPrimaryAction = {
                if (savingNote) return@AurevaModalDialog
                savingNote = true
                onUpdateEntryNote(target, editNoteDraft.trim().ifBlank { null }) { err ->
                    savingNote = false
                    if (err == null) {
                        feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                        editingNoteEntry = null
                        editNoteError = null
                    } else {
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                        editNoteError = err
                    }
                }
            },
            secondaryActionLabel = "Cancel",
            onSecondaryAction = { if (!savingNote) editingNoteEntry = null }
        ) {
            AurevaTextField(
                value = editNoteDraft,
                onValueChange = { editNoteDraft = it.take(260); editNoteError = null },
                label = "Note / Reason",
                placeholder = "e.g., UPI reference or due note",
                errorText = editNoteError,
                testTag = "khata_edit_note_input"
            )
        }
    }

    if (pendingDeleteEntry != null) {
        val target = pendingDeleteEntry!!
        val targetDirText = if (target.resolvedDirection() == KhataDirection.GIVEN) "YOU GAVE" else "YOU RECEIVED"
        EditorialDestructiveConfirmDialog(
            title = "Delete Khata Entry?",
            message = "This removes the $targetDirText entry of ${MoneyAmount(target.amountMinor, target.currency).format()} and recalculates the running balance.",
            onConfirm = {
                pendingDeleteEntry = null
                onDeleteEntry(target)
            },
            onDismiss = { pendingDeleteEntry = null }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("khata_person_ledger_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "CUSTOMER LEDGER",
                title = contact?.fullName ?: "Customer Not Found",
                subtitle = contact?.phoneNumber,
                onBack = onBack,
                trailing = if (contact != null && canWrite) {
                    {
                        AurevaButton(
                            text = "Add Entry",
                            onClick = onAddEntry,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "khata_ledger_add_entry_button"
                        )
                    }
                } else null
            )
        }

        if (contact != null) {
            // High-Contrast Outstanding Balance Card with explicit icon + text status
            item {
                val balanceHeadline = when {
                    netBalance > 0L -> "Customer owes you"
                    netBalance < 0L -> "You owe customer"
                    else -> "All settled"
                }
                val balanceSubtext = when {
                    netBalance > 0L -> "You will receive"
                    netBalance < 0L -> "You will pay"
                    else -> "No balance due"
                }
                val balanceIcon = when {
                    netBalance > 0L -> Icons.Rounded.ArrowDownward
                    netBalance < 0L -> Icons.Rounded.ArrowUpward
                    else -> Icons.Rounded.CheckCircle
                }
                FinoraGradientHeroCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(AurevaRadii.pill),
                            modifier = Modifier.testTag("khata_ledger_balance_status_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = balanceIcon,
                                    contentDescription = null,
                                    tint = extended.heroOnGradient,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "$balanceHeadline • $balanceSubtext",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = extended.heroOnGradient
                                )
                            }
                        }
                        if (onToggleHideBalance != null) {
                            IconButton(
                                onClick = {
                                    if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                    onToggleHideBalance(!hideBalance)
                                },
                                modifier = Modifier
                                    .size(AurevaControlSize.minTouchTarget)
                                    .testTag("khata_ledger_toggle_balance_button")
                            ) {
                                Icon(
                                    imageVector = if (hideBalance) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (hideBalance) "Show customer balance" else "Hide customer balance",
                                    tint = extended.heroOnGradient
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (hideBalance) "••••••" else FinoraDomainEngine.formatSignedMinor(netBalance, currency),
                        style = FinancialTextStyles.heroAmount,
                        color = extended.heroOnGradient,
                        modifier = Modifier.testTag("khata_ledger_net_balance")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(AurevaRadii.md),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = "Total You Gave",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.heroOnGradient.copy(alpha = 0.82f)
                                )
                                Text(
                                    text = if (hideBalance) "••••" else MoneyAmount(totalGivenMinor, currency).format(),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = extended.heroOnGradient
                                )
                            }
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(AurevaRadii.md),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Text(
                                    text = "Total You Received",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extended.heroOnGradient.copy(alpha = 0.82f)
                                )
                                Text(
                                    text = if (hideBalance) "••••" else MoneyAmount(totalReceivedMinor, currency).format(),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = extended.heroOnGradient
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${contact.phoneNumber} • ${personEntries.size} ${if (personEntries.size == 1) "transaction" else "transactions"} • ${contact.resolvedRelationship().label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.heroOnGradient.copy(alpha = 0.84f)
                    )
                    if (!contact.notes.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = contact.notes,
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.heroOnGradient.copy(alpha = 0.74f)
                        )
                    }
                }
            }
            if (canWrite) {
                item {
                    AurevaButton(
                        text = "Add Entry for ${contact.fullName}",
                        onClick = {
                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                            onAddEntry()
                        },
                        leadingIcon = Icons.Rounded.Add,
                        size = AurevaButtonSize.LARGE,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "khata_ledger_primary_add_entry_button"
                    )
                }
            }
            if (personEntries.isEmpty()) {
                item {
                    EditorialEmptyState(
                        title = "No transactions yet for ${contact.fullName}",
                        message = "Tap Add Entry to record a YOU GAVE or YOU RECEIVED transaction for this customer.",
                        primaryActionLabel = if (canWrite) "Add Entry" else null,
                        onPrimaryAction = if (canWrite) onAddEntry else null
                    )
                }
            } else {
                item {
                    EditorialSectionHeader(
                        eyebrow = "TRANSACTION HISTORY",
                        title = "${personEntries.size} ${if (personEntries.size == 1) "Entry" else "Entries"}"
                    )
                }
                item {
                    EditorialLedgerSection {
                        personEntries.forEachIndexed { idx, entry ->
                            val dir = entry.resolvedDirection()
                            val isGiven = dir == KhataDirection.GIVEN
                            val badgeText = if (isGiven) "YOU GAVE" else "YOU RECEIVED"
                            val badgeColor = if (isGiven) gaveAccent else receivedAccent
                            val badgeIcon = if (isGiven) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward
                            val running = runningMap[entry.id] ?: 0L
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(AurevaSpacing.md)
                                    .testTag("khata_ledger_entry_row_${entry.id}"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                color = badgeColor.copy(alpha = if (extended.isDark) 0.22f else 0.13f),
                                                shape = RoundedCornerShape(AurevaRadii.pill),
                                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = badgeIcon,
                                                        contentDescription = null,
                                                        tint = badgeColor,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = badgeText,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = badgeColor
                                                    )
                                                }
                                            }
                                            if (entry.settled) {
                                                StatusPill("SETTLED", tone = StatusPillTone.EMERALD)
                                            }
                                        }
                                        Text(
                                            text = formatKhataDate(entry.dateEpochMs),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.textSecondary
                                        )
                                        if (!entry.note.isNullOrBlank()) {
                                            Text(
                                                text = entry.note,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = extended.textPrimary
                                            )
                                        }
                                        Text(
                                            text = if (hideBalance) "Balance after: ••••" else "Balance after: ${FinoraDomainEngine.formatSignedMinor(running, entry.currency)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extended.textMuted
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                                    Text(
                                        text = if (hideBalance) "••••" else MoneyAmount(entry.amountMinor, entry.currency).format(),
                                        style = FinancialTextStyles.tableAmount.copy(fontWeight = FontWeight.Bold),
                                        color = badgeColor
                                    )
                                }
                                if (canWrite) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AurevaButton(
                                            text = if (entry.settled) "Reopen" else "Mark Settled",
                                            onClick = {
                                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                                onMarkSettled(entry, !entry.settled)
                                            },
                                            variant = AurevaButtonVariant.GHOST,
                                            size = AurevaButtonSize.SMALL
                                        )
                                        if (onUpdateEntryNote != null) {
                                            IconButton(
                                                onClick = {
                                                    editingNoteEntry = entry
                                                    editNoteDraft = entry.note.orEmpty()
                                                    editNoteError = null
                                                },
                                                modifier = Modifier
                                                    .size(AurevaControlSize.minTouchTarget)
                                                    .testTag("khata_edit_entry_${entry.id}")
                                            ) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Edit Khata note", tint = extended.textSecondary)
                                            }
                                        }
                                        IconButton(
                                            onClick = { pendingDeleteEntry = entry },
                                            modifier = Modifier
                                                .size(AurevaControlSize.minTouchTarget)
                                                .testTag("khata_delete_entry_${entry.id}")
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Khata entry", tint = extended.destructive)
                                        }
                                    }
                                }
                            }
                            if (idx < personEntries.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KhataFilteredSubscreen(
    title: String,
    subtitle: String,
    contacts: List<WorkspaceContactDoc>,
    entries: List<KhataEntryDoc>,
    currency: String,
    mode: String,
    onLogReminder: ((WorkspaceContactDoc, Long) -> Unit)? = null,
    onPrimaryAction: (() -> Unit)? = null,
    primaryActionLabel: String? = null,
    onOpenLedger: (String) -> Unit,
    onBack: () -> Unit,
    onNavigateRoute: ((String) -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val contactMap = remember(contacts) { contacts.associateBy { it.id } }

    var historyRange by remember(mode) { mutableStateOf("All Time") }
    var historyPersonFilter by remember(mode) { mutableStateOf("All People") }
    var showCsvStatement by remember(mode) { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("khata_subscreen_${mode.lowercase()}"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "DIGITAL UDHAR KHATA",
                title = title,
                subtitle = subtitle,
                onBack = onBack,
                trailing = if (onPrimaryAction != null && !primaryActionLabel.isNullOrBlank()) {
                    {
                        AurevaButton(
                            text = primaryActionLabel,
                            onClick = onPrimaryAction,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "khata_subscreen_primary_cta"
                        )
                    }
                } else null
            )
        }

        when (mode) {
            "REPORTS" -> {
                val givenCount = entries.count { it.direction == "GIVEN" }
                val receivedCount = entries.count { it.direction == "RECEIVED" }
                val settledCount = entries.count { it.settled || it.direction == "SETTLEMENT" }
                val byPerson = contacts.associate { c ->
                    val net = FinoraDomainEngine.computeKhataNetBalance(
                        entries.filter { it.contactId == c.id }
                            .map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
                    )
                    c.fullName to kotlin.math.abs(net)
                }.filterValues { it > 0L }

                item {
                    EditorialSectionHeader(title = "Khata Activity & Counts")
                    Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            KhataHubTile(
                                title = "People",
                                subtitle = "${contacts.size} saved",
                                icon = Icons.Rounded.People,
                                tint = extended.brandEmerald,
                                testTag = "khata_tile_people",
                                onClick = { onNavigateRoute?.invoke(FinoraRoutes.KHATA_PEOPLE) },
                                modifier = Modifier.weight(1f)
                            )
                            KhataHubTile(
                                title = "Money Given",
                                subtitle = "$givenCount entries",
                                icon = Icons.Rounded.ArrowUpward,
                                tint = AurevaPalette.AccentOrange,
                                testTag = "khata_tile_given",
                                onClick = { onNavigateRoute?.invoke(FinoraRoutes.KHATA_GIVEN) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                        ) {
                            KhataHubTile(
                                title = "Money Received",
                                subtitle = "$receivedCount receipts",
                                icon = Icons.Rounded.ArrowDownward,
                                tint = extended.positive,
                                testTag = "khata_tile_received",
                                onClick = { onNavigateRoute?.invoke(FinoraRoutes.KHATA_RECEIVED) },
                                modifier = Modifier.weight(1f)
                            )
                            KhataHubTile(
                                title = "Settlements",
                                subtitle = "$settledCount settled",
                                icon = Icons.Rounded.CheckCircle,
                                tint = AurevaPalette.AccentBlue,
                                testTag = "khata_tile_settlements",
                                onClick = { onNavigateRoute?.invoke(FinoraRoutes.KHATA_SETTLEMENTS) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (onNavigateRoute != null) {
                    item {
                        EditorialLedgerSection {
                            EditorialListRow(
                                title = "History & CSV Statements",
                                subtitle = "Date filters, person-wise log & CSV preview",
                                leadingIcon = Icons.Rounded.History,
                                leadingTint = AurevaPalette.AccentBlue,
                                showChevron = true,
                                testTag = "khata_nav_history",
                                onClick = { onNavigateRoute(FinoraRoutes.KHATA_HISTORY) }
                            )
                            EditorialListRow(
                                title = "Payment Reminders",
                                subtitle = "Log polite due follow-ups to Notification Center",
                                leadingIcon = Icons.Rounded.NotificationsActive,
                                leadingTint = AurevaPalette.AccentRose,
                                showChevron = true,
                                showBottomDivider = false,
                                testTag = "khata_nav_reminders",
                                onClick = { onNavigateRoute(FinoraRoutes.KHATA_REMINDERS) }
                            )
                        }
                    }
                }
                item {
                    RealCategoryBreakdownView(
                        title = "Open Khata Balances by Person",
                        categoryTotalsMinor = byPerson,
                        currencyCode = currency,
                        emptyMessage = "Record Khata entries to generate person-wise receivable & payable reports."
                    )
                }
            }
            "REMINDERS" -> {
                val openReceivables = contacts.mapNotNull { c ->
                    val net = FinoraDomainEngine.computeKhataNetBalance(
                        entries.filter { it.contactId == c.id }
                            .map { FinoraDomainEngine.KhataLedgerEntryInput(it.id, it.direction, it.amountMinor, it.dateEpochMs) }
                    )
                    if (net > 0L) c to net else null
                }
                if (openReceivables.isEmpty()) {
                    item {
                        EditorialEmptyState(
                            title = "No open payment reminders",
                            message = "When someone owes you an open balance, you can log polite follow-up reminders here."
                        )
                    }
                } else {
                    item {
                        EditorialLedgerSection {
                            openReceivables.forEachIndexed { idx, (contact, dueMinor) ->
                                Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(contact.fullName, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                            Text("You will get: ${MoneyAmount(dueMinor, currency).format()}", style = MaterialTheme.typography.bodySmall, color = extended.positive)
                                        }
                                        if (onLogReminder != null) {
                                            AurevaButton(
                                                text = "Log Reminder",
                                                onClick = {
                                                    feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                                                    onLogReminder(contact, dueMinor)
                                                },
                                                variant = AurevaButtonVariant.OUTLINE,
                                                size = AurevaButtonSize.SMALL
                                            )
                                        }
                                    }
                                }
                                if (idx < openReceivables.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                            }
                        }
                    }
                }
            }
            else -> {
                val baseEntries = when (mode) {
                    "GIVEN" -> entries.filter { it.direction == "GIVEN" }
                    "RECEIVED" -> entries.filter { it.direction == "RECEIVED" }
                    "SETTLEMENTS" -> entries.filter { it.settled || it.direction == "SETTLEMENT" }
                    else -> entries
                }.sortedByDescending { it.dateEpochMs }

                val filtered = if (mode == "HISTORY") {
                    val nowMs = System.currentTimeMillis()
                    val cutoff = when (historyRange) {
                        "7 Days" -> nowMs - 7L * 24L * 60L * 60L * 1000L
                        "30 Days" -> nowMs - 30L * 24L * 60L * 60L * 1000L
                        "90 Days" -> nowMs - 90L * 24L * 60L * 60L * 1000L
                        else -> 0L
                    }
                    baseEntries.filter { entry ->
                        val dateOk = cutoff == 0L || entry.dateEpochMs >= cutoff
                        val personName = contactMap[entry.contactId]?.fullName ?: "Khata Contact"
                        val personOk = historyPersonFilter == "All People" || personName == historyPersonFilter
                        dateOk && personOk
                    }
                } else {
                    baseEntries
                }

                val sectionTotalMinor = filtered.sumOf { it.amountMinor }

                item {
                    EditorialMetricStrip(
                        items = listOf(
                            EditorialMetricItem(
                                label = "Total in View",
                                value = MoneyAmount(sectionTotalMinor, currency).format(),
                                valueColor = when (mode) {
                                    "GIVEN" -> AurevaPalette.AccentOrange
                                    "RECEIVED" -> extended.positive
                                    else -> extended.brandEmerald
                                }
                            ),
                            EditorialMetricItem(
                                label = "Records",
                                value = "${filtered.size}",
                                valueColor = extended.textPrimary
                            )
                        )
                    )
                }

                if (mode == "HISTORY") {
                    item {
                        AurevaFilterChips(
                            options = listOf("All Time", "7 Days", "30 Days", "90 Days"),
                            selectedOption = historyRange,
                            onSelect = {
                                feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                historyRange = it
                            }
                        )
                    }
                    if (contacts.isNotEmpty()) {
                        item {
                            AurevaFilterChips(
                                options = listOf("All People") + contacts.map { it.fullName }.distinct(),
                                selectedOption = historyPersonFilter,
                                onSelect = {
                                    feedback.trigger(FinoraFeedbackEvent.SELECTION)
                                    historyPersonFilter = it
                                }
                            )
                        }
                    }
                    if (filtered.isNotEmpty()) {
                        item {
                            AurevaButton(
                                text = if (showCsvStatement) "Hide Statement Preview" else "Generate Statement (CSV)",
                                onClick = { showCsvStatement = !showCsvStatement },
                                variant = AurevaButtonVariant.OUTLINE,
                                size = AurevaButtonSize.SMALL,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (showCsvStatement) {
                            val csvText = buildString {
                                appendLine("Date,Person,Direction,Amount,Currency,Status,Note")
                                filtered.forEach { e ->
                                    val pName = (contactMap[e.contactId]?.fullName ?: "Khata Contact").replace(",", " ")
                                    val cleanNote = e.note.orEmpty().replace(",", " ")
                                    appendLine("${formatKhataDate(e.dateEpochMs)},$pName,${e.resolvedDirection().label},${MoneyAmount(e.amountMinor, e.currency).format()},${e.currency},${if (e.settled) "Settled" else "Open"},$cleanNote")
                                }
                            }
                            item {
                                EditorialLedgerSection {
                                    Column(modifier = Modifier.padding(AurevaSpacing.md)) {
                                        Text("KHATA STATEMENT PREVIEW", style = MaterialTheme.typography.labelSmall, color = extended.brandEmerald)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(csvText, style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        EditorialEmptyState(
                            title = "No entries in $title",
                            message = "Records will appear here once added to your Digital Udhar Khata.",
                            primaryActionLabel = primaryActionLabel,
                            onPrimaryAction = onPrimaryAction
                        )
                    }
                } else {
                    items(
                        items = filtered,
                        key = { entry -> entry.id.ifBlank { "${entry.dateEpochMs}_${entry.contactId}_${entry.amountMinor}" } }
                    ) { entry ->
                        val person = contactMap[entry.contactId]
                        EditorialLedgerSection {
                            EditorialListRow(
                                title = person?.fullName ?: "Khata Contact",
                                subtitle = "${entry.resolvedDirection().label} • ${formatKhataDate(entry.dateEpochMs)}${entry.note?.let { " • $it" } ?: ""}",
                                trailingPrimary = MoneyAmount(entry.amountMinor, entry.currency).format(),
                                trailingSecondary = if (entry.settled) "Settled" else "Open",
                                trailingColor = if (entry.direction == "RECEIVED") extended.positive else extended.textPrimary,
                                showChevron = person != null,
                                showBottomDivider = false,
                                onClick = person?.let { { onOpenLedger(it.id) } }
                            )
                        }
                    }
                }
            }
        }
    }
}
