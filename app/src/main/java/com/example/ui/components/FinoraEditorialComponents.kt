package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import com.example.ui.icons.WarningAmber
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaDivider
import com.example.ui.tokens.AurevaIconSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

/**
 * Refined FINORA Editorial UI Primitives.
 * Emphasizes clean typography (no noisy ALL-CAPS eyebrows), calm whitespace,
 * selective hero gradients, consistent icon sizing, and subtle reduced-motion-aware animations.
 */

@Composable
fun FinoraGradientHeroCard(
    modifier: Modifier = Modifier,
    startColor: Color = LocalAurevaColors.current.heroStart,
    endColor: Color = LocalAurevaColors.current.heroEnd,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(AurevaRadii.xl)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(colors = listOf(startColor, endColor)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AurevaSpacing.lg),
            content = content
        )
    }
}

/**
 * Smoothly animates financial balance & summary value changes while respecting reduced motion.
 */
@Composable
fun AnimatedFinoraAmount(
    amountText: String,
    style: TextStyle = FinancialTextStyles.heroAmount,
    color: Color = LocalAurevaColors.current.textPrimary,
    modifier: Modifier = Modifier,
    maxLines: Int = 2
) {
    val reducedMotion = LocalReducedMotion.current
    val duration = AurevaMotion.duration(220, reducedMotion)
    AnimatedContent(
        targetState = amountText,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(1)) togetherWith fadeOut(tween(1))
            } else {
                (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { it / 5 }) togetherWith
                    (fadeOut(tween(duration / 2)) + slideOutVertically(tween(duration / 2)) { -it / 5 })
            }
        },
        label = "finora_amount_transition"
    ) { target ->
        Text(
            text = target,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
    }
}

/**
 * Calm expandable/collapsible section for secondary details without cluttering primary views.
 */
@Composable
fun ExpandableFinoraSection(
    title: String,
    summary: String? = null,
    initiallyExpanded: Boolean = false,
    testTag: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val feedback = LocalFinoraFeedback.current
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val duration = AurevaMotion.duration(220, reducedMotion)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(duration),
        label = "expandable_chevron"
    )

    EditorialLedgerSection {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable {
                    if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                    expanded = !expanded
                }
                .let { if (testTag != null) it.testTag(testTag) else it }
                .padding(horizontal = AurevaSpacing.md, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = extended.textPrimary
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = extended.textSecondary,
                modifier = Modifier
                    .size(AurevaIconSize.sm)
                    .rotate(chevronRotation)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(duration)) + fadeIn(tween(duration)),
            exit = shrinkVertically(tween(duration)) + fadeOut(tween(duration))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AurevaSpacing.md, end = AurevaSpacing.md, bottom = AurevaSpacing.md),
                verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm),
                content = content
            )
        }
    }
}

private fun formatCleanEyebrow(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    // Convert legacy ALL_CAPS eyebrows into calm Title Case for clean readability
    val isMostlyUpper = trimmed.any { it.isLetter() } && trimmed.filter { it.isLetter() }.all { it.isUpperCase() }
    if (!isMostlyUpper) return trimmed
    return trimmed.lowercase().split(" ").joinToString(" ") { word ->
        when (word) {
            "gst", "csv", "inr", "usd", "ai", "emi" -> word.uppercase()
            "&", "of", "and" -> word
            else -> word.replaceFirstChar { it.uppercase() }
        }
    }
}

