package com.example.ui.screens.family

import android.content.Intent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.example.ui.icons.AdminPanelSettings
import com.example.ui.icons.ContentCopy
import com.example.ui.icons.DeleteOutline
import com.example.ui.icons.EventNote
import com.example.ui.icons.Groups
import androidx.compose.material.icons.rounded.MailOutline
import com.example.ui.icons.NotificationsActive
import com.example.ui.icons.Savings
import androidx.compose.material.icons.rounded.Share
import com.example.ui.icons.Shield
import com.example.ui.icons.Splitscreen
import com.example.ui.icons.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.backend.CreateWorkspaceInvitationResponse
import com.example.core.domain.FinoraDomainEngine
import com.example.core.domain.FinoraFamilyEngine
import com.example.core.domain.WorkspaceAccessGuard
import com.example.core.firebase.InvitationStatus
import com.example.core.firebase.MembershipStatus
import com.example.core.firebase.WorkspaceDoc
import com.example.core.firebase.WorkspaceInvitationDoc
import com.example.core.firebase.WorkspaceMembershipDoc
import com.example.core.firebase.WorkspaceRole
import com.example.core.localization.CountryRegionCatalog
import com.example.core.localization.LocalAppStrings
import com.example.core.money.MoneyAmount
import com.example.core.preferences.UserUiPreferences
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.AurevaFilterChips
import com.example.ui.components.AurevaModalDialog
import com.example.ui.components.AurevaTextField
import com.example.ui.components.EditorialDestructiveConfirmDialog
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.EditorialListRow
import com.example.ui.components.EditorialPageHeader
import com.example.ui.components.EditorialSectionHeader
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors

private fun memberInitials(displayName: String): String {
    val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "FM"
    }
}

private fun roleTone(role: WorkspaceRole): StatusPillTone = when (role) {
    WorkspaceRole.OWNER -> StatusPillTone.EMERALD
    WorkspaceRole.ADMIN -> StatusPillTone.GOLD
    WorkspaceRole.MEMBER -> StatusPillTone.NEUTRAL
    WorkspaceRole.VIEWER -> StatusPillTone.NEUTRAL
}

private fun roleDescription(role: WorkspaceRole): String = when (role) {
    WorkspaceRole.OWNER -> "Full control: manage settings, invite/remove anyone, change roles & write records."
    WorkspaceRole.ADMIN -> "Manage budgets/ledgers, invite MEMBER/VIEWER & revoke MEMBER/VIEWER access."
    WorkspaceRole.MEMBER -> "Create and edit family transactions, shared splits, budgets, and goals."
    WorkspaceRole.VIEWER -> "Read-only access to family dashboard, budgets, and shared records."
}

