package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.example.ui.icons.AccountBalanceWallet
import com.example.ui.icons.ArrowDownward
import com.example.ui.icons.ArrowUpward
import com.example.ui.icons.Book
import com.example.ui.icons.BusinessCenter
import com.example.ui.icons.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

/**
 * Clean, cohesive, theme-adaptive vector + Canvas fintech illustrations for Onboarding.
 * Replaces weak AI-generated raster images with consistent architectural geometry,
 * abstract chart visuals, and zero fake bank logos or fabricated card numbers.
 */
@Composable
fun FinoraPersonalWealthIllustration(modifier: Modifier = Modifier) {
    val extended = LocalAurevaColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(196.dp)
            .clip(RoundedCornerShape(AurevaRadii.xl))
            .background(Brush.linearGradient(listOf(extended.heroStart, extended.heroEnd)))
            .padding(20.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle architectural rings
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = size.minDimension * 0.65f,
                center = Offset(size.width * 0.88f, size.height * 0.15f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.minDimension * 0.45f,
                center = Offset(size.width * 0.12f, size.height * 0.92f)
            )

            // Clean abstract rising financial bar chart
            val barRatios = listOf(0.32f, 0.52f, 0.44f, 0.68f, 0.85f)
            val chartLeft = size.width * 0.48f
            val chartWidth = size.width * 0.46f
            val barSlot = chartWidth / barRatios.size
            val barWidth = barSlot * 0.56f
            val baseBottom = size.height * 0.86f
            val maxBarH = size.height * 0.58f

            barRatios.forEachIndexed { idx, ratio ->
                val h = maxBarH * ratio
                val x = chartLeft + idx * barSlot
                drawRoundRect(
                    color = if (idx == barRatios.lastIndex) extended.heroAccent else Color.White.copy(alpha = 0.28f),
                    topLeft = Offset(x, baseBottom - h),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }

            // Smooth upward trend line
            val path = Path().apply {
                moveTo(chartLeft + barWidth * 0.5f, baseBottom - maxBarH * 0.40f)
                lineTo(chartLeft + barSlot * 1 + barWidth * 0.5f, baseBottom - maxBarH * 0.58f)
                lineTo(chartLeft + barSlot * 2 + barWidth * 0.5f, baseBottom - maxBarH * 0.50f)
                lineTo(chartLeft + barSlot * 3 + barWidth * 0.5f, baseBottom - maxBarH * 0.74f)
                lineTo(chartLeft + barSlot * 4 + barWidth * 0.5f, baseBottom - maxBarH * 0.92f)
            }
            drawPath(
                path = path,
                color = Color.White.copy(alpha = 0.88f),
                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.46f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AccountBalanceWallet,
                        contentDescription = null,
                        tint = extended.heroOnGradient,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Text(
                text = "Income, Expenses & Savings",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = extended.heroOnGradient
            )
            Text(
                text = "Clean separation with real-time clarity",
                style = MaterialTheme.typography.bodySmall,
                color = extended.heroOnGradient.copy(alpha = 0.82f)
            )
        }
    }
}

@Composable
fun FinoraWorkspacesIllustration(modifier: Modifier = Modifier) {
    val extended = LocalAurevaColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(196.dp)
            .clip(RoundedCornerShape(AurevaRadii.xl))
            .background(Brush.linearGradient(listOf(extended.heroStart, extended.heroEnd)))
            .padding(20.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = size.minDimension * 0.6f,
                center = Offset(size.width * 0.14f, size.height * 0.18f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.minDimension * 0.55f,
                center = Offset(size.width * 0.88f, size.height * 0.84f)
            )
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple("Personal", "Daily ledger", Icons.Rounded.Person),
                Triple("Family", "Shared goals", Icons.Rounded.Groups),
                Triple("Business", "Invoices & books", Icons.Rounded.BusinessCenter)
            ).forEachIndexed { idx, (label, sub, icon) ->
                Surface(
                    color = Color.White.copy(alpha = if (idx == 1) 0.22f else 0.14f),
                    shape = RoundedCornerShape(AurevaRadii.lg),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 18.dp, horizontal = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = extended.heroOnGradient, modifier = Modifier.size(22.dp))
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = extended.heroOnGradient
                        )
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.heroOnGradient.copy(alpha = 0.80f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FinoraKhataLedgerIllustration(modifier: Modifier = Modifier) {
    val extended = LocalAurevaColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(196.dp)
            .clip(RoundedCornerShape(AurevaRadii.xl))
            .background(Brush.linearGradient(listOf(extended.heroStart, extended.heroEnd)))
            .padding(20.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.08f),
                radius = size.minDimension * 0.62f,
                center = Offset(size.width * 0.85f, size.height * 0.2f)
            )
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Book, contentDescription = null, tint = extended.heroOnGradient, modifier = Modifier.size(22.dp))
                    }
                }
                Column {
                    Text(
                        text = "Digital Udhar Khata",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = extended.heroOnGradient
                    )
                    Text(
                        text = "Person-wise ledgers & clear settlements",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.heroOnGradient.copy(alpha = 0.82f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(AurevaRadii.md),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = extended.heroAccent, modifier = Modifier.size(18.dp))
                        Column {
                            Text("Money Given", style = MaterialTheme.typography.labelMedium, color = extended.heroOnGradient)
                            Text("Track receivables", style = MaterialTheme.typography.labelSmall, color = extended.heroOnGradient.copy(alpha = 0.78f))
                        }
                    }
                }
                Surface(
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(AurevaRadii.md),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = null, tint = extended.heroOnGradient, modifier = Modifier.size(18.dp))
                        Column {
                            Text("Received", style = MaterialTheme.typography.labelMedium, color = extended.heroOnGradient)
                            Text("Instant balance", style = MaterialTheme.typography.labelSmall, color = extended.heroOnGradient.copy(alpha = 0.78f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Subtle reduced-motion-aware loading skeleton for real-data cloud loading states.
 */
@Composable
fun FinoraLoadingSkeleton(
    lines: Int = 3,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val alpha = if (reducedMotion) {
        0.55f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton_pulse")
        val anim by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        )
        anim
    }

    EditorialLedgerSection(modifier = modifier) {
        Column(
            modifier = Modifier.padding(AurevaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
        ) {
            repeat(lines.coerceAtLeast(1)) { idx ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(AurevaRadii.md))
                            .background(extended.elevatedSurface.copy(alpha = alpha))
                    )
                    Spacer(modifier = Modifier.width(AurevaSpacing.sm))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (idx % 2 == 0) 0.65f else 0.52f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(extended.elevatedSurface.copy(alpha = alpha))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.38f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(extended.elevatedSurface.copy(alpha = alpha * 0.85f))
                        )
                    }
                }
            }
        }
    }
}
