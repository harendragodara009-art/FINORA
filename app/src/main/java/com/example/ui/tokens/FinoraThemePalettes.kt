package com.example.ui.tokens

import androidx.compose.ui.graphics.Color
import com.example.core.preferences.FinoraThemeFamily

/**
 * 15 genuinely distinct FINORA luxury theme families × Light & Dark modes
 * (30 professionally color-graded palettes).
 *
 * Every palette specifies distinct primary, secondary/accent, canvas background,
 * card surface, elevated surface, primary/secondary/muted ink, borders, semantic
 * success/warning/error, selective hero gradients, charts, and navigation chrome.
 */
object FinoraThemePalettes {

    fun resolve(family: FinoraThemeFamily, isDark: Boolean): AurevaExtendedColors = when (family) {
        FinoraThemeFamily.EMERALD_PRESTIGE -> if (isDark) emeraldPrestigeDark else emeraldPrestigeLight
        FinoraThemeFamily.OBSIDIAN_GOLD -> if (isDark) obsidianGoldDark else obsidianGoldLight
        FinoraThemeFamily.ROYAL_SAPPHIRE -> if (isDark) royalSapphireDark else royalSapphireLight
        FinoraThemeFamily.DEEP_AMETHYST -> if (isDark) deepAmethystDark else deepAmethystLight
        FinoraThemeFamily.BURGUNDY_LUXE -> if (isDark) burgundyLuxeDark else burgundyLuxeLight
        FinoraThemeFamily.ARCTIC_SILVER -> if (isDark) arcticSilverDark else arcticSilverLight
        FinoraThemeFamily.MIDNIGHT_AURORA -> if (isDark) midnightAuroraDark else midnightAuroraLight
        FinoraThemeFamily.OCEAN_TEAL -> if (isDark) oceanTealDark else oceanTealLight
        FinoraThemeFamily.CHAMPAGNE_IVORY -> if (isDark) champagneIvoryDark else champagneIvoryLight
        FinoraThemeFamily.GRAPHITE_TITANIUM -> if (isDark) graphiteTitaniumDark else graphiteTitaniumLight
        FinoraThemeFamily.COBALT_ELECTRIC -> if (isDark) cobaltElectricDark else cobaltElectricLight
        FinoraThemeFamily.FOREST_JADE -> if (isDark) forestJadeDark else forestJadeLight
        FinoraThemeFamily.ROSE_QUARTZ -> if (isDark) roseQuartzDark else roseQuartzLight
        FinoraThemeFamily.COPPER_BRONZE -> if (isDark) copperBronzeDark else copperBronzeLight
        FinoraThemeFamily.INDIGO_ROYALE -> if (isDark) indigoRoyaleDark else indigoRoyaleLight
    }

    private fun palette(
        isDark: Boolean,
        canvas: Long,
        card: Long,
        elevated: Long,
        border: Long,
        navy: Long,
        deepNavy: Long,
        primary: Long,
        primaryContainer: Long,
        accent: Long,
        accentInk: Long,
        accentContainer: Long,
        textPrimary: Long,
        textSecondary: Long,
        textMuted: Long,
        positive: Long,
        warning: Long,
        destructive: Long,
        destructiveContainer: Long,
        heroStart: Long,
        heroEnd: Long,
        heroAccent: Long,
        navSurface: Long,
        navIndicator: Long
    ) = AurevaExtendedColors(
        isDark = isDark,
        canvasBackground = Color(canvas),
        cardSurface = Color(card),
        elevatedSurface = Color(elevated),
        subtleBorder = Color(border),
        brandNavy = Color(navy),
        brandDeepNavy = Color(deepNavy),
        brandEmerald = Color(primary),
        brandEmeraldContainer = Color(primaryContainer),
        brandGold = Color(accent),
        brandGoldInk = Color(accentInk),
        brandGoldContainer = Color(accentContainer),
        textPrimary = Color(textPrimary),
        textSecondary = Color(textSecondary),
        textMuted = Color(textMuted),
        positive = Color(positive),
        warning = Color(warning),
        destructive = Color(destructive),
        destructiveContainer = Color(destructiveContainer),
        heroStart = Color(heroStart),
        heroEnd = Color(heroEnd),
        chartPrimary = Color(primary),
        chartAccent = Color(accent),
        chartGrid = Color(border),
        heroAccent = Color(heroAccent),
        heroOnGradient = Color(0xFFFFFFFF),
        accentSoft = Color(primaryContainer),
        sectionAccent = Color(primary),
        navBarSurface = Color(navSurface),
        navIndicator = Color(navIndicator)
    )