@Composable
fun FamilyMembersAndRolesScreen(
    showRolesMatrix: Boolean,
    activeWorkspace: WorkspaceDoc?,
    memberships: List<WorkspaceMembershipDoc>,
    currentUserId: String = "",
    currentUserDisplayName: String? = null,
    actorRole: WorkspaceRole = WorkspaceRole.VIEWER,
    prefs: UserUiPreferences = UserUiPreferences(),
    onOpenInvitations: (() -> Unit)? = null,
    onChangeRole: ((WorkspaceMembershipDoc, WorkspaceRole, (String?) -> Unit) -> Unit)? = null,
    onRemoveMember: ((WorkspaceMembershipDoc, (String?) -> Unit) -> Unit)? = null,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val strings = LocalAppStrings.current
    val wsMembers = remember(memberships, activeWorkspace?.id) {
        memberships.filter { it.workspaceId == activeWorkspace?.id }
    }
    var statusFilter by remember { mutableStateOf("Active") }
    val displayedMembers = remember(wsMembers, statusFilter) {
        if (statusFilter == "All") wsMembers
        else wsMembers.filter { it.resolvedStatus() == MembershipStatus.ACTIVE }
    }

    var selectedMember by remember { mutableStateOf<WorkspaceMembershipDoc?>(null) }
    var targetNewRole by remember { mutableStateOf(WorkspaceRole.MEMBER) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var actionSubmitting by remember { mutableStateOf(false) }
    var confirmRemoveMember by remember { mutableStateOf<WorkspaceMembershipDoc?>(null) }

    if (confirmRemoveMember != null && onRemoveMember != null) {
        val target = confirmRemoveMember!!
        val label = FinoraFamilyEngine.resolveMemberDisplayName(
            target.userId,
            wsMembers,
            currentUserId,
            currentUserDisplayName
        )
        EditorialDestructiveConfirmDialog(
            title = "Remove Family Member?",
            message = "Removes $label's access to '${activeWorkspace?.name ?: "this workspace"}'. Existing ledger history stays attributed.",
            confirmLabel = "Remove Member",
            onConfirm = {
                confirmRemoveMember = null
                onRemoveMember(target) { err ->
                    if (err == null) selectedMember = null else actionError = err
                }
            },
            onDismiss = { confirmRemoveMember = null }
        )
    }

    if (selectedMember != null) {
        val mem = selectedMember!!
        val isSelf = mem.userId == currentUserId
        val label = FinoraFamilyEngine.resolveMemberDisplayName(
            mem.userId,
            wsMembers,
            currentUserId,
            currentUserDisplayName
        )
        val canChangeRole = onChangeRole != null && WorkspaceAccessGuard.canChangeMemberRole(
            actorRole = actorRole,
            targetCurrentRole = mem.resolvedRole(),
            targetNewRole = targetNewRole,
            isSelf = isSelf
        )
        val ownerCanManageTargetRole = actorRole == WorkspaceRole.OWNER && !isSelf && mem.resolvedRole() != WorkspaceRole.OWNER
        val canRemove = onRemoveMember != null && WorkspaceAccessGuard.canRemoveMember(
            actorRole = actorRole,
            targetRole = mem.resolvedRole(),
            isSelf = isSelf
        )
        val joinedMs = mem.joinedEpochMs ?: (mem.createdAt?.toDate()?.time ?: 0L)
        val joinedLabel = if (joinedMs > 0L) {
            FinoraDomainEngine.formatDateWithPattern(joinedMs, prefs.dateFormatPattern, prefs.resolvedTimeZoneId())
        } else {
            "Synced"
        }

        AurevaModalDialog(
            title = label,
            subtitle = "${mem.resolvedRole().name} • ${mem.resolvedStatus().wireValue}",
            icon = Icons.Rounded.AdminPanelSettings,
            onDismiss = { selectedMember = null; actionError = null },
            primaryActionLabel = if (ownerCanManageTargetRole && targetNewRole != mem.resolvedRole()) "Save Role" else "Done",
            primaryLoading = actionSubmitting,
            onPrimaryAction = {
                if (ownerCanManageTargetRole && targetNewRole != mem.resolvedRole() && canChangeRole && onChangeRole != null) {
                    actionSubmitting = true
                    onChangeRole(mem, targetNewRole) { err ->
                        actionSubmitting = false
                        if (err == null) {
                            selectedMember = null
                            actionError = null
                        } else {
                            actionError = err
                        }
                    }
                } else {
                    selectedMember = null
                    actionError = null
                }
            },
            secondaryActionLabel = if (canRemove) "Remove" else null,
            onSecondaryAction = if (canRemove) ({ confirmRemoveMember = mem }) else null
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)) {
                if (!mem.memberEmailMasked.isNullOrBlank()) {
                    Text("Account: ${mem.memberEmailMasked}", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                }
                Text("Joined: $joinedLabel", style = MaterialTheme.typography.bodySmall, color = extended.textSecondary)
                Text(roleDescription(mem.resolvedRole()), style = MaterialTheme.typography.bodySmall, color = extended.textMuted)
                if (ownerCanManageTargetRole) {
                    HorizontalDivider(color = extended.subtleBorder)
                    Text("Change Role (Owner only)", style = MaterialTheme.typography.labelMedium, color = extended.textPrimary)
                    AurevaFilterChips(
                        options = listOf("ADMIN", "MEMBER", "VIEWER"),
                        selectedOption = targetNewRole.name,
                        onSelect = { chosen ->
                            targetNewRole = WorkspaceRole.entries.firstOrNull { it.name == chosen } ?: WorkspaceRole.MEMBER
                            actionError = null
                        }
                    )
                }
                if (!actionError.isNullOrBlank()) {
                    NoticeBanner(
                        title = "Action Blocked",
                        message = actionError!!,
                        icon = Icons.Rounded.Shield,
                        tone = StatusPillTone.GOLD
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("family_members_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = strings["family.eyebrow"],
                title = if (showRolesMatrix) strings["family.roles_title"] else strings["family.members_title"],
                subtitle = activeWorkspace?.name,
                onBack = onBack,
                trailing = if (onOpenInvitations != null && WorkspaceAccessGuard.canInviteRole(actorRole, WorkspaceRole.MEMBER)) {
                    {
                        AurevaButton(
                            text = strings["family.invite_cta"],
                            onClick = onOpenInvitations,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = Icons.Rounded.Add,
                            testTag = "family_members_invite_button"
                        )
                    }
                } else null
            )
        }

        if (wsMembers.any { it.resolvedStatus() != MembershipStatus.ACTIVE }) {
            item {
                AurevaFilterChips(
                    options = listOf("Active", "All"),
                    selectedOption = statusFilter,
                    onSelect = { statusFilter = it }
                )
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "ACTIVE MEMBERSHIPS", title = "Authorized Members (${displayedMembers.size})")
            if (displayedMembers.isEmpty()) {
                EditorialEmptyState(
                    title = "No memberships loaded",
                    message = "Authorized household members sync here from Cloud Firestore."
                )
            } else {
                EditorialLedgerSection {
                    displayedMembers.forEachIndexed { idx, m ->
                        val displayName = FinoraFamilyEngine.resolveMemberDisplayName(
                            m.userId,
                            wsMembers,
                            currentUserId,
                            currentUserDisplayName
                        )
                        val titleLabel = if (m.userId == currentUserId) "$displayName (You)" else displayName
                        val joinedMs = m.joinedEpochMs ?: (m.createdAt?.toDate()?.time ?: 0L)
                        val joinedText = if (joinedMs > 0L) {
                            FinoraDomainEngine.formatDateWithPattern(joinedMs, prefs.dateFormatPattern, prefs.resolvedTimeZoneId())
                        } else {
                            "Active"
                        }
                        Surface(
                            onClick = {
                                targetNewRole = if (m.resolvedRole() == WorkspaceRole.OWNER) WorkspaceRole.ADMIN else m.resolvedRole()
                                actionError = null
                                selectedMember = m
                            },
                            color = extended.cardSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("family_member_row_${m.userId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(AurevaSpacing.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = extended.brandEmeraldContainer,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = memberInitials(displayName),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = extended.brandEmerald
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(titleLabel, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                    Text(
                                        text = listOfNotNull(m.memberEmailMasked, "Joined $joinedText").joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textSecondary
                                    )
                                }
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    StatusPill(m.resolvedRole().name, tone = roleTone(m.resolvedRole()))
                                    if (m.resolvedStatus() != MembershipStatus.ACTIVE) {
                                        StatusPill(m.resolvedStatus().wireValue, tone = StatusPillTone.NEUTRAL)
                                    }
                                }
                            }
                        }
                        if (idx < displayedMembers.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "FIRESTORE RBAC", title = "Role Capabilities Matrix")
            EditorialLedgerSection {
                WorkspaceRole.entries.forEachIndexed { idx, role ->
                    EditorialListRow(
                        title = role.name,
                        subtitle = roleDescription(role),
                        showBottomDivider = idx < WorkspaceRole.entries.lastIndex
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FamilyInvitationsScreen(
    activeWorkspace: WorkspaceDoc?,
    canManageInvitations: Boolean = false,
    canInviteAdmin: Boolean = false,
    invitations: List<WorkspaceInvitationDoc> = emptyList(),
    prefs: UserUiPreferences = UserUiPreferences(),
    onCreateInvitation: ((targetEmail: String, role: String, onResult: (CreateWorkspaceInvitationResponse?, String?) -> Unit) -> Unit)? = null,
    onAcceptInvitation: ((invitationId: String, inviteCode: String, onResult: (String, Boolean) -> Unit) -> Unit)? = null,
    onRevokeInvitation: ((invitationId: String, onResult: (String, Boolean) -> Unit) -> Unit)? = null,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    val strings = LocalAppStrings.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var targetEmail by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf("MEMBER") }
    var createStatusMsg by remember { mutableStateOf<String?>(null) }
    var createIsError by remember { mutableStateOf(false) }
    var createdInvite by remember { mutableStateOf<CreateWorkspaceInvitationResponse?>(null) }

    var selectedStatusTab by remember { mutableStateOf("PENDING") }
    var acceptInviteId by remember { mutableStateOf("") }
    var acceptInviteCode by remember { mutableStateOf("") }
    var acceptStatusMsg by remember { mutableStateOf<String?>(null) }
    var acceptIsError by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }

    val filteredInvitations = remember(invitations, selectedStatusTab) {
        val targetStatus = InvitationStatus.fromWire(selectedStatusTab)
        invitations.filter { it.resolvedStatus() == targetStatus }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("family_invitations_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = strings["family.eyebrow"],
                title = strings["family.invitations_title"],
                subtitle = activeWorkspace?.name,
                onBack = onBack
            )
        }
        item {
            NoticeBanner(
                title = "Server-Verified Invitations (DELIVERY_PROVIDER_NOT_CONFIGURED)",
                message = "FINORA creates and verifies single-use invitations via Cloud Functions v2. Email/push auto-delivery requires configuring an SMTP/mail provider in Firebase; share the Invitation ID & Code manually meanwhile.",
                icon = Icons.Rounded.MailOutline,
                tone = StatusPillTone.GOLD
            )
        }
        if (canManageInvitations && onCreateInvitation != null && activeWorkspace != null) {
            item {
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Text("Invite Household Member", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                        AurevaTextField(
                            value = targetEmail,
                            onValueChange = { targetEmail = it; createStatusMsg = null },
                            label = "Invitee Email *",
                            placeholder = "family.member@example.com",
                            testTag = "family_invite_email_input"
                        )
                        val roleOptions = if (canInviteAdmin) listOf("ADMIN", "MEMBER", "VIEWER") else listOf("MEMBER", "VIEWER")
                        AurevaFilterChips(
                            options = roleOptions,
                            selectedOption = if (selectedRole in roleOptions) selectedRole else "MEMBER",
                            onSelect = { selectedRole = it }
                        )
                        val chosenRoleEnum = WorkspaceRole.entries.firstOrNull { it.name == selectedRole } ?: WorkspaceRole.MEMBER
                        Text(
                            text = "Permission Preview: ${roleDescription(chosenRoleEnum)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary
                        )
                        AurevaButton(
                            text = "Generate Server Invitation",
                            onClick = {
                                onCreateInvitation(targetEmail, selectedRole) { res, err ->
                                    if (res != null) {
                                        createdInvite = res
                                        createStatusMsg = "Invitation ${res.invitationId} created (${res.deliveryStatus})."
                                        createIsError = false
                                        targetEmail = ""
                                    } else {
                                        createStatusMsg = err ?: "Invitation could not be created."
                                        createIsError = true
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "family_create_invitation_button"
                        )
                        if (!createStatusMsg.isNullOrBlank()) {
                            NoticeBanner(
                                title = if (createIsError) "Invitation Response" else "Invitation Ready to Share",
                                message = createStatusMsg!!,
                                icon = Icons.Rounded.MailOutline,
                                tone = if (createIsError) StatusPillTone.GOLD else StatusPillTone.EMERALD
                            )
                        }
                        createdInvite?.let { inv ->
                            val shareText = "Join '${activeWorkspace.name}' on FINORA as ${inv.role}.\nInvitation ID: ${inv.invitationId}\nOne-time Code: ${inv.inviteCode}"
                            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                                Text(
                                    "Invitation ID: ${inv.invitationId}\nOne-time Code: ${inv.inviteCode} (${inv.role})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                                ) {
                                    AurevaButton(
                                        text = "Copy Code",
                                        onClick = {
                                            clipboard.setText(AnnotatedString(shareText))
                                            copiedNotice = "Invitation details copied."
                                        },
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.SMALL,
                                        leadingIcon = Icons.Rounded.ContentCopy
                                    )
                                    AurevaButton(
                                        text = "Share",
                                        onClick = {
                                            runCatching {
                                                val send = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                                }
                                                context.startActivity(Intent.createChooser(send, "Share FINORA Invitation"))
                                            }
                                        },
                                        variant = AurevaButtonVariant.OUTLINE,
                                        size = AurevaButtonSize.SMALL,
                                        leadingIcon = Icons.Rounded.Share
                                    )
                                }
                                copiedNotice?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = extended.positive)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            EditorialSectionHeader(eyebrow = "INVITATION HISTORY", title = "Workspace Invitations (${invitations.size})")
            AurevaFilterChips(
                options = listOf("PENDING", "ACCEPTED", "EXPIRED", "REVOKED"),
                selectedOption = selectedStatusTab,
                onSelect = { selectedStatusTab = it }
            )
        }

        if (filteredInvitations.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No $selectedStatusTab invitations",
                    message = "Invitations in status $selectedStatusTab appear here once created."
                )
            }
        } else {
            item {
                EditorialLedgerSection {
                    filteredInvitations.forEachIndexed { idx, inv ->
                        val status = inv.resolvedStatus()
                        val createdMs = inv.createdAt?.toDate()?.time ?: 0L
                        val dateText = if (createdMs > 0L) {
                            FinoraDomainEngine.formatDateWithPattern(createdMs, prefs.dateFormatPattern, prefs.resolvedTimeZoneId())
                        } else {
                            ""
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AurevaSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inv.targetEmailMasked.ifBlank { "Invited member" }, style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                                Text(
                                    text = listOfNotNull("Role: ${inv.role}", dateText.takeIf { it.isNotBlank() }).joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
                            ) {
                                StatusPill(
                                    text = status.name,
                                    tone = when (status) {
                                        InvitationStatus.ACCEPTED -> StatusPillTone.EMERALD
                                        InvitationStatus.PENDING -> StatusPillTone.GOLD
                                        InvitationStatus.EXPIRED, InvitationStatus.REVOKED -> StatusPillTone.NEUTRAL
                                    }
                                )
                                if (status == InvitationStatus.PENDING && canManageInvitations && onRevokeInvitation != null) {
                                    IconButton(
                                        onClick = { onRevokeInvitation(inv.id) { _, _ -> } },
                                        modifier = Modifier.testTag("revoke_invitation_${inv.id}")
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Revoke invitation", tint = extended.destructive)
                                    }
                                }
                            }
                        }
                        if (idx < filteredInvitations.lastIndex) HorizontalDivider(color = extended.subtleBorder)
                    }
                }
            }
        }

        if (onAcceptInvitation != null) {
            item {
                EditorialLedgerSection {
                    Column(
                        modifier = Modifier.padding(AurevaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        Text("Accept a Family Invitation", style = MaterialTheme.typography.titleSmall, color = extended.textPrimary)
                        NoticeBanner(
                            title = "Privacy & Role Guarantee",
                            message = "Accepting only grants access to the invited shared workspace. Your Personal and Business workspaces remain completely private and separate.",
                            icon = Icons.Rounded.Shield,
                            tone = StatusPillTone.EMERALD
                        )
                        AurevaTextField(
                            value = acceptInviteId,
                            onValueChange = { acceptInviteId = it; acceptStatusMsg = null },
                            label = "Invitation ID *",
                            placeholder = "inv_...",
                            testTag = "family_accept_id_input"
                        )
                        AurevaTextField(
                            value = acceptInviteCode,
                            onValueChange = { acceptInviteCode = it; acceptStatusMsg = null },
                            label = "One-Time Invite Code *",
                            placeholder = "FIN-...",
                            testTag = "family_accept_code_input"
                        )
                        AurevaButton(
                            text = "Verify & Accept Invitation",
                            onClick = {
                                onAcceptInvitation(acceptInviteId, acceptInviteCode) { msg, isErr ->
                                    acceptStatusMsg = msg
                                    acceptIsError = isErr
                                    if (!isErr) {
                                        acceptInviteId = ""
                                        acceptInviteCode = ""
                                    }
                                }
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "family_accept_invitation_button"
                        )
                        if (!acceptStatusMsg.isNullOrBlank()) {
                            NoticeBanner(
                                title = if (acceptIsError) "Acceptance Rejected" else "Workspace Joined",
                                message = acceptStatusMsg!!,
                                icon = Icons.Rounded.MailOutline,
                                tone = if (acceptIsError) StatusPillTone.GOLD else StatusPillTone.EMERALD
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FamilyActivityScreen(
    workspaceName: String,
    items: List<FinoraFamilyEngine.FamilyActivityItem>,
    prefs: UserUiPreferences,
    onBack: () -> Unit
) {
    val extended = LocalAurevaColors.current
    var filterKind by remember { mutableStateOf("All") }
    val filtered = remember(items, filterKind) {
        when (filterKind) {
            "Transactions" -> items.filter { it.kind == FinoraFamilyEngine.FamilyActivityKind.TRANSACTION }
            "Splits" -> items.filter { it.kind == FinoraFamilyEngine.FamilyActivityKind.SHARED_SPLIT }
            "Goals" -> items.filter { it.kind == FinoraFamilyEngine.FamilyActivityKind.SAVINGS_CONTRIBUTION }
            "Bills" -> items.filter { it.kind == FinoraFamilyEngine.FamilyActivityKind.UPCOMING_BILL }
            "Alerts" -> items.filter { it.kind == FinoraFamilyEngine.FamilyActivityKind.BUDGET_ALERT }
            else -> items
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("family_activity_screen"),
        contentPadding = PaddingValues(AurevaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        item {
            EditorialPageHeader(
                eyebrow = "FAMILY ACTIVITY FEED",
                title = "Household Activity",
                subtitle = workspaceName,
                onBack = onBack
            )
        }
        item {
            AurevaFilterChips(
                options = listOf("All", "Transactions", "Splits", "Goals", "Bills", "Alerts"),
                selectedOption = filterKind,
                onSelect = { filterKind = it }
            )
        }
        if (filtered.isEmpty()) {
            item {
                EditorialEmptyState(
                    title = "No family activity yet",
                    message = "Shared expenses, goal contributions, upcoming bills, and budget alerts appear here chronologically."
                )
            }
        } else {
            items(filtered, key = { it.id }) { event ->
                val dateLabel = if (event.timestampEpochMs > 0L) {
                    FinoraDomainEngine.formatDateWithPattern(
                        event.timestampEpochMs,
                        prefs.dateFormatPattern,
                        prefs.resolvedTimeZoneId()
                    )
                } else ""
                val amtLabel = event.amountMinor?.let { minor ->
                    if (prefs.hideBalanceOnDashboard) {
                        FinoraFamilyEngine.privacySafeAmountText(minor, event.currency, true)
                    } else {
                        MoneyAmount(minor, event.currency).formatWithConfig(
                            grouping = prefs.digitGrouping,
                            placement = prefs.currencyPlacement,
                            precisionOverride = CountryRegionCatalog.currencyScale(event.currency)
                        )
                    }
                }
                val icon = when (event.kind) {
                    FinoraFamilyEngine.FamilyActivityKind.TRANSACTION -> Icons.Rounded.SwapHoriz
                    FinoraFamilyEngine.FamilyActivityKind.SHARED_SPLIT -> Icons.Rounded.Splitscreen
                    FinoraFamilyEngine.FamilyActivityKind.SAVINGS_CONTRIBUTION -> Icons.Rounded.Savings
                    FinoraFamilyEngine.FamilyActivityKind.UPCOMING_BILL -> Icons.Rounded.EventNote
                    FinoraFamilyEngine.FamilyActivityKind.BUDGET_ALERT -> Icons.Rounded.NotificationsActive
                }
                EditorialLedgerSection {
                    EditorialListRow(
                        title = event.title,
                        subtitle = listOfNotNull(event.actorLabel, event.subtitle, dateLabel.takeIf { it.isNotBlank() }).joinToString(" • "),
                        trailingPrimary = amtLabel,
                        trailingSecondary = event.kind.label,
                        leadingIcon = icon,
                        showBottomDivider = false
                    )
                }
            }
        }
    }
}
