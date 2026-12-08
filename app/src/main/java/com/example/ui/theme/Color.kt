package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.example.core.preferences.FinoraThemeFamily
import com.example.ui.tokens.FinoraThemeCatalog

/**
 * Generates an accessible Material 3 ColorScheme for all 15 FINORA theme families
 * in both Light and Dark mode (30 palettes total).
 */
fun finoraColorScheme(family: FinoraThemeFamily, isDark: Boolean): ColorScheme {
    val ext = FinoraThemeCatalog.extendedColors(family, isDark)
    return if (isDark) {
        darkColorScheme(
            primary = ext.brandEmerald,
            onPrimary = Color(0xFF0A0F0E),
            primaryContainer = ext.brandEmeraldContainer,
            onPrimaryContainer = ext.textPrimary,
            secondary = ext.brandGold,
            onSecondary = Color(0xFF161108),
            secondaryContainer = ext.elevatedSurface,
            onSecondaryContainer = ext.textPrimary,
            tertiary = ext.brandGold,
            onTertiary = Color(0xFF161108),
            tertiaryContainer = ext.brandGoldContainer,
            onTertiaryContainer = ext.brandGoldInk,
            background = ext.canvasBackground,
            onBackground = ext.textPrimary,
            surface = ext.cardSurface,
            onSurface = ext.textPrimary,
            surfaceVariant = ext.elevatedSurface,
            onSurfaceVariant = ext.textSecondary,
            outline = ext.subtleBorder,
            outlineVariant = ext.elevatedSurface,
            error = ext.destructive,
            onError = Color(0xFF2B0A0A),
            errorContainer = ext.destructiveContainer,
            onErrorContainer = ext.destructive
        )
    } else {
        lightColorScheme(
            primary = ext.brandEmerald,
            onPrimary = Color.White,
            primaryContainer = ext.brandEmeraldContainer,
            onPrimaryContainer = ext.textPrimary,
            secondary = ext.brandNavy,
            onSecondary = Color.White,
            secondaryContainer = ext.elevatedSurface,
            onSecondaryContainer = ext.textPrimary,
            tertiary = ext.brandGoldInk,
            onTertiary = Color.White,
            tertiaryContainer = ext.brandGoldContainer,
            onTertiaryContainer = ext.textPrimary,
            background = ext.canvasBackground,
            onBackground = ext.textPrimary,
            surface = ext.cardSurface,
            onSurface = ext.textPrimary,
            surfaceVariant = ext.elevatedSurface,
            onSurfaceVariant = ext.textSecondary,
            outline = ext.subtleBorder,
            outlineVariant = ext.elevatedSurface,
            error = ext.destructive,
            onError = Color.White,
            errorContainer = ext.destructiveContainer,
            onErrorContainer = ext.destructive
        )
    }
}

val AurevaLightColorScheme = finoraColorScheme(FinoraThemeFamily.EMERALD_PRESTIGE, isDark = false)
val AurevaDarkColorScheme = finoraColorScheme(FinoraThemeFamily.EMERALD_PRESTIGE, isDark = true)