    // 1. EMERALD PRESTIGE (Default) — Warm ivory, refined emerald & champagne gold
    private val emeraldPrestigeLight = palette(
        isDark = false,
        canvas = 0xFFF8F6F1, card = 0xFFFFFFFF, elevated = 0xFFF0ECE2, border = 0xFFE3DDD0,
        navy = 0xFF0A2A20, deepNavy = 0xFF103F31,
        primary = 0xFF047857, primaryContainer = 0xFFDDF5EB,
        accent = 0xFFC59B3B, accentInk = 0xFF836019, accentContainer = 0xFFF9F1DC,
        textPrimary = 0xFF10201A, textSecondary = 0xFF475C54, textMuted = 0xFF6B7E77,
        positive = 0xFF047857, warning = 0xFFB45309, destructive = 0xFFCB2431, destructiveContainer = 0xFFFEECEB,
        heroStart = 0xFF065F46, heroEnd = 0xFF0A3227, heroAccent = 0xFF34D399,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFD5F3E6
    )
    private val emeraldPrestigeDark = palette(
        isDark = true,
        canvas = 0xFF0A1210, card = 0xFF121F1B, elevated = 0xFF1A2D27, border = 0xFF264038,
        navy = 0xFF0A1210, deepNavy = 0xFF121F1B,
        primary = 0xFF34D399, primaryContainer = 0xFF0F3B2E,
        accent = 0xFFE5BF68, accentInk = 0xFFE5BF68, accentContainer = 0xFF342914,
        textPrimary = 0xFFF2F8F5, textSecondary = 0xFFB7CCC3, textMuted = 0xFF839B91,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3D1920,
        heroStart = 0xFF065F46, heroEnd = 0xFF0D2820, heroAccent = 0xFF6EE7B7,
        navSurface = 0xFF0F1B17, navIndicator = 0xFF134235
    )

    // 2. OBSIDIAN GOLD — Luxury obsidian charcoal & burnished champagne gold
    private val obsidianGoldLight = palette(
        isDark = false,
        canvas = 0xFFF7F5F0, card = 0xFFFFFFFF, elevated = 0xFFEEEAE1, border = 0xFFE0D9CC,
        navy = 0xFF141312, deepNavy = 0xFF22201D,
        primary = 0xFF9A6B19, primaryContainer = 0xFFF8ECD1,
        accent = 0xFF24211D, accentInk = 0xFF24211D, accentContainer = 0xFFEBE7DF,
        textPrimary = 0xFF171512, textSecondary = 0xFF534D44, textMuted = 0xFF797165,
        positive = 0xFF15803D, warning = 0xFFB45309, destructive = 0xFFC81E1E, destructiveContainer = 0xFFFDE8E8,
        heroStart = 0xFF1E1B18, heroEnd = 0xFF0E0D0C, heroAccent = 0xFFD9AE54,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFF5E6C4
    )
    private val obsidianGoldDark = palette(
        isDark = true,
        canvas = 0xFF0B0B0C, card = 0xFF151517, elevated = 0xFF201F22, border = 0xFF302E33,
        navy = 0xFF0B0B0C, deepNavy = 0xFF151517,
        primary = 0xFFE2B95F, primaryContainer = 0xFF382C14,
        accent = 0xFFC59B3B, accentInk = 0xFFF2D48E, accentContainer = 0xFF2B2418,
        textPrimary = 0xFFFAF7F0, textSecondary = 0xFFCBC4B7, textMuted = 0xFF948D80,
        positive = 0xFF4ADE80, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3B1A1E,
        heroStart = 0xFF2B2418, heroEnd = 0xFF121110, heroAccent = 0xFFF2D48E,
        navSurface = 0xFF121214, navIndicator = 0xFF382C14
    )

