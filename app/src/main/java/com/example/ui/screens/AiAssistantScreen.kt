package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import com.example.ui.icons.Insights
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.icons.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.config.FinoraFeatureFlags
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.model.WorkspaceType
import com.example.core.services.AiChatMessage
import com.example.core.services.AiResponseState
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.EditorialEmptyState
import com.example.ui.components.EditorialLedgerSection
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

private data class AiQuickPrompt(
    val tag: String,
    val label: String,
    val prompt: String
)

enum class AiAssistantTab {
    CHAT,
    INSIGHTS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantScreen(
    activeWorkspaceName: String,
    activeWorkspace: WorkspaceType,
    messages: List<AiChatMessage>,
    aiState: AiResponseState,
    isLiveBackendConnected: Boolean = true,
    onAskPrompt: (String) -> Unit,
    onClearChat: () -> Unit,
    onBack: (() -> Unit)? = null,
    isFeatureLive: Boolean = FinoraFeatureFlags.AI_ASSISTANT_LIVE,
    realInsights: List<FinoraAnalyticsEngine.FinancialInsightItem> = emptyList(),
    hasFinancialData: Boolean = false,
    onNavigateToAddAccount: (() -> Unit)? = null,
    onNavigateToAddExpense: (() -> Unit)? = null,
    initialTab: AiAssistantTab = AiAssistantTab.CHAT
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val feedback = LocalFinoraFeedback.current
    var activeTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    var promptText by rememberSaveable { mutableStateOf("") }
    var lastSubmittedPrompt by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isBusy = aiState is AiResponseState.Loading || aiState is AiResponseState.Streaming
    val isImeVisible = WindowInsets.isImeVisible

    val quickPrompts = remember(activeWorkspace) {
        when (activeWorkspace) {
            WorkspaceType.BUSINESS -> listOf(
                AiQuickPrompt("spending", "Monthly Cashflow", "Summarize my business income, expenses, and net cashflow for this month."),
                AiQuickPrompt("invoices", "Invoices & GST", "Review my paid vs pending invoices and total GST summary."),
                AiQuickPrompt("khata", "Khata Balances", "Who owes me the most in my Digital Khata, and what is my net position?"),
                AiQuickPrompt("savings", "Savings & Goals", "How am I progressing on my budgets and savings goals?")
            )
            WorkspaceType.FAMILY -> listOf(
                AiQuickPrompt("spending", "Household Spend", "Break down our top family spending categories this month."),
                AiQuickPrompt("budgets", "Budget Health", "Which family budgets are closest to their limit right now?"),
                AiQuickPrompt("khata", "Khata & Splits", "Summarize our open shared splits and Khata balances."),
                AiQuickPrompt("goals", "Family Goals", "How close are we to reaching our family savings goals?")
            )
            WorkspaceType.PERSONAL -> listOf(
                AiQuickPrompt("spending", "Monthly Spending", "Summarize my income, top spending categories, and net cashflow this month."),
                AiQuickPrompt("budgets", "Budget Check", "Review my active budgets and highlight any categories nearing their limit."),
                AiQuickPrompt("khata", "Khata Summary", "Summarize my Digital Udhar Khata receivables, payables, and net balance."),
                AiQuickPrompt("goals", "Savings Progress", "How are my savings goals and upcoming bills looking right now?")
            )
        }
    }

    // Preserve user scroll position cleanly: only auto-scroll when a new message arrives,
    // or when streaming while already near the bottom of the feed.
    var previousMessageCount by remember { mutableIntStateOf(messages.size) }
    val isNearBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.size > previousMessageCount && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
        previousMessageCount = messages.size
    }

