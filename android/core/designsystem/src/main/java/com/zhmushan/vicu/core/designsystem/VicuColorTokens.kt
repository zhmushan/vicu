package com.zhmushan.vicu.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Semantic Vicu color tokens aligned 1:1 with iOS `DesignSystem/AppTheme.swift`
 * and `.claude/rules/ios-design-guidelines.md`.
 */
@Immutable
data class VicuColors(
    val isDark: Boolean,
    val pageBackground: Color,
    val groupedSurface: Color,
    val brand: Color,
    val brandForeground: Color,
    val brandText: Color,
    val actionPrimary: Color,
    val actionPrimaryForeground: Color,
    val positive: Color,
    val negative: Color,
    val warning: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val chipMutedFill: Color,
    val brandSurfaceTint: Color,
)

object VicuColorTokens {
    val BrandEmerald = Color(0xFF10B981)
    val BrandTextLight = Color(0xFF059669)
    val BrandTextDark = Color(0xFF34D399)

    val LightPageBackground = Color(0xFFF2F2F7)
    val DarkPageBackground = Color(0xFF000000)

    val LightGroupedSurface = Color(0xFFFFFFFF)
    val DarkGroupedSurface = Color(0xFF1C1C1E)

    val DipCoralStart = Color(0xFFFF453A)
    val DipCoralEnd = Color(0xFFE11D48)
    val RallyMintStart = Color(0xFF34D399)
    val RallyEmeraldEnd = Color(0xFF059669)

    val LightColors = VicuColors(
        isDark = false,
        pageBackground = LightPageBackground,
        groupedSurface = LightGroupedSurface,
        brand = BrandEmerald,
        brandForeground = Color(0xFFFFFFFF),
        brandText = BrandTextLight,
        actionPrimary = Color(0xFF000000),
        actionPrimaryForeground = Color(0xFFFFFFFF),
        positive = Color(0xFF34C759),
        negative = Color(0xFFFF3B30),
        warning = Color(0xFFFF9500),
        textPrimary = Color(0xFF000000),
        textSecondary = Color(0xFF636366),
        divider = Color(0x1F3C3C43),
        chipMutedFill = Color(0x14767680),
        brandSurfaceTint = Color(0xFFF7F8FB),
    )

    val DarkColors = VicuColors(
        isDark = true,
        pageBackground = DarkPageBackground,
        groupedSurface = DarkGroupedSurface,
        brand = BrandEmerald,
        brandForeground = Color(0xFFFFFFFF),
        brandText = BrandTextDark,
        actionPrimary = Color(0xFFFFFFFF),
        actionPrimaryForeground = Color(0xFF000000),
        positive = Color(0xFF30D158),
        negative = Color(0xFFFF453A),
        warning = Color(0xFFFF9F0A),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFF98989D),
        divider = Color(0x33545458),
        chipMutedFill = Color(0x2E767680),
        brandSurfaceTint = Color(0xFF16181D),
    )
}
