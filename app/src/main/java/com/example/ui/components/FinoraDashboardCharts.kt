package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.domain.FinoraAnalyticsEngine
import com.example.core.localization.CurrencySymbolPlacement
import com.example.core.localization.DigitGroupingStyle
import com.example.core.money.MoneyAmount
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import kotlin.math.max

/**
 * Lightweight native Jetpack Compose Canvas grouped bar chart comparing
 * real period Income (Emerald) vs Expenses (Coral/Destructive).
 * Zero webviews, zero mock data.
 */
@Composable
fun FinoraCashflowComparisonChart(
    buckets: List<FinoraAnalyticsEngine.AnalyticsTrendBucket>,
    currencyCode: String,
    digitGrouping: DigitGroupingStyle,
    currencyPlacement: CurrencySymbolPlacement,
    decimalPrecision: Int,
    hideValues: Boolean,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current

    if (buckets.isEmpty()) {
        EditorialEmptyState(
            title = "No period cash flow trend yet",
            message = "Record real income or expenses in this window to visualize cash flow.",
            modifier = modifier.testTag("overview_cashflow_chart_empty")
        )
        return
    }

    val maxMinor = rememberMaxBucket(buckets).coerceAtLeast(1L)
    val animScale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(AurevaMotion.duration(420, reducedMotion)),
        label = "cashflow_chart_scale"
    )
    val incomeColor = extended.brandEmerald
    val expenseColor = AurevaPalette.AccentRose
    val gridColor = extended.subtleBorder

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("overview_cashflow_chart"),
        verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                ChartLegendItem(label = "Income", color = incomeColor)
                ChartLegendItem(label = "Expenses", color = expenseColor)
            }
            Text(
                text = if (hideValues) "Peak: ••••" else "Peak: ${
                    MoneyAmount(maxMinor, currencyCode).formatWithConfig(
                        grouping = digitGrouping,
                        placement = currencyPlacement,
                        precisionOverride = decimalPrecision
                    )
                }",
                style = MaterialTheme.typography.labelSmall,
                color = extended.textMuted
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(144.dp)
                .padding(top = 4.dp)
        ) {
            val h = size.height
            val w = size.width
            // Subtle horizontal gridlines (0%, 33%, 66%, 100%)
            for (step in 0..3) {
                val y = h * (step / 3f)
                drawLine(
                    color = gridColor.copy(alpha = 0.55f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val groupWidth = w / buckets.size.coerceAtLeast(1)
            val barWidth = (groupWidth * 0.28f).coerceIn(6.dp.toPx(), 18.dp.toPx())
            val gapBetweenBars = (barWidth * 0.25f).coerceAtLeast(2.dp.toPx())
            val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

            buckets.forEachIndexed { index, bucket ->
                val centerX = groupWidth * index + groupWidth / 2f
                val incRatio = (bucket.incomeMinor.toFloat() / maxMinor.toFloat()).coerceIn(0f, 1f) * animScale
                val expRatio = (bucket.expenseMinor.toFloat() / maxMinor.toFloat()).coerceIn(0f, 1f) * animScale

                val incHeight = if (bucket.incomeMinor > 0L) (h * incRatio).coerceAtLeast(4.dp.toPx()) else 0f
                val expHeight = if (bucket.expenseMinor > 0L) (h * expRatio).coerceAtLeast(4.dp.toPx()) else 0f

                if (incHeight > 0f) {
                    drawRoundRect(
                        color = incomeColor,
                        topLeft = Offset(centerX - barWidth - gapBetweenBars / 2f, h - incHeight),
                        size = Size(barWidth, incHeight),
                        cornerRadius = corner
                    )
                }
                if (expHeight > 0f) {
                    drawRoundRect(
                        color = expenseColor,
                        topLeft = Offset(centerX + gapBetweenBars / 2f, h - expHeight),
                        size = Size(barWidth, expHeight),
                        cornerRadius = corner
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            buckets.forEach { bucket ->
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}

private fun rememberMaxBucket(buckets: List<FinoraAnalyticsEngine.AnalyticsTrendBucket>): Long {
    var m = 0L
    buckets.forEach { b ->
        m = max(m, max(b.incomeMinor, b.expenseMinor))
    }
    return m
}

@Composable
private fun ChartLegendItem(label: String, color: Color) {
    val extended = LocalAurevaColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = extended.textSecondary
        )
    }
}

/**
 * Native Compose Canvas ring graphic for real category expense distribution.
 */
@Composable
fun FinoraExpenseRingGraphic(
    items: List<FinoraAnalyticsEngine.CategoryAnalyticsItem>,
    totalExpenseMinor: Long,
    currencyCode: String,
    digitGrouping: DigitGroupingStyle,
    currencyPlacement: CurrencySymbolPlacement,
    decimalPrecision: Int,
    hideValues: Boolean,
    ringSize: Dp = 112.dp,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val sweepProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(AurevaMotion.duration(480, reducedMotion)),
        label = "expense_ring_sweep"
    )
    val segmentColors = listOf(
        extended.brandEmerald,
        AurevaPalette.AccentBlue,
        AurevaPalette.AccentRose,
        AurevaPalette.AccentOrange,
        AurevaPalette.AccentPurple,
        extended.textMuted
    )
    val displayTotal = if (hideValues) "••••" else MoneyAmount(totalExpenseMinor, currencyCode).formatWithConfig(
        grouping = digitGrouping,
        placement = currencyPlacement,
        precisionOverride = decimalPrecision
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(ringSize)) {
                val strokeWidth = 14.dp.toPx()
                drawArc(
                    color = extended.elevatedSurface,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth)
                )
                if (totalExpenseMinor > 0L && items.isNotEmpty()) {
                    var startAngle = -90f
                    items.take(6).forEachIndexed { idx, item ->
                        val ratio = item.amountMinor.toFloat() / totalExpenseMinor.toFloat()
                        val sweep = (ratio * 360f * sweepProgress).coerceAtLeast(2f)
                        drawArc(
                            color = segmentColors[idx % segmentColors.size],
                            startAngle = startAngle,
                            sweepAngle = (sweep - 2f).coerceAtLeast(1.5f),
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Total",
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.textMuted
                )
                Text(
                    text = displayTotal,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = extended.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items.take(4).forEachIndexed { idx, item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(segmentColors[idx % segmentColors.size])
                        )
                        Text(
                            text = item.category,
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${item.percentOfTotal}%",
                        style = FinancialTextStyles.tableAmount,
                        color = extended.textSecondary
                    )
                }
            }
        }
    }
}

/**
 * Circular progress gauge for Budget Health / Savings Rate / Goals completion.
 */
@Composable
fun FinoraSavingsProgressRing(
    percent: Int,
    accentColor: Color,
    size: Dp = 54.dp,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val clamped = percent.coerceIn(0, 100)
    val animPct by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = tween(AurevaMotion.duration(400, reducedMotion)),
        label = "savings_progress_ring"
    )
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = 6.dp.toPx()
            drawArc(
                color = extended.elevatedSurface,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke)
            )
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = 360f * animPct,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Text(
            text = "$clamped%",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = extended.textPrimary
        )
    }
}
