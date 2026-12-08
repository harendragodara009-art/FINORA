package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.BrandConfig
import com.example.ui.tokens.AurevaPalette
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

enum class BrandMarkVariant {
    PRIMARY,
    DARK_SURFACE,
    MONOCHROME
}

/**
 * Original geometric FINORA "F" Architectural Monogram.
 * Uses Midnight Navy vault frame, ascending Emerald ledger pillar,
 * and precision Champagne Gold upper bar + keystone facet.
 */
@Composable
fun FinoraSymbol(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    variant: BrandMarkVariant = BrandMarkVariant.PRIMARY,
    revealProgress: Float = 1f
) {
    val extended = LocalAurevaColors.current
    val bgColor = when (variant) {
        BrandMarkVariant.PRIMARY -> AurevaPalette.MidnightNavy
        BrandMarkVariant.DARK_SURFACE -> AurevaPalette.DeepNavy
        BrandMarkVariant.MONOCHROME -> Color.Transparent
    }
    val emeraldColor = when (variant) {
        BrandMarkVariant.PRIMARY -> AurevaPalette.Emerald
        BrandMarkVariant.DARK_SURFACE -> AurevaPalette.EmeraldBright
        BrandMarkVariant.MONOCHROME -> extended.textPrimary
    }
    val goldColor = when (variant) {
        BrandMarkVariant.PRIMARY, BrandMarkVariant.DARK_SURFACE -> AurevaPalette.ChampagneGold
        BrandMarkVariant.MONOCHROME -> extended.textPrimary.copy(alpha = 0.72f)
    }
    val progress = revealProgress.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "${BrandConfig.APP_NAME} geometric monogram" }
    ) {
        val w = this.size.width
        val h = this.size.height
        val corner = w * 0.22f

        if (variant == BrandMarkVariant.MONOCHROME) {
            drawRoundRect(
                color = emeraldColor.copy(alpha = progress),
                topLeft = Offset(w * 0.04f, h * 0.04f),
                size = Size(w * 0.92f, h * 0.92f),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = w * 0.045f)
            )
        } else {
            drawRoundRect(
                color = bgColor,
                cornerRadius = CornerRadius(corner, corner)
            )
            drawRoundRect(
                color = AurevaPalette.ChampagneGold.copy(alpha = 0.32f * progress),
                topLeft = Offset(w * 0.035f, h * 0.035f),
                size = Size(w * 0.93f, h * 0.93f),
                cornerRadius = CornerRadius(corner * 0.88f, corner * 0.88f),
                style = Stroke(width = w * 0.025f)
            )
        }

        // 1. Emerald vertical architectural stem of "F" (rises smoothly during reveal)
        val stemP = (progress * 1.4f).coerceIn(0f, 1f)
        val stemBottom = h * 0.78f
        val stemTop = stemBottom - (h * 0.56f * stemP)
        val stemPath = Path().apply {
            moveTo(w * 0.27f, stemBottom)
            lineTo(w * 0.27f, stemTop)
            lineTo(w * 0.41f, stemTop)
            lineTo(w * 0.41f, stemBottom - h * 0.06f)
            lineTo(w * 0.27f, stemBottom)
            close()
        }
        drawPath(stemPath, color = emeraldColor)

        // 2. Champagne Gold top architectural lintel bar of "F"
        val topBarP = ((progress - 0.22f) / 0.55f).coerceIn(0f, 1f)
        if (topBarP > 0f) {
            val barEnd = w * (0.41f + 0.34f * topBarP)
            val topBar = Path().apply {
                moveTo(w * 0.27f, h * 0.22f)
                lineTo(barEnd, h * 0.22f)
                lineTo(barEnd - w * 0.05f, h * 0.34f)
                lineTo(w * 0.27f, h * 0.34f)
                close()
            }
            drawPath(topBar, color = goldColor)
        }

        // 3. Emerald precision crossbar of "F"
        val midBarP = ((progress - 0.45f) / 0.45f).coerceIn(0f, 1f)
        if (midBarP > 0f) {
            val midEnd = w * (0.41f + 0.25f * midBarP)
            val midBar = Path().apply {
                moveTo(w * 0.41f, h * 0.45f)
                lineTo(midEnd, h * 0.45f)
                lineTo(midEnd - w * 0.045f, h * 0.56f)
                lineTo(w * 0.41f, h * 0.56f)
                close()
            }
            drawPath(midBar, color = emeraldColor)
        }

        // 4. Precision Champagne Gold keystone diamond
        val diamondP = ((progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
        if (diamondP > 0f) {
            val r = w * 0.065f * diamondP
            val cx = w * 0.69f
            val cy = h * 0.69f
            val diamond = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r, cy)
                close()
            }
            drawPath(diamond, color = goldColor)
        }
    }
}

@Composable
fun AnimatedFinoraSymbol(
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    variant: BrandMarkVariant = BrandMarkVariant.DARK_SURFACE
) {
    val reducedMotion = LocalReducedMotion.current
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            progress.snapTo(1f)
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
            )
        }
    }

    FinoraSymbol(
        modifier = modifier,
        size = size,
        variant = variant,
        revealProgress = progress.value
    )
}

@Composable
fun FinoraWordmarkLockup(
    modifier: Modifier = Modifier,
    showTagline: Boolean = true,
    onDarkSurface: Boolean = false,
    iconSize: Dp = 36.dp
) {
    val extended = LocalAurevaColors.current
    val wordColor = if (onDarkSurface) AurevaPalette.WarmIvory else extended.textPrimary
    val taglineColor = if (onDarkSurface) AurevaPalette.ChampagneGold else extended.brandEmerald
    val markVariant = if (onDarkSurface || extended.isDark) BrandMarkVariant.DARK_SURFACE else BrandMarkVariant.PRIMARY

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FinoraSymbol(size = iconSize, variant = markVariant)
        Spacer(modifier = Modifier.width(AurevaSpacing.sm))
        Column {
            Text(
                text = BrandConfig.WORDMARK_UPPER,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.6.sp
                ),
                color = wordColor,
                maxLines = 1
            )
            if (showTagline) {
                Text(
                    text = BrandConfig.TAGLINE_EN.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.4.sp,
                        fontSize = 9.sp
                    ),
                    color = taglineColor,
                    maxLines = 1
                )
            }
        }
    }
}

// Backwards-compatible internal symbol aliases (renders FINORA monogram only)
@Composable
fun AurevaSymbol(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    variant: BrandMarkVariant = BrandMarkVariant.PRIMARY
) = FinoraSymbol(modifier = modifier, size = size, variant = variant)

@Composable
fun AurevaWordmarkLockup(
    modifier: Modifier = Modifier,
    showTagline: Boolean = true,
    onDarkSurface: Boolean = false,
    iconSize: Dp = 36.dp
) = FinoraWordmarkLockup(
    modifier = modifier,
    showTagline = showTagline,
    onDarkSurface = onDarkSurface,
    iconSize = iconSize
)
