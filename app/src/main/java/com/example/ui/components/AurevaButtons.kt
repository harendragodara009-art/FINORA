package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaIconSize
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

enum class AurevaButtonVariant {
    PRIMARY,
    SECONDARY,
    OUTLINE,
    GHOST,
    DESTRUCTIVE
}

enum class AurevaButtonSize {
    SMALL,
    MEDIUM,
    LARGE
}

/**
 * Unified FINORA button system across all 5 variants (Primary, Secondary tonal,
 * Outline, Ghost, Destructive) with >=48dp touch targets, balanced padding so labels
 * never clip, reduced-motion-aware spring press animation, and subtle tactile haptic
 * without noisy tap-sound spam (preserving crisp audio for semantic actions).
 */
@Composable
fun AurevaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AurevaButtonVariant = AurevaButtonVariant.PRIMARY,
    size: AurevaButtonSize = AurevaButtonSize.MEDIUM,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    playTapSound: Boolean = false,
    testTag: String? = null
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val feedback = LocalFinoraFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val targetScale = if (isPressed && enabled && !loading && !reducedMotion) 0.97f else 1f
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(stiffness = 620f, dampingRatio = 0.74f),
        label = "button_press_scale"
    )

    val minHeight = when (size) {
        AurevaButtonSize.SMALL -> AurevaControlSize.buttonSmallHeight
        AurevaButtonSize.MEDIUM -> AurevaControlSize.buttonMediumHeight
        AurevaButtonSize.LARGE -> AurevaControlSize.buttonLargeHeight
    }
    val horizontalPadding = when (size) {
        AurevaButtonSize.SMALL -> 14.dp
        AurevaButtonSize.MEDIUM -> 18.dp
        AurevaButtonSize.LARGE -> 22.dp
    }
    val shape = RoundedCornerShape(AurevaRadii.md)
    val baseModifier = modifier
        .scale(animatedScale)
        .heightIn(min = minHeight)
        .let { if (testTag != null) it.testTag(testTag) else it }
    val isInteractive = enabled && !loading
    val wrappedOnClick: () -> Unit = {
        if (playTapSound) {
            feedback.trigger(FinoraFeedbackEvent.TAP)
        } else if (feedback.hapticsEnabled) {
            feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
        }
        onClick()
    }

    val contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = AurevaSpacing.xs)

    @Composable
    fun ButtonLabelContent(spinnerColor: Color) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = spinnerColor
                )
                Spacer(modifier = Modifier.width(AurevaSpacing.xs))
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(AurevaIconSize.sm)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (!loading && trailingIcon != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(AurevaIconSize.sm)
                )
            }
        }
    }

    when (variant) {
        AurevaButtonVariant.PRIMARY -> {
            Button(
                onClick = wrappedOnClick,
                enabled = isInteractive,
                modifier = baseModifier,
                shape = shape,
                contentPadding = contentPadding,
                interactionSource = interactionSource,
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.brandEmerald,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = extended.brandEmerald.copy(alpha = 0.35f),
                    disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f)
                )
            ) {
                ButtonLabelContent(MaterialTheme.colorScheme.onPrimary)
            }
        }

        AurevaButtonVariant.SECONDARY -> {
            Button(
                onClick = wrappedOnClick,
                enabled = isInteractive,
                modifier = baseModifier,
                shape = shape,
                contentPadding = contentPadding,
                interactionSource = interactionSource,
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.brandEmeraldContainer,
                    contentColor = extended.textPrimary,
                    disabledContainerColor = extended.elevatedSurface.copy(alpha = 0.5f),
                    disabledContentColor = extended.textMuted
                )
            ) {
                ButtonLabelContent(extended.textPrimary)
            }
        }

        AurevaButtonVariant.OUTLINE -> {
            OutlinedButton(
                onClick = wrappedOnClick,
                enabled = isInteractive,
                modifier = baseModifier,
                shape = shape,
                contentPadding = contentPadding,
                interactionSource = interactionSource,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isInteractive) extended.subtleBorder else extended.subtleBorder.copy(alpha = 0.45f)
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = extended.textPrimary,
                    disabledContentColor = extended.textMuted
                )
            ) {
                ButtonLabelContent(extended.textPrimary)
            }
        }

        AurevaButtonVariant.GHOST -> {
            TextButton(
                onClick = wrappedOnClick,
                enabled = isInteractive,
                modifier = baseModifier,
                shape = shape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                interactionSource = interactionSource,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = extended.brandEmerald,
                    disabledContentColor = extended.textMuted
                )
            ) {
                ButtonLabelContent(extended.brandEmerald)
            }
        }

        AurevaButtonVariant.DESTRUCTIVE -> {
            Button(
                onClick = wrappedOnClick,
                enabled = isInteractive,
                modifier = baseModifier,
                shape = shape,
                contentPadding = contentPadding,
                interactionSource = interactionSource,
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.destructive,
                    contentColor = MaterialTheme.colorScheme.onError,
                    disabledContainerColor = extended.destructive.copy(alpha = 0.35f),
                    disabledContentColor = MaterialTheme.colorScheme.onError.copy(alpha = 0.7f)
                )
            ) {
                ButtonLabelContent(MaterialTheme.colorScheme.onError)
            }
        }
    }
}