    // 3. ROYAL SAPPHIRE — Imperial sapphire blue & silver mist
    private val royalSapphireLight = palette(
        isDark = false,
        canvas = 0xFFF4F7FB, card = 0xFFFFFFFF, elevated = 0xFFE8EFF7, border = 0xFFD5E1EE,
        navy = 0xFF0C2244, deepNavy = 0xFF163566,
        primary = 0xFF1B4B9C, primaryContainer = 0xFFDBE8FC,
        accent = 0xFF5A7CA8, accentInk = 0xFF1D3E6B, accentContainer = 0xFFE7EFF9,
        textPrimary = 0xFF0D1B2E, textSecondary = 0xFF435670, textMuted = 0xFF6B7D96,
        positive = 0xFF0F766E, warning = 0xFFB45309, destructive = 0xFFCC2233, destructiveContainer = 0xFFFEECEE,
        heroStart = 0xFF19428A, heroEnd = 0xFF0C2248, heroAccent = 0xFF60A5FA,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFD8E7FD
    )
    private val royalSapphireDark = palette(
        isDark = true,
        canvas = 0xFF08101E, card = 0xFF101B2E, elevated = 0xFF192842, border = 0xFF273A5C,
        navy = 0xFF08101E, deepNavy = 0xFF101B2E,
        primary = 0xFF6FA8FF, primaryContainer = 0xFF16315C,
        accent = 0xFF9EC5FE, accentInk = 0xFFBFD9FF, accentContainer = 0xFF1C2F4C,
        textPrimary = 0xFFF2F6FC, textSecondary = 0xFFBAC8DF, textMuted = 0xFF8396B5,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3B1A22,
        heroStart = 0xFF1B438A, heroEnd = 0xFF0C1D3A, heroAccent = 0xFF93C5FD,
        navSurface = 0xFF0D1728, navIndicator = 0xFF193561
    )

    // 4. DEEP AMETHYST — Regal amethyst violet & soft lilac neutral
    private val deepAmethystLight = palette(
        isDark = false,
        canvas = 0xFFF8F6FB, card = 0xFFFFFFFF, elevated = 0xFFF0EBF7, border = 0xFFE2D9EE,
        navy = 0xFF281642, deepNavy = 0xFF3B2163,
        primary = 0xFF6B3FA0, primaryContainer = 0xFFEDE4FA,
        accent = 0xFFA36D47, accentInk = 0xFF704628, accentContainer = 0xFFF7ECE3,
        textPrimary = 0xFF1D132B, textSecondary = 0xFF564969, textMuted = 0xFF7D7190,
        positive = 0xFF0F766E, warning = 0xFFB45309, destructive = 0xFFC82333, destructiveContainer = 0xFFFEECEE,
        heroStart = 0xFF5B3291, heroEnd = 0xFF2B144A, heroAccent = 0xFFC084FC,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFECE2FA
    )
    private val deepAmethystDark = palette(
        isDark = true,
        canvas = 0xFF100B18, card = 0xFF191226, elevated = 0xFF251B37, border = 0xFF372A4F,
        navy = 0xFF100B18, deepNavy = 0xFF191226,
        primary = 0xFFC094FA, primaryContainer = 0xFF352154,
        accent = 0xFFE2B086, accentInk = 0xFFE2B086, accentContainer = 0xFF36241B,
        textPrimary = 0xFFF7F4FC, textSecondary = 0xFFC9BEDB, textMuted = 0xFF9588AD,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3E1924,
        heroStart = 0xFF542D85, heroEnd = 0xFF23113D, heroAccent = 0xFFD8B4FE,
        navSurface = 0xFF161022, navIndicator = 0xFF342052
    )

