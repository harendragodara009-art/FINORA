package com.example.ui.screens.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.example.ui.icons.Backspace
import androidx.compose.material.icons.rounded.CheckCircle
import com.example.ui.icons.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import com.example.ui.icons.SaveAlt
import com.example.ui.icons.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.feedback.FinoraFeedbackEvent
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.security.FinoraPinCrypto
import com.example.ui.components.AurevaButton
import com.example.ui.components.AurevaButtonSize
import com.example.ui.components.AurevaButtonVariant
import com.example.ui.components.BrandMarkVariant
import com.example.ui.components.FinoraSymbol
import com.example.ui.components.NoticeBanner
import com.example.ui.components.StatusPillTone
import com.example.ui.tokens.AurevaControlSize
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.AurevaRadii
import com.example.ui.tokens.AurevaSpacing
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

/**
 * Banking-grade atmospheric gradient canvas with subtle radial depth for FINORA security surfaces.
 * Automatically adapts to all 15 FINORA theme families across both Dark and Light modes.
 */
@Composable
fun FinoraLockScreenBackdrop(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val extended = LocalAurevaColors.current
    val baseBg = extended.canvasBackground
    val surfaceBg = extended.cardSurface
    val emerald = extended.brandEmerald
    val gold = extended.brandGold
    val isDark = extended.isDark

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(
                            baseBg,
                            emerald.copy(alpha = 0.14f).compositeOverSafe(baseBg),
                            baseBg
                        )
                    } else {
                        listOf(
                            surfaceBg,
                            baseBg,
                            emerald.copy(alpha = 0.06f).compositeOverSafe(baseBg)
                        )
                    }
                )
            )
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            emerald.copy(alpha = if (isDark) 0.22f else 0.12f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.14f),
                        radius = size.minDimension * 0.72f
                    ),
                    radius = size.minDimension * 0.72f,
                    center = Offset(size.width * 0.5f, size.height * 0.14f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            gold.copy(alpha = if (isDark) 0.12f else 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.86f),
                        radius = size.minDimension * 0.55f
                    ),
                    radius = size.minDimension * 0.55f,
                    center = Offset(size.width * 0.88f, size.height * 0.86f)
                )
            },
        contentAlignment = contentAlignment,
        content = content
    )
}

private fun Color.compositeOverSafe(background: Color): Color {
    val fgA = alpha
    val bgA = background.alpha
    val outA = fgA + bgA * (1f - fgA)
    if (outA <= 0f) return Color.Transparent
    return Color(
        red = (red * fgA + background.red * bgA * (1f - fgA)) / outA,
        green = (green * fgA + background.green * bgA * (1f - fgA)) / outA,
        blue = (blue * fgA + background.blue * bgA * (1f - fgA)) / outA,
        alpha = outA
    )
}

/**
 * Elevated FINORA private-banking vault emblem with crisp brand badge.
 */
@Composable
fun FinoraLockBrandHeader(
    badgeLabel: String = "FINORA VAULT",
    modifier: Modifier = Modifier
) {
    val extended = LocalAurevaColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = extended.cardSurface.copy(alpha = if (extended.isDark) 0.85f else 0.96f),
            border = BorderStroke(
                width = 1.5.dp,
                brush = Brush.linearGradient(
                    listOf(
                        extended.brandEmerald.copy(alpha = 0.70f),
                        extended.brandGold.copy(alpha = 0.55f)
                    )
                )
            ),
            shadowElevation = if (extended.isDark) 0.dp else 4.dp,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                FinoraSymbol(
                    size = 44.dp,
                    variant = if (extended.isDark) BrandMarkVariant.DARK_SURFACE else BrandMarkVariant.PRIMARY
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(AurevaRadii.pill),
            color = extended.brandEmeraldContainer.copy(alpha = if (extended.isDark) 0.85f else 0.92f),
            border = BorderStroke(1.dp, extended.brandEmerald.copy(alpha = 0.30f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = extended.brandEmerald,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    ),
                    color = extended.brandEmerald
                )
            }
        }
    }
}

/**
 * Reusable banking-grade animated PIN dots indicator.
 * Features spring dot expansion, subtle outer ring glow, error shake animation,
 * fixed vertical height (zero layout jump), and high contrast across Light & Dark themes.
 */
