package com.example.ui.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.preferences.FinoraThemeFamily

/**
 * Centralized FINORA Luxury Consumer Fintech Design Tokens.
 * Powers 15 complete, color-graded Light & Dark theme families (30 palettes)
 * alongside consistent spacing, radii, typography, icon, divider, and elevation scales.
 */
object AurevaPalette {
    // Core Brand Tokens
    val MidnightNavy = Color(0xFF0E1726)
    val DeepNavy = Color(0xFF152238)
    val ElevatedNavy = Color(0xFF1E304D)
    val Emerald = Color(0xFF057A55)
    val EmeraldBright = Color(0xFF34D399)
    val EmeraldSoftLight = Color(0xFFE3F7EF)
    val EmeraldSoftDark = Color(0xFF0E382D)
    val ChampagneGold = Color(0xFFD4A853)
    val ChampagneGoldDeep = Color(0xFF8C621B)
    val ChampagneSoftLight = Color(0xFFFAF1DE)
    val ChampagneSoftDark = Color(0xFF362B19)
    val WarmIvory = Color(0xFFFAF8F3)
    val WarmSand = Color(0xFFF1ECE1)
    val PureWhite = Color(0xFFFFFFFF)

    // Ink & Neutral Hierarchy
    val InkPrimaryLight = Color(0xFF0F172A)
    val InkSecondaryLight = Color(0xFF475569)
    val InkMutedLight = Color(0xFF64748B)
    val BorderLight = Color(0xFFE3DEC8)

    val InkPrimaryDark = Color(0xFFF8FAFC)
    val InkSecondaryDark = Color(0xFFCBD5E1)
    val InkMutedDark = Color(0xFF94A3B8)
    val BorderDark = Color(0xFF283A56)

    // Semantic Status (High Contrast AA+)
    val SuccessLight = Color(0xFF047857)
    val SuccessDark = Color(0xFF34D399)
    val WarningLight = Color(0xFFB45309)
    val WarningDark = Color(0xFFFBBF24)
    val DestructiveLight = Color(0xFFDC2626)
    val DestructiveDark = Color(0xFFF87171)
    val DestructiveSoftLight = Color(0xFFFEF2F2)
    val DestructiveSoftDark = Color(0xFF3F1D24)

    // Vibrant Consumer Section Accents (Flipkart / Myntra-inspired differentiated identity)
    val AccentBlue = Color(0xFF1D4ED8)
    val AccentBlueSoft = Color(0xFFDBEAFE)
    val AccentOrange = Color(0xFFC2410C)
    val AccentOrangeSoft = Color(0xFFFFEDD5)
    val AccentPurple = Color(0xFF7C3AED)
    val AccentPurpleSoft = Color(0xFFEDE9FE)
    val AccentTeal = Color(0xFF0F766E)
    val AccentTealSoft = Color(0xFFCCFBF1)
    val AccentRose = Color(0xFFBE123C)
    val AccentRoseSoft = Color(0xFFFFE4E6)
}

object AurevaSpacing {
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
    val xxl: Dp = 48.dp

    // Semantic layout rhythm
    val screenMargin: Dp = 16.dp
    val sectionGap: Dp = 20.dp
    val cardPadding: Dp = 16.dp
}

object AurevaRadii {
    val sm: Dp = 10.dp
    val md: Dp = 14.dp
    val lg: Dp = 18.dp
    val xl: Dp = 22.dp
    val pill: Dp = 999.dp
}

object AurevaDivider {
    val thickness: Dp = 1.dp
}

object AurevaElevation {
    val none: Dp = 0.dp
    val low: Dp = 1.dp
    val medium: Dp = 3.dp
    val high: Dp = 6.dp
}

object AurevaIconSize {
    val xs: Dp = 16.dp
    val sm: Dp = 20.dp
    val md: Dp = 24.dp
    val lg: Dp = 28.dp
    val xl: Dp = 40.dp
}

object AurevaControlSize {
    val buttonSmallHeight: Dp = 48.dp
    val buttonMediumHeight: Dp = 52.dp
    val buttonLargeHeight: Dp = 56.dp
    val inputHeight: Dp = 56.dp
    val minTouchTarget: Dp = 48.dp
}

object AurevaBreakpoints {
    val compactMax: Dp = 600.dp
    val mediumMax: Dp = 840.dp
    val contentMaxWidth: Dp = 1120.dp
}

object AurevaMotion {
    const val fastMs: Int = 150
    const val normalMs: Int = 240
    const val slowMs: Int = 360

    fun duration(baseMs: Int, reducedMotion: Boolean): Int = if (reducedMotion) 0 else baseMs
}

object AurevaChartTokens {
    val barCornerRadius: Dp = 8.dp
    val gridLineStroke: Dp = 1.dp
    val chartHeight: Dp = 184.dp
}

@Immutable
data class AurevaExtendedColors(
    val isDark: Boolean,
    val canvasBackground: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val subtleBorder: Color,
    val brandNavy: Color,
    val brandDeepNavy: Color,
    val brandEmerald: Color,
    val brandEmeraldContainer: Color,
    val brandGold: Color,
    val brandGoldInk: Color,
    val brandGoldContainer: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val positive: Color,
    val warning: Color,
    val destructive: Color,
    val destructiveContainer: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val chartPrimary: Color,
    val chartAccent: Color,
    val chartGrid: Color,
    val heroAccent: Color = Color(0xFF10B981),
    val heroOnGradient: Color = Color(0xFFFFFFFF),
    val accentSoft: Color = Color(0xFFE3F7EF),
    val sectionAccent: Color = Color(0xFF047857),
    val navBarSurface: Color = Color(0xFFFFFFFF),
    val navIndicator: Color = Color(0xFFD1FAE5)
)

object FinoraThemeCatalog {
    fun extendedColors(family: FinoraThemeFamily, isDark: Boolean): AurevaExtendedColors =
        FinoraThemePalettes.resolve(family, isDark)

    /** Swatch triplet (heroStart, primary, accent) for interactive theme gallery cards. */
    fun previewSwatches(family: FinoraThemeFamily, isDark: Boolean): Triple<Color, Color, Color> {
        val c = extendedColors(family, isDark)
        return Triple(c.heroStart, c.brandEmerald, c.brandGold)
    }
}

val LightExtendedColors = FinoraThemeCatalog.extendedColors(FinoraThemeFamily.EMERALD_PRESTIGE, isDark = false)
val DarkExtendedColors = FinoraThemeCatalog.extendedColors(FinoraThemeFamily.EMERALD_PRESTIGE, isDark = true)

val LocalAurevaColors = staticCompositionLocalOf { LightExtendedColors }
val LocalReducedMotion = staticCompositionLocalOf { false }