    // 5. BURGUNDY LUXE — Deep merlot burgundy, warm parchment & antique gold
    private val burgundyLuxeLight = palette(
        isDark = false,
        canvas = 0xFFFAF6F5, card = 0xFFFFFFFF, elevated = 0xFFF2EAE8, border = 0xFFE5D7D4,
        navy = 0xFF3A101C, deepNavy = 0xFF541828,
        primary = 0xFF881D38, primaryContainer = 0xFFFAE2E8,
        accent = 0xFFB7883E, accentInk = 0xFF7D591E, accentContainer = 0xFFF8EEDB,
        textPrimary = 0xFF241116, textSecondary = 0xFF61474E, textMuted = 0xFF866D73,
        positive = 0xFF0F766E, warning = 0xFFB45309, destructive = 0xFFB91C1C, destructiveContainer = 0xFFFEE2E2,
        heroStart = 0xFF7B1A33, heroEnd = 0xFF3B0D1A, heroAccent = 0xFFF472B6,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFF9DFE6
    )
    private val burgundyLuxeDark = palette(
        isDark = true,
        canvas = 0xFF140B0E, card = 0xFF211217, elevated = 0xFF2F1B22, border = 0xFF472933,
        navy = 0xFF140B0E, deepNavy = 0xFF211217,
        primary = 0xFFF07B98, primaryContainer = 0xFF4D1827,
        accent = 0xFFE2B86B, accentInk = 0xFFE2B86B, accentContainer = 0xFF382A14,
        textPrimary = 0xFFFCF5F7, textSecondary = 0xFFD7BDC4, textMuted = 0xFFA2858E,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFFCA5A5, destructiveContainer = 0xFF49171B,
        heroStart = 0xFF741932, heroEnd = 0xFF2F0C16, heroAccent = 0xFFF9A8D4,
        navSurface = 0xFF1C0F14, navIndicator = 0xFF4B1826
    )

    // 6. ARCTIC SILVER — Cool frost white, crisp silver & glacier slate
    private val arcticSilverLight = palette(
        isDark = false,
        canvas = 0xFFF4F7FA, card = 0xFFFFFFFF, elevated = 0xFFE9EEF3, border = 0xFFD6DFE8,
        navy = 0xFF1C2A39, deepNavy = 0xFF2C3E50,
        primary = 0xFF355C7D, primaryContainer = 0xFFE0ECF5,
        accent = 0xFF5D8AA8, accentInk = 0xFF2E526B, accentContainer = 0xFFE6F0F6,
        textPrimary = 0xFF141E28, textSecondary = 0xFF4B5C6D, textMuted = 0xFF728394,
        positive = 0xFF0E7C66, warning = 0xFFB45309, destructive = 0xFFCC2936, destructiveContainer = 0xFFFDECEF,
        heroStart = 0xFF355571, heroEnd = 0xFF1B2B3A, heroAccent = 0xFF93C5FD,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFDDEAF5
    )
    private val arcticSilverDark = palette(
        isDark = true,
        canvas = 0xFF0C1117, card = 0xFF141C24, elevated = 0xFF1E2934, border = 0xFF2E3D4C,
        navy = 0xFF0C1117, deepNavy = 0xFF141C24,
        primary = 0xFF94C5E8, primaryContainer = 0xFF1E374B,
        accent = 0xFFC5D6E5, accentInk = 0xFFD9E6F2, accentContainer = 0xFF23303D,
        textPrimary = 0xFFF2F6FA, textSecondary = 0xFFBAC6D4, textMuted = 0xFF8393A5,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3B1A20,
        heroStart = 0xFF284359, heroEnd = 0xFF121D27, heroAccent = 0xFFBAE6FD,
        navSurface = 0xFF111820, navIndicator = 0xFF1D3549
    )