@Composable
fun FinoraPinIndicatorDots(
    enteredLength: Int,
    hasError: Boolean = false,
    errorShakeKey: Int = 0,
    maxLength: Int = 6,
    modifier: Modifier = Modifier,
    testTag: String = "app_lock_pin_dots"
) {
    val extended = LocalAurevaColors.current
    val reducedMotion = LocalReducedMotion.current
    val visibleSlots = maxOf(4, enteredLength).coerceAtMost(maxLength)
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(errorShakeKey) {
        if (errorShakeKey > 0 && !reducedMotion) {
            val offsets = listOf(-16f, 16f, -12f, 12f, -6f, 6f, 0f)
            offsets.forEach { target ->
                shakeOffset.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 38, easing = FastOutSlowInEasing)
                )
            }
        } else {
            shakeOffset.snapTo(0f)
        }
    }

    Surface(
        shape = RoundedCornerShape(AurevaRadii.pill),
        color = extended.cardSurface.copy(alpha = if (extended.isDark) 0.72f else 0.90f),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                hasError -> extended.destructive.copy(alpha = 0.65f)
                enteredLength > 0 -> extended.brandEmerald.copy(alpha = 0.40f)
                else -> extended.subtleBorder
            }
        ),
        modifier = modifier
            .height(48.dp)
            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
            .semantics {
                contentDescription = "$enteredLength of $visibleSlots PIN digits entered"
            }
            .testTag(testTag)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            for (i in 0 until visibleSlots) {
                val filled = i < enteredLength
                val dotSize by animateDpAsState(
                    targetValue = if (filled) 16.dp else 12.dp,
                    animationSpec = if (reducedMotion) {
                        tween(0)
                    } else {
                        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
                    },
                    label = "pin_dot_size_$i"
                )
                val fillColor by animateColorAsState(
                    targetValue = when {
                        hasError -> extended.destructive
                        filled -> extended.brandEmerald
                        else -> Color.Transparent
                    },
                    animationSpec = tween(durationMillis = AurevaMotion.duration(130, reducedMotion)),
                    label = "pin_dot_color_$i"
                )
                val borderColor by animateColorAsState(
                    targetValue = when {
                        hasError -> extended.destructive
                        filled -> extended.brandEmerald
                        else -> extended.textMuted.copy(alpha = 0.55f)
                    },
                    animationSpec = tween(durationMillis = AurevaMotion.duration(130, reducedMotion)),
                    label = "pin_dot_border_$i"
                )
                Box(
                    modifier = Modifier.size(22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (filled && !hasError) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(extended.brandEmerald.copy(alpha = 0.18f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(fillColor)
                            .border(width = 2.dp, color = borderColor, shape = CircleShape)
                    )
                }
            }
        }
    }
}

private val KEYPAD_ALPHA_SUBLABELS = mapOf(
    "2" to "ABC",
    "3" to "DEF",
    "4" to "GHI",
    "5" to "JKL",
    "6" to "MNO",
    "7" to "PQRS",
    "8" to "TUV",
    "9" to "WXYZ"
)

/**
 * Responsive, tactile banking-grade numeric keypad with smooth spring press animation,
 * generous 48dp+ accessible touch targets across compact and tablet displays, subtle haptics,
 * Clear and Backspace actions, and zero layout jitter.
 */
