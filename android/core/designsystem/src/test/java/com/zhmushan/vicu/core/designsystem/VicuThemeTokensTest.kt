package com.zhmushan.vicu.core.designsystem

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VicuThemeTokensTest {

    @Test
    fun `light and dark surface tokens match iOS AppTheme`() {
        assertEquals(Color(0xFFF2F2F7), VicuColorTokens.LightColors.pageBackground)
        assertEquals(Color(0xFFFFFFFF), VicuColorTokens.LightColors.groupedSurface)
        assertEquals(Color(0xFF000000), VicuColorTokens.DarkColors.pageBackground)
        assertEquals(Color(0xFF1C1C1E), VicuColorTokens.DarkColors.groupedSurface)
    }

    @Test
    fun `brand and WCAG contrast tokens match specification`() {
        assertEquals(Color(0xFF10B981), VicuColorTokens.LightColors.brand)
        assertEquals(Color(0xFF059669), VicuColorTokens.LightColors.brandText)
        assertEquals(Color(0xFF34D399), VicuColorTokens.DarkColors.brandText)
        assertEquals(Color(0xFFFFFFFF), VicuColorTokens.LightColors.brandForeground)
    }

    @Test
    fun `card corner radius, floating bar clearance, and tabular numeric typography match guidelines`() {
        val spacing = VicuSpacing()
        assertEquals(18.dp, spacing.cardRadius)
        assertTrue(spacing.floatingPillBarClearance >= 96.dp)
        assertEquals("tnum", VicuTypography.Default.heroValue.fontFeatureSettings)
        assertEquals("tnum", VicuTypography.Default.heroDelta.fontFeatureSettings)
        assertEquals("tnum", VicuTypography.Default.rowValue.fontFeatureSettings)
        assertEquals(
            "tnum",
            VicuTypography.Default.withTabularNumbers(VicuTypography.Default.rowMeta).fontFeatureSettings,
        )
    }

    @Test
    fun `haze glass policy automatically downgrades on pre-API-31, low RAM, power save, and jank`() {
        assertFalse(
            VicuGlassPolicy.shouldEnableGlass(
                sdkInt = Build.VERSION_CODES.R,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                isJankDegraded = false,
            ),
        )
        assertFalse(
            VicuGlassPolicy.shouldEnableGlass(
                sdkInt = Build.VERSION_CODES.S,
                isLowRamDevice = true,
                isPowerSaveMode = false,
                isJankDegraded = false,
            ),
        )
        assertFalse(
            VicuGlassPolicy.shouldEnableGlass(
                sdkInt = Build.VERSION_CODES.S,
                isLowRamDevice = false,
                isPowerSaveMode = true,
                isJankDegraded = false,
            ),
        )
        assertFalse(
            VicuGlassPolicy.shouldEnableGlass(
                sdkInt = Build.VERSION_CODES.S,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                isJankDegraded = true,
            ),
        )
        assertTrue(
            VicuGlassPolicy.shouldEnableGlass(
                sdkInt = Build.VERSION_CODES.S,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                isJankDegraded = false,
            ),
        )
    }

    @Test
    fun `lucide icon mapping exposes distinct tab and state icons`() {
        val tabIcons = setOf(
            VicuIcons.Tab.Home,
            VicuIcons.Tab.Markets,
            VicuIcons.Tab.Orders,
            VicuIcons.Tab.More,
        )
        assertEquals(4, tabIcons.size)
        assertNotEquals(VicuIcons.Action.Eye, VicuIcons.Action.EyeOff)
        assertNotEquals(VicuIcons.State.Empty, VicuIcons.State.Error)
    }

    @Test
    fun `light mode glass spec uses stronger protective scrim than dark mode while staying translucent`() {
        val light = VicuGlassSurfaceSpec.forTheme(isDark = false)
        val dark = VicuGlassSurfaceSpec.forTheme(isDark = true)

        assertTrue(light.overlayScrim.alpha > dark.overlayScrim.alpha)
        assertTrue(light.tintColor.alpha > dark.tintColor.alpha)
        assertTrue(light.overlayScrim.alpha in 0.40f..0.80f)
        assertTrue(light.tintColor.alpha in 0.60f..0.89f)
        assertTrue(light.backgroundColor.alpha in 0.75f..0.92f)
        assertTrue(light.fallbackFill.alpha >= 0.94f)
    }
}
