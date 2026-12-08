package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.money.MoneyAmount
import com.example.ui.theme.FinancialTextStyles
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

/**
 * Real-data-only editorial proportion visualization with smooth animated progress fills.
 * Renders horizontal category or cashflow bars strictly from verified Firestore totals.
 */
@Composable
fun RealCategoryBreakdownView(
    title: String,
    categoryTotalsMinor: Map<String, Long>,
    currencyCode: String = "INR",
    emptyMessage: String = "Add real expense transactions to generate category analytics."
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val nonZero = categoryTotalsMinor.entries
        .filter { it.value > 0L }
        .sortedByDescending { it.value }

    if (nonZero.isEmpty()) {
        EditorialEmptyState(
            title = title,
            message = emptyMessage
        )
        return
    }

    val total = nonZero.sumOf { it.value }.coerceAtLeast(1L)
    EditorialLedgerSection {
        Column(
            modifier = Modifier.padding(AurevaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = extended.textPrimary
            )
            nonZero.forEachIndexed { index, (category, amountMinor) ->
                val targetRatio = (amountMinor.toFloat() / total.toFloat()).coerceIn(0.03f, 1f)
                val animatedRatio by animateFloatAsState(
                    targetValue = targetRatio,
                    animationSpec = tween(AurevaMotion.duration(360, reducedMotion)),
                    label = "category_bar_$index"
                )
                val pct = ((amountMinor * 100L) / total).toInt()
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = category,
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${MoneyAmount(amountMinor, currencyCode).format()} ($pct%)",
                            style = FinancialTextStyles.tableAmount,
                            color = extended.textSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(extended.elevatedSurface)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedRatio)
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (index == 0) extended.brandEmerald
                                    else if (index == 1) extended.brandGold
                                    else extended.textSecondary.copy(alpha = 0.55f)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RealBudgetProgressBar(
    spentMinor: Long,
    limitMinor: Long,
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val safeLimit = limitMinor.coerceAtLeast(1L)
    val targetRatio = (spentMinor.toFloat() / safeLimit.toFloat()).coerceIn(0f, 1f)
    val animatedRatio by animateFloatAsState(
        targetValue = targetRatio,
        animationSpec = tween(AurevaMotion.duration(380, reducedMotion)),
        label = "budget_progress_bar"
    )
    val barColor = when {
        spentMinor > safeLimit -> extended.destructive
        targetRatio >= 0.85f -> extended.warning
        else -> extended.brandEmerald
    }
    Spacer(modifier = Modifier.height(6.dp))
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(extended.elevatedSurface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedRatio)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(barColor)
        )
    }
}