    // 7. MIDNIGHT AURORA — Deep polar night & luminous aurora teal
    private val midnightAuroraLight = palette(
        isDark = false,
        canvas = 0xFFF2F7F8, card = 0xFFFFFFFF, elevated = 0xFFE4EFF1, border = 0xFFCEE0E4,
        navy = 0xFF0B1F2E, deepNavy = 0xFF13334A,
        primary = 0xFF0A6E78, primaryContainer = 0xFFD5F1F4,
        accent = 0xFF3F51B5, accentInk = 0xFF283593, accentContainer = 0xFFE3E7FA,
        textPrimary = 0xFF0C1E26, textSecondary = 0xFF425B65, textMuted = 0xFF69818B,
        positive = 0xFF059669, warning = 0xFFB45309, destructive = 0xFFDC2626, destructiveContainer = 0xFFFEF2F2,
        heroStart = 0xFF0E4D64, heroEnd = 0xFF0B1D36, heroAccent = 0xFF2DD4BF,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFD1EFF2
    )
    private val midnightAuroraDark = palette(
        isDark = true,
        canvas = 0xFF071018, card = 0xFF0E1B26, elevated = 0xFF162838, border = 0xFF233D52,
        navy = 0xFF071018, deepNavy = 0xFF0E1B26,
        primary = 0xFF2DD4BF, primaryContainer = 0xFF0D3B42,
        accent = 0xFF818CF8, accentInk = 0xFFA5B4FC, accentContainer = 0xFF1F244D,
        textPrimary = 0xFFF0F9FA, textSecondary = 0xFFB3CED6, textMuted = 0xFF7D9CA6,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3C1921,
        heroStart = 0xFF0F4C5C, heroEnd = 0xFF0A172B, heroAccent = 0xFF5EEAD4,
        navSurface = 0xFF0B1620, navIndicator = 0xFF0F3B42
    )

    // 8. OCEAN TEAL — Marine teal, seafoam mist & warm coral accent
    private val oceanTealLight = palette(
        isDark = false,
        canvas = 0xFFF3F8F7, card = 0xFFFFFFFF, elevated = 0xFFE5F0EE, border = 0xFFCFE2DE,
        navy = 0xFF0D3330, deepNavy = 0xFF144B47,
        primary = 0xFF0F766E, primaryContainer = 0xFFD4F3EE,
        accent = 0xFFC86D51, accentInk = 0xFF8F442D, accentContainer = 0xFFFBEAE4,
        textPrimary = 0xFF0E2422, textSecondary = 0xFF425E5B, textMuted = 0xFF6A8380,
        positive = 0xFF047857, warning = 0xFFB45309, destructive = 0xFFCC2535, destructiveContainer = 0xFFFEECEE,
        heroStart = 0xFF0F766E, heroEnd = 0xFF0D3A3A, heroAccent = 0xFF5EEAD4,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFD2F1EC
    )
    private val oceanTealDark = palette(
        isDark = true,
        canvas = 0xFF081414, card = 0xFF102221, elevated = 0xFF183231, border = 0xFF254947,
        navy = 0xFF081414, deepNavy = 0xFF102221,
        primary = 0xFF5EEAD4, primaryContainer = 0xFF103E3B,
        accent = 0xFFF09A7E, accentInk = 0xFFF6B49E, accentContainer = 0xFF3E221A,
        textPrimary = 0xFFF1FAF8, textSecondary = 0xFFB6D2CE, textMuted = 0xFF81A09C,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3D1920,
        heroStart = 0xFF115E59, heroEnd = 0xFF0A2929, heroAccent = 0xFF99F6E4,
        navSurface = 0xFF0D1C1C, navIndicator = 0xFF113F3C
    )

    // 9. CHAMPAGNE IVORY — Warm alabaster, espresso bronze & fine champagne
    private val champagneIvoryLight = palette(
        isDark = false,
        canvas = 0xFFFAF7F2, card = 0xFFFFFFFF, elevated = 0xFFF2ECE1, border = 0xFFE5DAC8,
        navy = 0xFF2E2318, deepNavy = 0xFF473726,
        primary = 0xFF7D5A34, primaryContainer = 0xFFF4E9D8,
        accent = 0xFFB9934C, accentInk = 0xFF7A5D26, accentContainer = 0xFFF8EFDA,
        textPrimary = 0xFF211A12, textSecondary = 0xFF5C5043, textMuted = 0xFF827566,
        positive = 0xFF1E7B55, warning = 0xFFB45309, destructive = 0xFFC52834, destructiveContainer = 0xFFFCECED,
        heroStart = 0xFF6B4C2B, heroEnd = 0xFF342414, heroAccent = 0xFFE6C88B,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFF2E6D2
    )
    private val champagneIvoryDark = palette(
        isDark = true,
        canvas = 0xFF120F0B, card = 0xFF1D1812, elevated = 0xFF2A231B, border = 0xFF3F3529,
        navy = 0xFF120F0B, deepNavy = 0xFF1D1812,
        primary = 0xFFE6C88B, primaryContainer = 0xFF3C2F1C,
        accent = 0xFFD4A85F, accentInk = 0xFFF1DAAC, accentContainer = 0xFF312718,
        textPrimary = 0xFFFAF6EE, textSecondary = 0xFFD1C6B5, textMuted = 0xFF9B8F7E,
        positive = 0xFF4ADE80, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3D1A1E,
        heroStart = 0xFF594025, heroEnd = 0xFF24190E, heroAccent = 0xFFF3DBAA,
        navSurface = 0xFF18140F, navIndicator = 0xFF3B2E1C
    )

