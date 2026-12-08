package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowInsetsControllerCompat
import com.example.core.feedback.AndroidFinoraFeedbackController
import com.example.core.feedback.LocalFinoraFeedback
import com.example.core.localization.AppLanguage
import com.example.core.localization.AppStrings
import com.example.core.localization.LocalAppStrings
import com.example.core.preferences.FinoraThemeFamily
import com.example.core.preferences.ThemeMode
import com.example.ui.tokens.AurevaMotion
import com.example.ui.tokens.FinoraThemeCatalog
import com.example.ui.tokens.LocalAurevaColors
import com.example.ui.tokens.LocalReducedMotion

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AurevaTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    language: AppLanguage = AppLanguage.ENGLISH,
    reducedMotion: Boolean = false,
    themeFamily: FinoraThemeFamily = FinoraThemeFamily.EMERALD_PRESTIGE,
    soundEffectsEnabled: Boolean = true,
    soundVolume: Float = 0.85f,
    hapticFeedbackEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val hostView = LocalView.current
    val feedbackController = remember(context) {
        AndroidFinoraFeedbackController(
            context = context,
            soundEnabled = soundEffectsEnabled,
            soundVolume = soundVolume,
            hapticsEnabled = hapticFeedbackEnabled
        )
    }

    SideEffect {
        feedbackController.soundEnabled = soundEffectsEnabled
        feedbackController.soundVolume = soundVolume
        feedbackController.hapticsEnabled = hapticFeedbackEnabled
        feedbackController.attachHostView(hostView)
        if (!hostView.isInEditMode) {
            context.findActivity()?.window?.let { window ->
                WindowInsetsControllerCompat(window, hostView).apply {
                    isAppearanceLightStatusBars = !useDarkTheme
                    isAppearanceLightNavigationBars = !useDarkTheme
                }
            }
        }
    }

    DisposableEffect(feedbackController) {
        onDispose {
            feedbackController.release()
        }
    }

    val rawExtended = remember(themeFamily, useDarkTheme) {
        FinoraThemeCatalog.extendedColors(themeFamily, useDarkTheme)
    }
    val animDuration = AurevaMotion.duration(240, reducedMotion)
    val animatedCanvas by animateColorAsState(rawExtended.canvasBackground, tween(animDuration), label = "theme_canvas")
    val animatedCard by animateColorAsState(rawExtended.cardSurface, tween(animDuration), label = "theme_card")
    val animatedElevated by animateColorAsState(rawExtended.elevatedSurface, tween(animDuration), label = "theme_elevated")
    val animatedBorder by animateColorAsState(rawExtended.subtleBorder, tween(animDuration), label = "theme_border")
    val animatedPrimary by animateColorAsState(rawExtended.brandEmerald, tween(animDuration), label = "theme_primary")
    val animatedPrimaryContainer by animateColorAsState(rawExtended.brandEmeraldContainer, tween(animDuration), label = "theme_primary_container")
    val animatedAccent by animateColorAsState(rawExtended.brandGold, tween(animDuration), label = "theme_accent")
    val animatedHeroStart by animateColorAsState(rawExtended.heroStart, tween(animDuration), label = "theme_hero_start")
    val animatedHeroEnd by animateColorAsState(rawExtended.heroEnd, tween(animDuration), label = "theme_hero_end")
    val animatedNavBar by animateColorAsState(rawExtended.navBarSurface, tween(animDuration), label = "theme_nav_bar")
    val animatedNavIndicator by animateColorAsState(rawExtended.navIndicator, tween(animDuration), label = "theme_nav_indicator")

    val extendedColors = rawExtended.copy(
        canvasBackground = animatedCanvas,
        cardSurface = animatedCard,
        elevatedSurface = animatedElevated,
        subtleBorder = animatedBorder,
        brandEmerald = animatedPrimary,
        brandEmeraldContainer = animatedPrimaryContainer,
        brandGold = animatedAccent,
        heroStart = animatedHeroStart,
        heroEnd = animatedHeroEnd,
        navBarSurface = animatedNavBar,
        navIndicator = animatedNavIndicator
    )

    val colorScheme = remember(themeFamily, useDarkTheme) {
        finoraColorScheme(themeFamily, useDarkTheme)
    }
    val typography = remember(language) {
        finoraTypography(language)
    }
    val strings = remember(language) { AppStrings(language) }

    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalAurevaColors provides extendedColors,
        LocalAppStrings provides strings,
        LocalReducedMotion provides reducedMotion,
        LocalFinoraFeedback provides feedbackController
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = AurevaShapes,
            content = content
        )
    }
}
