package com.zhmushan.vicu

import androidx.compose.ui.graphics.Color
import com.zhmushan.vicu.core.designsystem.VicuColorTokens
import com.zhmushan.vicu.core.designsystem.share.PosterColor
import com.zhmushan.vicu.core.designsystem.share.ThemeShareHeatPalette
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AppNotificationPreferences
import com.zhmushan.vicu.core.model.LiveActivitySettings
import com.zhmushan.vicu.core.model.NotificationDispatchEngine
import com.zhmushan.vicu.core.model.OngoingOrderNotificationAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.math.BigDecimal
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class OfflineThemeAndLocalizationRegressionTest {

    private fun relativeLuminance(color: Color): Double {
        fun lin(c: Float): Double {
            val s = c.toDouble().coerceIn(0.0, 1.0)
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(color.red) + 0.7152 * lin(color.green) + 0.0722 * lin(color.blue)
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun resolveResFile(relativePath: String): File {
        val candidates = listOf(
            File("src/main/res/$relativePath"),
            File("app/src/main/res/$relativePath"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    private fun parseStringsMap(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        doc.documentElement.normalize()
        val map = linkedMapOf<String, String>()
        val children = doc.documentElement.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            if (name.isNotBlank() && node.tagName == "string") {
                map[name] = node.textContent
            }
        }
        return map
    }

    @Test
    fun `light and dark semantic palette tokens meet WCAG contrast standards`() {
        val light = VicuColorTokens.LightColors
        val dark = VicuColorTokens.DarkColors

        assertTrue(contrastRatio(light.textPrimary, light.groupedSurface) >= 12.0)
        assertTrue(contrastRatio(light.textSecondary, light.groupedSurface) >= 4.5)
        assertTrue(contrastRatio(light.brandText, light.groupedSurface) >= 3.5)

        assertTrue(contrastRatio(dark.textPrimary, dark.groupedSurface) >= 12.0)
        assertTrue(contrastRatio(dark.textSecondary, dark.groupedSurface) >= 4.5)
        assertTrue(contrastRatio(dark.brandText, dark.groupedSurface) >= 4.5)
    }

    @Test
    fun `theme share heatmap palette steps satisfy WCAG AA 4_5 contrast against white labels`() {
        val sampleMoves = listOf(
            BigDecimal("0.0"),
            BigDecimal("0.5"),
            BigDecimal("1.5"),
            BigDecimal("3.0"),
            BigDecimal("5.0"),
            BigDecimal("8.0"),
            BigDecimal("-0.5"),
            BigDecimal("-1.5"),
            BigDecimal("-3.0"),
            BigDecimal("-5.0"),
            BigDecimal("-8.0"),
            null,
        )
        for (isDark in listOf(false, true)) {
            val palette = ThemeShareHeatPalette(isDark)
            for (move in sampleMoves) {
                val c: PosterColor = palette.rgb(move, BigDecimal("0.5"), BigDecimal("8.0"))
                assertTrue(
                    "Heat cell ($isDark, $move) contrast=${c.contrastAgainstWhite} below 4.5:1",
                    c.contrastAgainstWhite >= 4.5,
                )
            }
        }
    }

    @Test
    fun `android_strings xml is symmetric between EN and zh-CN and collision-free against exported strings`() {
        val exportedEn = parseStringsMap(resolveResFile("values/strings.xml"))
        val exportedZh = parseStringsMap(resolveResFile("values-zh-rCN/strings.xml"))
        val androidEn = parseStringsMap(resolveResFile("values/android_strings.xml"))
        val androidZh = parseStringsMap(resolveResFile("values-zh-rCN/android_strings.xml"))

        assertEquals(exportedEn.keys, exportedZh.keys)
        assertEquals(androidEn.keys, androidZh.keys)
        assertTrue((androidEn.keys intersect exportedEn.keys).isEmpty())

        val hasCjk = Regex("""[\u4E00-\u9FFF]""")
        val requiredPhase3BKeys = listOf(
            "android_share_amounts_hidden_badge",
            "android_settings_hide_amounts_title",
            "android_notifications_send_test",
            "android_more_cache_clear_title",
            "android_more_license_notice_title",
            "android_more_license_notice_body",
        )
        for (key in requiredPhase3BKeys) {
            val enText = androidEn[key]
            val zhText = androidZh[key]
            assertTrue("Missing EN key $key", !enText.isNullOrBlank())
            assertTrue("Missing ZH key $key", !zhText.isNullOrBlank())
            assertTrue("Expected Chinese text for $key", hasCjk.containsMatchIn(zhText!!))
        }

        // Verify Market Dynamics upstream merge strings exist cleanly in strings.xml
        val dynamicsKeys = listOf(
            "markets_dynamics_title",
            "markets_dynamics_segment_insights",
            "markets_dynamics_segment_temperature",
            "markets_dynamics_unavailable",
        )
        for (key in dynamicsKeys) {
            assertTrue("Missing dynamics EN $key", !exportedEn[key].isNullOrBlank())
            assertTrue("Missing dynamics ZH $key", !exportedZh[key].isNullOrBlank())
            assertTrue("Expected Chinese dynamics text $key", hasCjk.containsMatchIn(exportedZh[key]!!))
        }
    }

    @Test
    fun `upstream buildConfig anchor and license boundary metadata are aligned`() {
        assertEquals("dd5c78c", BuildConfig.UPSTREAM_SHORT_SHA)
        assertEquals("main", BuildConfig.UPSTREAM_BRANCH)
        assertFalse(BuildConfig.VERSION_NAME.isBlank())

        val androidEn = parseStringsMap(resolveResFile("values/android_strings.xml"))
        val androidZh = parseStringsMap(resolveResFile("values-zh-rCN/android_strings.xml"))
        assertTrue(androidEn["android_more_license_notice_body"]!!.contains("starriv/vicu"))
        assertTrue(androidEn["android_more_license_notice_body"]!!.contains("LICENSE"))
        assertTrue(androidZh["android_more_license_notice_body"]!!.contains("starriv/vicu"))
        assertTrue(androidZh["android_more_license_notice_body"]!!.contains("LICENSE"))
    }

    @Test
    fun `ongoing notification engine handles working to terminal lifecycle without crashing`() {
        val engine = NotificationDispatchEngine()
        val nowMs = 1_765_200_000_000L
        val working = AlpacaOrder(
            id = "o1",
            symbol = "AAPL",
            quantity = "5",
            filledQuantity = "2",
            limitPrice = "220.00",
            side = "buy",
            type = "limit",
            status = "partially_filled",
            updatedAt = "2026-12-08T15:00:00Z",
        )
        val ongoing = engine.reconcileOrders(listOf(working), LiveActivitySettings.DEFAULT, isChinese = true, nowMs = nowMs)
        assertTrue(ongoing is OngoingOrderNotificationAction.ShowOngoing)
        val terminal = engine.reconcileOrders(
            listOf(working.copy(status = "canceled")),
            LiveActivitySettings.DEFAULT,
            isChinese = true,
            nowMs = nowMs,
        )
        assertTrue(terminal is OngoingOrderNotificationAction.ShowTerminal)

        val suppressedPrefs = AppNotificationPreferences(isEnabled = false)
        assertEquals(null, engine.evaluateOrderSubmitted(working, suppressedPrefs, isChinese = false))
    }
}