    // 10. GRAPHITE TITANIUM — Architectural slate, brushed titanium & cool steel
    private val graphiteTitaniumLight = palette(
        isDark = false,
        canvas = 0xFFF5F6F8, card = 0xFFFFFFFF, elevated = 0xFFECEEF1, border = 0xFFDBDDE3,
        navy = 0xFF1A1D21, deepNavy = 0xFF2D3239,
        primary = 0xFF3A4350, primaryContainer = 0xFFE4E7EC,
        accent = 0xFF5E6C80, accentInk = 0xFF394454, accentContainer = 0xFFEAECEF,
        textPrimary = 0xFF14171C, textSecondary = 0xFF4E5561, textMuted = 0xFF747C89,
        positive = 0xFF0E7C5B, warning = 0xFFB45309, destructive = 0xFFCB2431, destructiveContainer = 0xFFFDECEE,
        heroStart = 0xFF2E343D, heroEnd = 0xFF16191E, heroAccent = 0xFF94A3B8,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFE2E6EC
    )
    private val graphiteTitaniumDark = palette(
        isDark = true,
        canvas = 0xFF0E1013, card = 0xFF171A1F, elevated = 0xFF22262D, border = 0xFF333942,
        navy = 0xFF0E1013, deepNavy = 0xFF171A1F,
        primary = 0xFFBCC6D4, primaryContainer = 0xFF29303B,
        accent = 0xFF8E9DB0, accentInk = 0xFFD5DCE6, accentContainer = 0xFF232830,
        textPrimary = 0xFFF4F6F9, textSecondary = 0xFFC0C7D1, textMuted = 0xFF8B93A0,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3B1A1F,
        heroStart = 0xFF2B313B, heroEnd = 0xFF14171C, heroAccent = 0xFFCBD5E1,
        navSurface = 0xFF14171B, navIndicator = 0xFF2A313C
    )

    // 11. COBALT ELECTRIC — Vivid cobalt blue & crisp cool white
    private val cobaltElectricLight = palette(
        isDark = false,
        canvas = 0xFFF3F6FD, card = 0xFFFFFFFF, elevated = 0xFFE6EEFC, border = 0xFFD0DFF8,
        navy = 0xFF0E1F52, deepNavy = 0xFF173180,
        primary = 0xFF1D4ED8, primaryContainer = 0xFFDBEAFE,
        accent = 0xFF0284C7, accentInk = 0xFF0369A1, accentContainer = 0xFFE0F2FE,
        textPrimary = 0xFF0C1533, textSecondary = 0xFF42527A, textMuted = 0xFF6B7BA1,
        positive = 0xFF059669, warning = 0xFFB45309, destructive = 0xFFDC2626, destructiveContainer = 0xFFFEF2F2,
        heroStart = 0xFF1D4ED8, heroEnd = 0xFF102463, heroAccent = 0xFF38BDF8,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFDBEAFE
    )
    private val cobaltElectricDark = palette(
        isDark = true,
        canvas = 0xFF070D1F, card = 0xFF0F1936, elevated = 0xFF18264E, border = 0xFF263B73,
        navy = 0xFF070D1F, deepNavy = 0xFF0F1936,
        primary = 0xFF60A5FA, primaryContainer = 0xFF16326E,
        accent = 0xFF38BDF8, accentInk = 0xFF7DD3FC, accentContainer = 0xFF12344D,
        textPrimary = 0xFFF1F5FF, textSecondary = 0xFFBAC8EB, textMuted = 0xFF8497C4,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3B1A22,
        heroStart = 0xFF1E40AF, heroEnd = 0xFF0D1C4A, heroAccent = 0xFF7DD3FC,
        navSurface = 0xFF0C152E, navIndicator = 0xFF183470
    )