    LaunchedEffect(messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty() && isBusy && isNearBottom) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    fun submit(raw: String) {
        val clean = raw.trim()
        if (clean.isEmpty() || isBusy) return
        if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
        activeTab = AiAssistantTab.CHAT
        lastSubmittedPrompt = clean
        promptText = ""
        onAskPrompt(clean)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("ai_assistant_screen")
    ) {
        // Compact Context-Aware AI Header + Chat / Financial Insights Switcher
        Surface(
            color = extended.cardSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AurevaSpacing.md, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(AurevaRadii.md))
                                .background(Brush.linearGradient(listOf(extended.heroStart, extended.heroEnd))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = extended.heroOnGradient,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "FINORA AI & Insights",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = extended.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Scoped to $activeWorkspaceName (${activeWorkspace.badgeCode})",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusPill(
                            text = when {
                                !isFeatureLive -> "COMING SOON"
                                isLiveBackendConnected -> "GEMINI"
                                else -> "PREVIEW"
                            },
                            tone = if (isFeatureLive && isLiveBackendConnected) StatusPillTone.EMERALD else StatusPillTone.GOLD
                        )
                        if (activeTab == AiAssistantTab.CHAT && messages.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                    onClearChat()
                                },
                                modifier = Modifier
                                    .size(AurevaControlSize.minTouchTarget)
                                    .testTag("ai_clear_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear conversation",
                                    tint = extended.textSecondary
                                )
                            }
                        }
                    }
                }

                // Segmented Mode Bar: AI Chat | Financial Insights (relocated from Dashboard)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = AurevaSpacing.md, end = AurevaSpacing.md, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiModeTabChip(
                        label = "AI Chat",
                        icon = Icons.Rounded.AutoAwesome,
                        selected = activeTab == AiAssistantTab.CHAT,
                        testTag = "ai_tab_chat",
                        onClick = { activeTab = AiAssistantTab.CHAT },
                        modifier = Modifier.weight(1f)
                    )
                    AiModeTabChip(
                        label = if (realInsights.isNotEmpty()) "Insights (${realInsights.size})" else "Financial Insights",
                        icon = Icons.Rounded.Insights,
                        selected = activeTab == AiAssistantTab.INSIGHTS,
                        testTag = "ai_tab_insights",
                        onClick = { activeTab = AiAssistantTab.INSIGHTS },
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(color = extended.subtleBorder.copy(alpha = 0.65f))
            }
        }

        if (activeTab == AiAssistantTab.INSIGHTS) {
            // Relocated Real-Data Financial Insights Panel (100% deterministic, zero fake insights)
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("ai_insights_panel"),
                contentPadding = PaddingValues(AurevaSpacing.md),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(AurevaRadii.lg),
                        color = extended.cardSurface,
                        border = BorderStroke(1.dp, extended.subtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(AurevaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Real-Data Financial Insights",
                                style = MaterialTheme.typography.titleMedium,
                                color = extended.textPrimary
                            )
                            Text(
                                text = "Every insight below is computed directly from your real $activeWorkspaceName accounts, transactions, budgets, and savings goals.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textSecondary
                            )
                        }
                    }
                }

                if (!hasFinancialData || realInsights.isEmpty()) {
                    item(key = "ai_insights_empty_state") {
                        EditorialLedgerSection(modifier = Modifier.testTag("ai_insights_empty_state")) {
                            EditorialEmptyState(
                                title = "Not enough activity for insights yet",
                                message = "Record real transactions, budgets, or savings goals in $activeWorkspaceName to unlock spending comparisons, budget pacing, and cashflow trends.",
                                primaryActionLabel = when {
                                    onNavigateToAddExpense != null -> "Add Expense"
                                    onNavigateToAddAccount != null -> "Add Account"
                                    else -> null
                                },
                                onPrimaryAction = onNavigateToAddExpense ?: onNavigateToAddAccount,
                                actionTestTag = "ai_insights_empty_cta"
                            )
                        }
                    }
                } else {
                    items(items = realInsights, key = { it.id }) { insight ->
                        val tone = when (insight.tone) {
                            FinoraAnalyticsEngine.InsightTone.POSITIVE -> StatusPillTone.EMERALD
                            FinoraAnalyticsEngine.InsightTone.WARNING -> StatusPillTone.GOLD
                            FinoraAnalyticsEngine.InsightTone.DESTRUCTIVE -> StatusPillTone.DESTRUCTIVE
                            FinoraAnalyticsEngine.InsightTone.NEUTRAL -> StatusPillTone.NEUTRAL
                        }
                        NoticeBanner(
                            title = insight.title,
                            message = insight.message,
                            icon = Icons.Rounded.Insights,
                            tone = tone,
                            modifier = Modifier.testTag("ai_insight_${insight.id}")
                        )
                    }
                }
            }
        } else {
            // Conversational Feed — cleanly occupies remaining vertical space with zero wasted gap
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("ai_chat_list"),
                contentPadding = PaddingValues(horizontal = AurevaSpacing.md, vertical = AurevaSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
            ) {
                if (messages.isEmpty()) {
                    item(key = "ai_welcome") {
                        Surface(
                            shape = RoundedCornerShape(AurevaRadii.lg),
                            color = extended.cardSurface,
                            border = BorderStroke(1.dp, extended.subtleBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(if (!isFeatureLive) "ai_coming_soon_card" else "ai_welcome_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(AurevaSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (!isFeatureLive) extended.brandGoldInk else extended.brandEmerald,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = if (!isFeatureLive) {
                                            "FINORA AI is Coming Soon"
                                        } else {
                                            "Ask about your real $activeWorkspaceName finances"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = extended.textPrimary
                                    )
                                }
                                Text(
                                    text = if (!isFeatureLive) {
                                        "Smart AI financial summaries, budget alerts, savings progress check-ins, and Digital Khata insights for your $activeWorkspaceName workspace are coming in a future update."
                                    } else {
                                        "Get grounded insights on your monthly spending, budgets, savings goals, Digital Khata balances, cashflow, and business invoices — strictly scoped to your active workspace."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extended.textSecondary
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = extended.brandEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (!isFeatureLive) {
                                            "Not live yet • Your existing accounts, budgets & Khata work offline and in real time"
                                        } else {
                                            "Private & informational only • No phone numbers or passwords shared"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extended.textMuted
                                    )
                                }
                            }
                        }
                    }
                }

                items(items = messages, key = { it.id }) { msg ->
                    AnimatedVisibility(
                        visible = true,
                        enter = if (reducedMotion) fadeIn(tween(1))
                        else fadeIn(tween(AurevaMotion.normalMs)) + slideInVertically(tween(AurevaMotion.normalMs)) { it / 6 }
                    ) {
                        AiMessageBubble(
                            message = msg,
                            onRetry = if (msg.isError && lastSubmittedPrompt.isNotBlank() && !isBusy) {
                                { submit(lastSubmittedPrompt) }
                            } else null
                        )
                    }
                }

                if (aiState is AiResponseState.Loading) {
                    item(key = "ai_loading_indicator") {
                        Surface(
                            shape = RoundedCornerShape(AurevaRadii.lg),
                            color = extended.cardSurface,
                            border = BorderStroke(1.dp, extended.subtleBorder),
                            modifier = Modifier.testTag("ai_loading_bubble")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = extended.brandEmerald
                                )
                                Text(
                                    text = "Analyzing your $activeWorkspaceName records...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textSecondary
                                )
                            }
                        }
                    }
                }

                if (isFeatureLive && aiState is AiResponseState.Error && messages.none { it.isError && it.text == aiState.message }) {
                    item(key = "ai_error_banner") {
                        NoticeBanner(
                            title = if (aiState.isConfigurationIssue) "AI Backend Configuration Needed" else "FINORA AI Unavailable",
                            message = aiState.message,
                            icon = Icons.Rounded.Info,
                            tone = if (aiState.isConfigurationIssue) StatusPillTone.GOLD else StatusPillTone.DESTRUCTIVE
                        )
                    }
                }
            }

            // Quick Insight Chips — shown when keyboard is closed or conversation is empty
            if (!isImeVisible || messages.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = AurevaSpacing.md, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPrompts.forEach { item ->
                        Surface(
                            onClick = { submit(item.prompt) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(AurevaRadii.pill),
                            color = extended.cardSurface,
                            border = BorderStroke(1.dp, extended.subtleBorder),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .testTag("ai_quick_chip_${item.tag}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = extended.brandEmerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extended.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Multiline Composer Bar anchored cleanly above keyboard with zero wasted gap
            Surface(
                color = extended.cardSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_composer_bar")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = extended.subtleBorder.copy(alpha = 0.7f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AurevaSpacing.md, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = promptText,
                            onValueChange = { promptText = it.take(1500) },
                            placeholder = {
                                Text(
                                    text = if (!isFeatureLive) "Ask FINORA AI (Coming Soon)" else "Ask about spending, budgets, Khata...",
                                    color = extended.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = false,
                            minLines = 1,
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                            shape = RoundedCornerShape(AurevaRadii.lg),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = extended.brandEmerald,
                                unfocusedBorderColor = extended.subtleBorder,
                                focusedContainerColor = extended.canvasBackground,
                                unfocusedContainerColor = extended.canvasBackground
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp, max = 128.dp)
                                .testTag("ai_prompt_input")
                        )
                        Surface(
                            onClick = { submit(promptText) },
                            enabled = !isBusy && promptText.isNotBlank(),
                            shape = CircleShape,
                            color = if (!isBusy && promptText.isNotBlank()) extended.brandEmerald else extended.subtleBorder,
                            modifier = Modifier
                                .size(AurevaControlSize.minTouchTarget)
                                .testTag("ai_send_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = extended.heroOnGradient
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = "Send prompt to FINORA AI",
                                        tint = extended.heroOnGradient,
                                        modifier = Modifier.size(20.dp)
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

@Composable
private fun AiModeTabChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    Surface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(AurevaRadii.md))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(AurevaRadii.md),
        color = if (selected) extended.brandEmeraldContainer else extended.canvasBackground,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) extended.brandEmerald else extended.subtleBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) extended.brandEmerald else extended.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) extended.brandEmerald else extended.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AiMessageBubble(
    message: AiChatMessage,
    onRetry: (() -> Unit)?
) {
    val extended = LocalAurevaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = AurevaRadii.lg,
                topEnd = AurevaRadii.lg,
                bottomStart = if (message.isUser) AurevaRadii.lg else 6.dp,
                bottomEnd = if (message.isUser) 6.dp else AurevaRadii.lg
            ),
            color = when {
                message.isUser -> extended.brandEmerald
                message.isError -> extended.destructiveContainer
                else -> extended.cardSurface
            },
            border = if (message.isUser) null else BorderStroke(
                1.dp,
                if (message.isError) extended.destructive.copy(alpha = 0.45f) else extended.subtleBorder
            ),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(if (message.isUser) 0.84f else 0.94f)
                .testTag(if (message.isUser) "ai_user_bubble" else "ai_assistant_bubble")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!message.isUser) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (message.isError) Icons.Rounded.Info else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (message.isError) extended.destructive else extended.brandEmerald,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (message.isError) "FINORA AI Notice" else if (message.isStreaming) "FINORA AI • Writing..." else "FINORA AI",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (message.isError) extended.destructive else extended.brandEmerald
                        )
                    }
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (message.isUser) extended.heroOnGradient else extended.textPrimary
                )
                if (onRetry != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    AurevaButton(
                        text = "Retry",
                        onClick = onRetry,
                        variant = AurevaButtonVariant.OUTLINE,
                        size = AurevaButtonSize.SMALL,
                        leadingIcon = Icons.Rounded.Refresh,
                        testTag = "ai_retry_button"
                    )
                }
            }
        }
    }
}