@Composable
fun EditorialPageHeader(
    title: String,
    subtitle: String? = null,
    eyebrow: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = AurevaSpacing.xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (onBack != null) {
                    Surface(
                        shape = RoundedCornerShape(AurevaRadii.md),
                        color = extended.elevatedSurface,
                        modifier = Modifier.size(AurevaControlSize.minTouchTarget)
                    ) {
                        IconButton(
                            onClick = {
                                if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.NAVIGATION)
                                onBack()
                            },
                            modifier = Modifier
                                .size(AurevaControlSize.minTouchTarget)
                                .testTag("editorial_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Navigate back",
                                tint = extended.textPrimary,
                                modifier = Modifier.size(AurevaIconSize.sm)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (!eyebrow.isNullOrBlank()) {
                        Text(
                            text = formatCleanEyebrow(eyebrow),
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.brandEmerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = extended.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                trailing()
            }
        }
        Spacer(modifier = Modifier.height(AurevaSpacing.sm))
        HorizontalDivider(color = extended.subtleBorder.copy(alpha = 0.65f), thickness = AurevaDivider.thickness)
    }
}

@Composable
fun EditorialSectionHeader(
    title: String,
    eyebrow: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTestTag: String? = null
) {
    val extended = LocalAurevaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AurevaSpacing.xs, bottom = AurevaSpacing.xxs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = formatCleanEyebrow(eyebrow),
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = extended.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (actionLabel != null && onAction != null) {
            AurevaButton(
                text = actionLabel,
                onClick = onAction,
                variant = AurevaButtonVariant.GHOST,
                size = AurevaButtonSize.SMALL,
                testTag = actionTestTag
            )
        }
    }
}

/**
 * Clean container surface with subtle hairline border and consistent rounding.
 */
@Composable
fun EditorialLedgerSection(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val extended = LocalAurevaColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = extended.cardSurface,
        shape = RoundedCornerShape(AurevaRadii.lg),
        border = BorderStroke(AurevaDivider.thickness, extended.subtleBorder.copy(alpha = 0.75f))
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * Clean interactive list row with consistent 20dp icon hierarchy, 58dp+ touch target,
 * and subtle tactile feedback.
 */
@Composable
fun EditorialListRow(
    title: String,
    subtitle: String? = null,
    trailingPrimary: String? = null,
    trailingSecondary: String? = null,
    trailingColor: Color = LocalAurevaColors.current.textPrimary,
    leadingIcon: ImageVector? = null,
    leadingTint: Color = LocalAurevaColors.current.brandEmerald,
    showChevron: Boolean = false,
    showBottomDivider: Boolean = true,
    testTag: String? = null,
    onClick: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .let {
                    if (onClick != null) {
                        it.clickable {
                            if (feedback.hapticsEnabled) feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                            onClick()
                        }
                    } else {
                        it
                    }
                }
                .let { if (testTag != null) it.testTag(testTag) else it }
                .padding(horizontal = AurevaSpacing.md, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(AurevaRadii.sm))
                            .background(leadingTint.copy(alpha = if (extended.isDark) 0.18f else 0.11f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = leadingTint,
                            modifier = Modifier.size(AurevaIconSize.sm)
                        )
                    }
                    Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = extended.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (!trailingPrimary.isNullOrBlank() || !trailingSecondary.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                Column(horizontalAlignment = Alignment.End) {
                    if (!trailingPrimary.isNullOrBlank()) {
                        Text(
                            text = trailingPrimary,
                            style = FinancialTextStyles.tableAmount,
                            color = trailingColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!trailingSecondary.isNullOrBlank()) {
                        Text(
                            text = trailingSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (showChevron) {
                Spacer(modifier = Modifier.width(AurevaSpacing.xxs))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = extended.textMuted.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(
                color = extended.subtleBorder.copy(alpha = 0.55f),
                thickness = AurevaDivider.thickness,
                modifier = Modifier.padding(horizontal = AurevaSpacing.md)
            )
        }
    }
}

data class EditorialMetricItem(
    val label: String,
    val value: String,
    val valueColor: Color? = null,
    val caption: String? = null
)

/**
 * Unified, clutter-free financial metrics layout inside a single calm surface
 * (replaces multiple separate bordered boxes while keeping full Indian currency legibility).
 */
@Composable
fun EditorialMetricStrip(
    items: List<EditorialMetricItem>,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val extended = LocalAurevaColors.current
    val rows = if (items.size <= 2) listOf(items) else items.chunked(2)

    EditorialLedgerSection(modifier = modifier) {
        rows.forEachIndexed { rowIndex, rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AurevaSpacing.md, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
            ) {
                rowItems.forEach { item ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        AnimatedFinoraAmount(
                            amountText = item.value,
                            style = FinancialTextStyles.metricAmount,
                            color = item.valueColor ?: extended.textPrimary,
                            maxLines = 2
                        )
                        if (!item.caption.isNullOrBlank()) {
                            Text(
                                text = item.caption,
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowItems.size == 1 && items.size > 2) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
            if (rowIndex < rows.lastIndex) {
                HorizontalDivider(
                    color = extended.subtleBorder.copy(alpha = 0.55f),
                    thickness = AurevaDivider.thickness,
                    modifier = Modifier.padding(horizontal = AurevaSpacing.md)
                )
            }
        }
    }
}

@Composable
fun EditorialEmptyState(
    title: String,
    message: String,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    actionTestTag: String? = null,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    EditorialLedgerSection(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AurevaSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = extended.textPrimary
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = extended.textSecondary
            )
            if (primaryActionLabel != null && onPrimaryAction != null) {
                Spacer(modifier = Modifier.height(AurevaSpacing.xs))
                AurevaButton(
                    text = primaryActionLabel,
                    onClick = onPrimaryAction,
                    variant = AurevaButtonVariant.PRIMARY,
                    size = AurevaButtonSize.SMALL,
                    testTag = actionTestTag
                )
            }
        }
    }
}

@Composable
fun EditorialDestructiveConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete Permanently",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val extended = LocalAurevaColors.current
    AurevaModalDialog(
        title = title,
        icon = Icons.Rounded.WarningAmber,
        onDismiss = onDismiss,
        primaryActionLabel = confirmLabel,
        onPrimaryAction = onConfirm,
        secondaryActionLabel = "Cancel",
        onSecondaryAction = onDismiss,
        primaryVariant = AurevaButtonVariant.DESTRUCTIVE
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = extended.textSecondary
        )
    }
}