    // 12. FOREST JADE — Soft sage linen, deep forest jade & sandstone
    private val forestJadeLight = palette(
        isDark = false,
        canvas = 0xFFF5F7F3, card = 0xFFFFFFFF, elevated = 0xFFEAEFE6, border = 0xFFD7E1D1,
        navy = 0xFF172B1E, deepNavy = 0xFF22402C,
        primary = 0xFF24613F, primaryContainer = 0xFFDCF0E4,
        accent = 0xFFA66B3F, accentInk = 0xFF764825, accentContainer = 0xFFF5E9DE,
        textPrimary = 0xFF142118, textSecondary = 0xFF495D4F, textMuted = 0xFF6F8375,
        positive = 0xFF15803D, warning = 0xFFB45309, destructive = 0xFFC52834, destructiveContainer = 0xFFFDECEF,
        heroStart = 0xFF24593B, heroEnd = 0xFF132E1F, heroAccent = 0xFF86EFAC,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFD9EFE1
    )
    private val forestJadeDark = palette(
        isDark = true,
        canvas = 0xFF0B120D, card = 0xFF142018, elevated = 0xFF1D2F23, border = 0xFF2C4534,
        navy = 0xFF0B120D, deepNavy = 0xFF142018,
        primary = 0xFF6EE7A8, primaryContainer = 0xFF183D28,
        accent = 0xFFD9A072, accentInk = 0xFFE7BA95, accentContainer = 0xFF382517,
        textPrimary = 0xFFF3F8F4, textSecondary = 0xFFBCD0C1, textMuted = 0xFF889E8E,
        positive = 0xFF4ADE80, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3C1A1E,
        heroStart = 0xFF1E4D33, heroEnd = 0xFF0E2417, heroAccent = 0xFFA7F3D0,
        navSurface = 0xFF101A14, navIndicator = 0xFF193E29
    )

    // 13. ROSE QUARTZ — Soft blush alabaster, refined rose berry & warm taupe
    private val roseQuartzLight = palette(
        isDark = false,
        canvas = 0xFFFBF6F7, card = 0xFFFFFFFF, elevated = 0xFFF4E9EC, border = 0xFFE8D5DA,
        navy = 0xFF3D1725, deepNavy = 0xFF5A2237,
        primary = 0xFFA8325A, primaryContainer = 0xFFFCDEE8,
        accent = 0xFF8D6B73, accentInk = 0xFF63484F, accentContainer = 0xFFF2E9EB,
        textPrimary = 0xFF26121A, textSecondary = 0xFF634853, textMuted = 0xFF8A6E79,
        positive = 0xFF0E7C66, warning = 0xFFB45309, destructive = 0xFFC51F33, destructiveContainer = 0xFFFEEBEF,
        heroStart = 0xFF9C2C52, heroEnd = 0xFF4A1529, heroAccent = 0xFFF9A8D4,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFFBDCE7
    )
    private val roseQuartzDark = palette(
        isDark = true,
        canvas = 0xFF150C10, card = 0xFF22141A, elevated = 0xFF301D25, border = 0xFF472C37,
        navy = 0xFF150C10, deepNavy = 0xFF22141A,
        primary = 0xFFF48FB1, primaryContainer = 0xFF4F1D31,
        accent = 0xFFD9B2BC, accentInk = 0xFFEBCDD5, accentContainer = 0xFF362229,
        textPrimary = 0xFFFCF4F7, textSecondary = 0xFFD9BEC8, textMuted = 0xFFA68793,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFFCA5A5, destructiveContainer = 0xFF47181E,
        heroStart = 0xFF882447, heroEnd = 0xFF35101E, heroAccent = 0xFFFBCFE8,
        navSurface = 0xFF1D1016, navIndicator = 0xFF4E1D30
    )

