package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.ui.tokens.AurevaElevation
import com.example.ui.tokens.AurevaIconSize
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

@Composable
fun AurevaCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = LocalAurevaColors.current.cardSurface,
    borderColor: Color = LocalAurevaColors.current.subtleBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(AurevaRadii.lg)
    val border = BorderStroke(1.dp, borderColor)
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val elevation = CardDefaults.cardElevation(defaultElevation = AurevaElevation.low)

    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            border = border,
            colors = colors,
            elevation = elevation
        ) {
            Column(modifier = Modifier.padding(AurevaSpacing.md), content = content)
        }
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            border = border,
            colors = colors,
            elevation = elevation
        ) {
            Column(modifier = Modifier.padding(AurevaSpacing.md), content = content)
        }
    }
}

/**
 * Architectural luxury navy hero container with subtle gold corner accent line
 * and deep gradient atmosphere for primary balance / wealth positioning.
 */
@Composable
fun AurevaHeroCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val extended = LocalAurevaColors.current
    val shape = RoundedCornerShape(AurevaRadii.xl)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(extended.heroStart, extended.heroEnd)
                )
            )
            .drawBehind {
                // Subtle architectural champagne gold diagonal hairline
                drawLine(
                    color = AurevaPalette.ChampagneGold.copy(alpha = 0.24f),
                    start = Offset(size.width * 0.65f, 0f),
                    end = Offset(size.width, size.height * 0.48f),
                    strokeWidth = 2f
                )
                drawCircle(
                    color = AurevaPalette.Emerald.copy(alpha = 0.16f),
                    radius = size.height * 0.68f,
                    center = Offset(size.width * 0.92f, size.height * 0.12f)
                )
            },
        color = Color.Transparent,
        shape = shape,
        border = BorderStroke(1.dp, AurevaPalette.ChampagneGold.copy(alpha = 0.28f))
    ) {
        Column(modifier = Modifier.padding(AurevaSpacing.lg), content = content)
    }
}

enum class StatusPillTone {
    EMERALD,
    GOLD,
    NEUTRAL,
    WARNING,
    DESTRUCTIVE
}

@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    tone: StatusPillTone = StatusPillTone.NEUTRAL,
    icon: ImageVector? = null
) {
    val extended = LocalAurevaColors.current
    val (bg, fg) = when (tone) {
        StatusPillTone.EMERALD -> extended.brandEmeraldContainer to extended.brandEmerald
        StatusPillTone.GOLD -> extended.brandGoldContainer to extended.brandGoldInk
        StatusPillTone.NEUTRAL -> extended.elevatedSurface to extended.textSecondary
        StatusPillTone.WARNING -> extended.brandGoldContainer to extended.warning
        StatusPillTone.DESTRUCTIVE -> extended.destructiveContainer to extended.destructive
    }

    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(AurevaRadii.pill)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = fg
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
fun NoticeBanner(
    title: String,
    message: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: StatusPillTone = StatusPillTone.GOLD
) {
    val extended = LocalAurevaColors.current
    val (bg, accent) = when (tone) {
        StatusPillTone.EMERALD -> extended.brandEmeraldContainer to extended.brandEmerald
        StatusPillTone.GOLD -> extended.brandGoldContainer to extended.brandGoldInk
        StatusPillTone.WARNING -> extended.brandGoldContainer to extended.warning
        StatusPillTone.DESTRUCTIVE -> extended.destructiveContainer to extended.destructive
        StatusPillTone.NEUTRAL -> extended.elevatedSurface to extended.textSecondary
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bg,
        shape = RoundedCornerShape(AurevaRadii.md),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(AurevaSpacing.md),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(AurevaIconSize.sm)
            )
            Spacer(modifier = Modifier.width(AurevaSpacing.sm))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = extended.textPrimary
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.textSecondary
                )
            }
        }
    }
}

@Composable
fun SkeletonPlaceholderCard(modifier: Modifier = Modifier) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val alpha = if (reducedMotion) {
        0.55f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton_pulse")
        val animated by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.78f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        )
        animated
    }
    val shimmerColor = extended.subtleBorder.copy(alpha = alpha)

    AurevaCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(shimmerColor)
            )
            Spacer(modifier = Modifier.width(AurevaSpacing.sm))
            Column(verticalArrangement = Arrangement.spacedBy(AurevaSpacing.xs)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerColor)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.35f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(shimmerColor)
                )
            }
        }
        Spacer(modifier = Modifier.height(AurevaSpacing.md))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(shimmerColor)
        )
        Spacer(modifier = Modifier.height(AurevaSpacing.xs))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(12.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(shimmerColor)
        )
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val extended = LocalAurevaColors.current
    AurevaCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = AurevaSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
        ) {
            Surface(
                color = extended.brandEmeraldContainer,
                shape = CircleShape
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = extended.brandEmerald,
                    modifier = Modifier
                        .padding(14.dp)
                        .size(AurevaIconSize.md)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = extended.textPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = extended.textSecondary
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(AurevaSpacing.xxs))
                AurevaButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = AurevaButtonVariant.OUTLINE,
                    size = AurevaButtonSize.SMALL
                )
            }
        }
    }
}