@Composable
fun FinoraNumericKeypad(
    enabled: Boolean,
    onDigit: (String) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    keyTagPrefix: String = "pin_key_"
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val keypadRows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("CLR", "0", "DEL")
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 336.dp),
        contentAlignment = Alignment.Center
    ) {
        val horizontalGap = if (maxWidth < 290.dp) 10.dp else 14.dp
        val verticalGap = if (maxWidth < 290.dp) 10.dp else 12.dp
        val keyWidth = ((maxWidth - horizontalGap * 2) / 3f).coerceIn(72.dp, 96.dp)
        val keyHeight = if (maxWidth < 290.dp) 54.dp else 62.dp

        Column(
            verticalArrangement = Arrangement.spacedBy(verticalGap),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            keypadRows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(horizontalGap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { key ->
                        val isUtility = key == "CLR" || key == "DEL"
                        val interactionSource = remember(key) { MutableInteractionSource() }
                        val pressed by interactionSource.collectIsPressedAsState()
                        val pressScale by animateFloatAsState(
                            targetValue = if (pressed && enabled && !reducedMotion) 0.93f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessHigh
                            ),
                            label = "keypad_scale_$key"
                        )
                        val keyBg by animateColorAsState(
                            targetValue = when {
                                !enabled -> extended.elevatedSurface.copy(alpha = 0.55f)
                                pressed -> extended.brandEmeraldContainer
                                isUtility -> extended.elevatedSurface.copy(alpha = if (extended.isDark) 0.80f else 0.92f)
                                else -> extended.cardSurface.copy(alpha = if (extended.isDark) 0.92f else 0.98f)
                            },
                            animationSpec = tween(durationMillis = AurevaMotion.duration(90, reducedMotion)),
                            label = "keypad_bg_$key"
                        )
                        val keyBorderColor by animateColorAsState(
                            targetValue = when {
                                !enabled -> extended.subtleBorder.copy(alpha = 0.40f)
                                pressed -> extended.brandEmerald.copy(alpha = 0.65f)
                                else -> extended.subtleBorder
                            },
                            animationSpec = tween(durationMillis = AurevaMotion.duration(90, reducedMotion)),
                            label = "keypad_border_$key"
                        )

                        Surface(
                            onClick = {
                                feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                                when (key) {
                                    "CLR" -> onClear()
                                    "DEL" -> onDelete()
                                    else -> onDigit(key)
                                }
                            },
                            enabled = enabled,
                            interactionSource = interactionSource,
                            modifier = Modifier
                                .size(width = keyWidth, height = keyHeight)
                                .scale(pressScale)
                                .semantics {
                                    contentDescription = when (key) {
                                        "CLR" -> "Clear PIN"
                                        "DEL" -> "Delete last PIN digit"
                                        else -> "PIN digit $key"
                                    }
                                }
                                .testTag("$keyTagPrefix$key"),
                            color = keyBg,
                            shape = RoundedCornerShape(AurevaRadii.xl),
                            border = BorderStroke(width = 1.dp, color = keyBorderColor),
                            shadowElevation = if (isUtility || extended.isDark || !enabled) 0.dp else 2.dp
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when (key) {
                                    "DEL" -> Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = null,
                                        tint = if (enabled) extended.textPrimary else extended.textMuted,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    "CLR" -> Text(
                                        text = "Clear",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (enabled) extended.textSecondary else extended.textMuted
                                    )
                                    else -> Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = key,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 23.sp,
                                                lineHeight = 25.sp
                                            ),
                                            color = if (enabled) extended.textPrimary else extended.textMuted
                                        )
                                        val alphaLabel = KEYPAD_ALPHA_SUBLABELS[key]
                                        if (alphaLabel != null) {
                                            Text(
                                                text = alphaLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 9.sp,
                                                    letterSpacing = 1.1.sp,
                                                    lineHeight = 10.sp
                                                ),
                                                color = if (enabled) extended.textMuted else extended.textMuted.copy(alpha = 0.5f)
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

enum class FinoraPinWizardMode {
    CREATE,
    CHANGE,
    DISABLE,
    RECOVERY_RESET
}

/**
 * Full-screen banking-style PIN wizard supporting Create, Mandatory Biometric Fallback Setup,
 * Change, Disable, and Post-Recovery Reset. Enforces 2-step confirmation ("Create your PIN" ->
 * "Confirm your PIN"), validates PIN strength, and masks all digits with zero plaintext logging.
 */
@Composable
fun FinoraBankingPinWizard(
    mode: FinoraPinWizardMode,
    errorMessage: String? = null,
    loading: Boolean = false,
    onBack: () -> Unit,
    onSubmitCreateOrReset: (newPin: String, confirmPin: String) -> Unit = { _, _ -> },
    onSubmitChange: (currentPin: String, newPin: String, confirmPin: String) -> Unit = { _, _, _ -> },
    onSubmitDisable: (currentPin: String) -> Unit = {},
    stepBadgeText: String? = null,
    customCreateSubtitle: String? = null,
    testTag: String = "finora_banking_pin_wizard"
) {
    val extended = LocalAurevaColors.current
    val feedback = LocalFinoraFeedback.current
    val reducedMotion = LocalReducedMotion.current

    var step by remember(mode) { mutableStateOf(0) }
    var currentPinCaptured by remember(mode) { mutableStateOf("") }
    var firstNewPinCaptured by remember(mode) { mutableStateOf("") }
    var activeInput by remember(mode, step) { mutableStateOf("") }
    var localError by remember(mode) { mutableStateOf<String?>(null) }
    var errorShakeCounter by remember(mode) { mutableStateOf(0) }
    val scrollState = rememberScrollState()

    LaunchedEffect(mode, step) {
        scrollState.scrollTo(0)
    }

    val displayedError = localError ?: errorMessage
    LaunchedEffect(displayedError) {
        if (!displayedError.isNullOrBlank()) {
            errorShakeCounter += 1
        }
    }

    val heading = when (mode) {
        FinoraPinWizardMode.CREATE -> if (step == 0) "Create your PIN" else "Confirm your PIN"
        FinoraPinWizardMode.RECOVERY_RESET -> if (step == 0) "Create your new PIN" else "Confirm your new PIN"
        FinoraPinWizardMode.CHANGE -> when (step) {
            0 -> "Enter your current PIN"
            1 -> "Create your new PIN"
            else -> "Confirm your new PIN"
        }
        FinoraPinWizardMode.DISABLE -> "Enter your current PIN"
    }

    val subtitle = when (mode) {
        FinoraPinWizardMode.CREATE -> if (step == 0) {
            customCreateSubtitle ?: "Choose a 4 to 6 digit FINORA PIN to protect your accounts and balances."
        } else {
            "Re-enter the same PIN to confirm your backup lock."
        }
        FinoraPinWizardMode.RECOVERY_RESET -> if (step == 0) {
            "Your identity is verified and your financial data is untouched. Choose a new 4 to 6 digit PIN."
        } else {
            "Re-enter your new PIN to complete recovery."
        }
        FinoraPinWizardMode.CHANGE -> when (step) {
            0 -> "Verify your existing FINORA PIN before setting a new one."
            1 -> "Choose a new 4 to 6 digit PIN."
            else -> "Re-enter your new PIN to confirm."
        }
        FinoraPinWizardMode.DISABLE -> "Enter your current PIN to turn off FINORA PIN Lock."
    }

    val primaryButtonLabel = when (mode) {
        FinoraPinWizardMode.CREATE -> if (step == 0) "Continue" else "Save PIN"
        FinoraPinWizardMode.RECOVERY_RESET -> if (step == 0) "Continue" else "Save New PIN"
        FinoraPinWizardMode.CHANGE -> when (step) {
            0 -> "Continue"
            1 -> "Continue"
            else -> "Update PIN"
        }
        FinoraPinWizardMode.DISABLE -> "Confirm & Disable PIN"
    }

    fun handlePrimaryAction() {
        localError = null
        when (mode) {
            FinoraPinWizardMode.CREATE, FinoraPinWizardMode.RECOVERY_RESET -> {
                if (step == 0) {
                    val formatErr = FinoraPinCrypto.validateNewPinFormat(activeInput)
                    if (formatErr != null) {
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                        localError = formatErr
                        return
                    }
                    firstNewPinCaptured = activeInput
                    activeInput = ""
                    step = 1
                } else {
                    if (activeInput != firstNewPinCaptured) {
                        feedback.trigger(FinoraFeedbackEvent.ERROR)
                        localError = "PIN entries do not match. Re-enter to confirm."
                        activeInput = ""
                        return
                    }
                    onSubmitCreateOrReset(firstNewPinCaptured, activeInput)
                }
            }
            FinoraPinWizardMode.CHANGE -> {
                when (step) {
                    0 -> {
                        if (activeInput.length < 4) {
                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                            localError = "Enter your 4 to 6 digit current PIN."
                            return
                        }
                        currentPinCaptured = activeInput
                        activeInput = ""
                        step = 1
                    }
                    1 -> {
                        val formatErr = FinoraPinCrypto.validateNewPinFormat(activeInput)
                        if (formatErr != null) {
                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                            localError = formatErr
                            return
                        }
                        firstNewPinCaptured = activeInput
                        activeInput = ""
                        step = 2
                    }
                    else -> {
                        if (activeInput != firstNewPinCaptured) {
                            feedback.trigger(FinoraFeedbackEvent.ERROR)
                            localError = "New PIN entries do not match. Re-enter to confirm."
                            activeInput = ""
                            return
                        }
                        onSubmitChange(currentPinCaptured, firstNewPinCaptured, activeInput)
                    }
                }
            }
            FinoraPinWizardMode.DISABLE -> {
                if (activeInput.length < 4) {
                    feedback.trigger(FinoraFeedbackEvent.ERROR)
                    localError = "Enter your 4 to 6 digit current PIN."
                    return
                }
                onSubmitDisable(activeInput)
            }
        }
    }

    FinoraLockScreenBackdrop(
        modifier = Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (step > 0) {
                            localError = null
                            activeInput = ""
                            step -= 1
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier
                        .size(AurevaControlSize.minTouchTarget)
                        .testTag("${testTag}_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = extended.textPrimary
                    )
                }
                Surface(
                    shape = RoundedCornerShape(AurevaRadii.pill),
                    color = extended.brandEmeraldContainer,
                    border = BorderStroke(1.dp, extended.brandEmerald.copy(alpha = 0.30f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = extended.brandEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stepBadgeText ?: "FINORA SECURITY",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = extended.brandEmerald
                        )
                    }
                }
                Spacer(modifier = Modifier.size(AurevaControlSize.minTouchTarget))
            }

            FinoraLockBrandHeader(badgeLabel = "ENCRYPTED KEYSTORE VAULT")

            AnimatedContent(
                targetState = Pair(heading, subtitle),
                transitionSpec = {
                    val dur = AurevaMotion.duration(180, reducedMotion)
                    fadeIn(tween(dur)) togetherWith fadeOut(tween(dur))
                },
                label = "pin_wizard_heading_transition"
            ) { (h, sub) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = h,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = extended.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("${testTag}_heading")
                    )
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (!displayedError.isNullOrBlank()) {
                NoticeBanner(
                    title = "Check PIN",
                    message = displayedError,
                    icon = Icons.Rounded.Warning,
                    tone = StatusPillTone.DESTRUCTIVE,
                    modifier = Modifier.testTag("${testTag}_error_banner")
                )
            }

            FinoraPinIndicatorDots(
                enteredLength = activeInput.length,
                hasError = !displayedError.isNullOrBlank(),
                errorShakeKey = errorShakeCounter,
                testTag = "${testTag}_dots"
            )

            FinoraNumericKeypad(
                enabled = !loading,
                onDigit = { digit ->
                    localError = null
                    if (activeInput.length < 6) activeInput += digit
                },
                onDelete = {
                    localError = null
                    if (activeInput.isNotEmpty()) activeInput = activeInput.dropLast(1)
                },
                onClear = {
                    localError = null
                    activeInput = ""
                },
                keyTagPrefix = "wizard_pin_key_"
            )

            AurevaButton(
                text = primaryButtonLabel,
                onClick = { handlePrimaryAction() },
                enabled = activeInput.length >= 4 && !loading,
                loading = loading,
                variant = if (mode == FinoraPinWizardMode.DISABLE) AurevaButtonVariant.DESTRUCTIVE else AurevaButtonVariant.PRIMARY,
                size = AurevaButtonSize.LARGE,
                modifier = Modifier.fillMaxWidth(),
                testTag = "${testTag}_confirm_button"
            )
        }
    }
}

/**
 * One-time cryptographic Recovery Code presentation screen shown immediately after
 * creating, changing, or recovering a FINORA App PIN.
 * - Offers Copy (marked sensitive on Android 13+) and Save (via zero-permission SAF document export).
 * - Requires explicit user confirmation checkbox before proceeding.
 * - Never logs, uploads, or re-displays plaintext after completion.
 */
@Composable
fun FinoraRecoveryCodeOneTimeScreen(
    recoveryCode: String,
    title: String = "Save Your PIN Recovery Code",
    subtitle: String = "This one-time cryptographic code lets you reset a forgotten PIN without deleting any financial data. Store it in a safe password manager or written vault—FINORA only stores its salted hash and cannot show it again.",
    confirmLabel: String = "I've Saved My Recovery Code",
    stepBadgeText: String? = null,
    onConfirmed: () -> Unit,
    testTag: String = "finora_recovery_code_screen"
) {
    val extended = LocalAurevaColors.current
    val context = LocalContext.current
    val feedback = LocalFinoraFeedback.current
    var copied by remember { mutableStateOf(false) }
    var savedFile by remember { mutableStateOf(false) }
    var saveStatusMessage by remember { mutableStateOf<String?>(null) }
    var confirmedStored by remember { mutableStateOf(false) }

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    val content = buildString {
                        appendLine("FINORA — One-Time PIN Recovery Code")
                        appendLine("===================================")
                        appendLine()
                        appendLine("Recovery Code: $recoveryCode")
                        appendLine()
                        appendLine("Store this code securely offline or in a trusted password manager.")
                        appendLine("FINORA only stores its encrypted salted hash and cannot display this code again.")
                    }
                    out.write(content.toByteArray(StandardCharsets.UTF_8))
                }
            }.onSuccess {
                savedFile = true
                saveStatusMessage = "Recovery code file saved securely to your chosen location."
                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
            }.onFailure {
                saveStatusMessage = "Could not save file. You can copy or write down the code above."
                feedback.trigger(FinoraFeedbackEvent.ERROR)
            }
        }
    }

    FinoraLockScreenBackdrop(
        modifier = Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = AurevaSpacing.lg, vertical = AurevaSpacing.md)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AurevaSpacing.md)
        ) {
            if (!stepBadgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(AurevaRadii.pill),
                    color = extended.brandEmeraldContainer,
                    border = BorderStroke(1.dp, extended.brandEmerald.copy(alpha = 0.30f))
                ) {
                    Text(
                        text = stepBadgeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = extended.brandEmerald,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(extended.brandEmeraldContainer)
                    .border(1.5.dp, extended.brandEmerald.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = extended.brandEmerald,
                    modifier = Modifier.size(34.dp)
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = extended.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textSecondary,
                textAlign = TextAlign.Center
            )

            Surface(
                shape = RoundedCornerShape(AurevaRadii.lg),
                color = extended.cardSurface,
                border = BorderStroke(1.5.dp, extended.brandEmerald.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(AurevaSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "ONE-TIME CRYPTOGRAPHIC RECOVERY CODE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp
                        ),
                        color = extended.brandEmerald
                    )
                    Text(
                        text = recoveryCode,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp
                        ),
                        color = extended.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("${testTag}_code_value")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AurevaSpacing.sm)
                    ) {
                        AurevaButton(
                            text = if (copied) "Copied" else "Copy Code",
                            onClick = {
                                val clipMgr = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = ClipData.newPlainText("FINORA Recovery Code", recoveryCode).apply {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        description.extras = PersistableBundle().apply {
                                            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                        }
                                    }
                                }
                                clipMgr?.setPrimaryClip(clip)
                                copied = true
                                feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                            modifier = Modifier.weight(1f),
                            testTag = "${testTag}_copy_button"
                        )
                        AurevaButton(
                            text = if (savedFile) "Saved" else "Save File",
                            onClick = {
                                feedback.playHapticOnly(FinoraFeedbackEvent.TAP)
                                saveFileLauncher.launch("FINORA-Recovery-Code.txt")
                            },
                            variant = AurevaButtonVariant.OUTLINE,
                            size = AurevaButtonSize.SMALL,
                            leadingIcon = if (savedFile) Icons.Rounded.CheckCircle else Icons.Rounded.SaveAlt,
                            modifier = Modifier.weight(1f),
                            testTag = "${testTag}_save_button"
                        )
                    }
                    if (!saveStatusMessage.isNullOrBlank()) {
                        Text(
                            text = saveStatusMessage.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = extended.brandEmerald,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(AurevaRadii.md),
                color = extended.cardSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (confirmedStored) extended.brandEmerald.copy(alpha = 0.55f) else extended.subtleBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AurevaRadii.md))
                    .clickable(role = Role.Checkbox) {
                        feedback.playHapticOnly(FinoraFeedbackEvent.SELECTION)
                        confirmedStored = !confirmedStored
                    }
                    .testTag("${testTag}_confirm_checkbox")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AurevaSpacing.sm, vertical = AurevaSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = confirmedStored,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = extended.brandEmerald,
                            checkmarkColor = Color.White,
                            uncheckedColor = extended.textMuted
                        )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "I have safely stored this recovery code and understand FINORA will not show it again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textPrimary
                    )
                }
            }

            NoticeBanner(
                title = "Your financial data is always protected",
                message = "If you ever forget your PIN, you can verify your signed-in Google or Email account or use this code to create a new PIN without deleting any cloud records.",
                icon = Icons.Rounded.CheckCircle,
                tone = StatusPillTone.EMERALD
            )

            AurevaButton(
                text = confirmLabel,
                onClick = {
                    feedback.trigger(FinoraFeedbackEvent.SAVE_SUCCESS)
                    onConfirmed()
                },
                enabled = confirmedStored,
                variant = AurevaButtonVariant.PRIMARY,
                size = AurevaButtonSize.LARGE,
                modifier = Modifier.fillMaxWidth(),
                testTag = "${testTag}_done_button"
            )
        }
    }
}