    // 14. COPPER BRONZE — Warm sandstone parchment, burnished copper & deep umber
    private val copperBronzeLight = palette(
        isDark = false,
        canvas = 0xFFFAF6F2, card = 0xFFFFFFFF, elevated = 0xFFF3EAE1, border = 0xFFE6D6C7,
        navy = 0xFF361D12, deepNavy = 0xFF522B1A,
        primary = 0xFFB04A1E, primaryContainer = 0xFFFCE5D8,
        accent = 0xFF8C6239, accentInk = 0xFF634222, accentContainer = 0xFFF5E9DC,
        textPrimary = 0xFF24150E, textSecondary = 0xFF614A3E, textMuted = 0xFF876F63,
        positive = 0xFF0E7C5B, warning = 0xFFB45309, destructive = 0xFFC52834, destructiveContainer = 0xFFFCECEE,
        heroStart = 0xFFA24219, heroEnd = 0xFF471E0E, heroAccent = 0xFFFDBA74,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFFBE2D4
    )
    private val copperBronzeDark = palette(
        isDark = true,
        canvas = 0xFF140D0A, card = 0xFF211611, elevated = 0xFF2F2019, border = 0xFF473126,
        navy = 0xFF140D0A, deepNavy = 0xFF211611,
        primary = 0xFFF29B6B, primaryContainer = 0xFF4C2412,
        accent = 0xFFD9AE7E, accentInk = 0xFFEBCA9F, accentContainer = 0xFF38281A,
        textPrimary = 0xFFFCF6F2, textSecondary = 0xFFD8C3B6, textMuted = 0xFFA58C7D,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF421A1D,
        heroStart = 0xFF8C3916, heroEnd = 0xFF33160B, heroAccent = 0xFFFED7AA,
        navSurface = 0xFF1C130E, navIndicator = 0xFF4A2312
    )

    // 15. INDIGO ROYALE — Soft periwinkle mist, twilight indigo & muted amber gold
    private val indigoRoyaleLight = palette(
        isDark = false,
        canvas = 0xFFF4F5FB, card = 0xFFFFFFFF, elevated = 0xFFE9EBF7, border = 0xFFD6DAEE,
        navy = 0xFF191D4D, deepNavy = 0xFF262C73,
        primary = 0xFF3730A3, primaryContainer = 0xFFE0E2FC,
        accent = 0xFFC28A2E, accentInk = 0xFF835B17, accentContainer = 0xFFFAF0D8,
        textPrimary = 0xFF131530, textSecondary = 0xFF4B4F73, textMuted = 0xFF727699,
        positive = 0xFF0E7C5B, warning = 0xFFB45309, destructive = 0xFFCB2431, destructiveContainer = 0xFFFEECEE,
        heroStart = 0xFF3730A3, heroEnd = 0xFF1A1852, heroAccent = 0xFFA5B4FC,
        navSurface = 0xFFFFFFFF, navIndicator = 0xFFDDE0FC
    )
    private val indigoRoyaleDark = palette(
        isDark = true,
        canvas = 0xFF0A0B1A, card = 0xFF13152E, elevated = 0xFF1D2044, border = 0xFF2E3366,
        navy = 0xFF0A0B1A, deepNavy = 0xFF13152E,
        primary = 0xFF8E97FF, primaryContainer = 0xFF23255E,
        accent = 0xFFE6BE67, accentInk = 0xFFF2D691, accentContainer = 0xFF362B14,
        textPrimary = 0xFFF4F5FC, textSecondary = 0xFFC0C3E0, textMuted = 0xFF8A8EB5,
        positive = 0xFF34D399, warning = 0xFFFBBF24, destructive = 0xFFF87171, destructiveContainer = 0xFF3D1A21,
        heroStart = 0xFF312E81, heroEnd = 0xFF15143D, heroAccent = 0xFFC7D2FE,
        navSurface = 0xFF101226, navIndicator = 0xFF242661
    )
}