/**
 * Backward-compatible entrypoint alias for existing callers/tests.
 */
@Composable
fun AiAssistantFoundationScreen(
    activeWorkspace: WorkspaceType,
    aiState: AiResponseState,
    onAskPrompt: (String) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit
) {
    val synthesizedMessages = remember(aiState) {
        when (aiState) {
            is AiResponseState.Success -> listOf(
                AiChatMessage(id = "u_1", isUser = true, text = aiState.prompt),
                AiChatMessage(id = "a_1", isUser = false, text = aiState.responseText)
            )
            is AiResponseState.SamplePreview -> listOf(
                AiChatMessage(id = "u_1", isUser = true, text = aiState.prompt),
                AiChatMessage(id = "a_1", isUser = false, text = aiState.responseText)
            )
            is AiResponseState.Streaming -> listOf(
                AiChatMessage(id = "a_stream", isUser = false, text = aiState.partialText, isStreaming = true)
            )
            is AiResponseState.Error -> listOf(
                AiChatMessage(id = "a_err", isUser = false, text = aiState.message, isError = true, errorCategory = aiState.category)
            )
            else -> emptyList()
        }
    }
    AiAssistantScreen(
        activeWorkspaceName = activeWorkspace.name.lowercase().replaceFirstChar { it.uppercase() },
        activeWorkspace = activeWorkspace,
        messages = synthesizedMessages,
        aiState = aiState,
        isLiveBackendConnected = aiState !is AiResponseState.SamplePreview,
        onAskPrompt = onAskPrompt,
        onClearChat = onReset,
        onBack = onBack
    )
}
