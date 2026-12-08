package com.zhmushan.vicu.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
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
    fun `card corner radius and tabular numeric typography match guidelines`() {
        val spacing = VicuSpacing()
        assertEquals(18.dp, spacing.cardRadius)
        assertEquals("tnum", VicuTypography.Default.heroValue.fontFeatureSettings)
        assertEquals("tnum", VicuTypography.Default.heroDelta.fontFeatureSettings)
        assertEquals("tnum", VicuTypography.Default.rowValue.fontFeatureSettings)
        assertEquals(
            "tnum",
            VicuTypography.Default.withTabularNumbers(VicuTypography.Default.rowMeta).fontFeatureSettings,
        )
    }
}
