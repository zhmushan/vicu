package com.zhmushan.vicu.share

import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.designsystem.share.RecordingPosterCanvas
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetPositionShareScope
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.ThemeBriefSlot
import com.zhmushan.vicu.core.model.ThemeHeat
import com.zhmushan.vicu.core.model.ThemeMember
import com.zhmushan.vicu.core.model.ThemeMemberQuote
import com.zhmushan.vicu.core.model.ThemeQuoteSummary
import com.zhmushan.vicu.core.model.ThemeSharePayloadModel
import com.zhmushan.vicu.feature.share.AssetPositionSharePayload
import com.zhmushan.vicu.feature.share.AssetSharePayload
import com.zhmushan.vicu.feature.share.PositionsSharePayload
import com.zhmushan.vicu.feature.share.SharePosterRenderer
import com.zhmushan.vicu.feature.share.SharePosterStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import javax.imageio.ImageIO

class SharePosterJvmRenderTest {

    private fun sampleAssetPayload() = AssetSharePayload(
        symbol = "NVDA",
        displayName = "NVIDIA Corporation",
        exchange = "NASDAQ",
        assetClass = "us_equity",
        range = AssetChartRange.ONE_DAY,
        points = (0 until 32).map { i ->
            val p = 132.0 + i * 0.18 + if (i % 3 == 0) 0.4 else -0.2
            FinancialChartPoint.ohlc(
                epochMillis = 1_733_667_000_000L + i * 300_000L,
                x = i.toDouble(),
                open = p - 0.3,
                high = p + 0.5,
                low = p - 0.5,
                close = p,
                volume = 250_000.0 + i * 5_000.0,
            )
        },
        tradeMarkers = emptyList(),
        showsTradeMarkers = false,
        currentPrice = BigDecimal("138.45"),
        priceChange = BigDecimal("3.30"),
        percentChangeFraction = BigDecimal("0.0244"),
        isPositive = true,
        open = BigDecimal("135.15"),
        high = BigDecimal("139.20"),
        low = BigDecimal("134.80"),
        volume = BigDecimal("42850000"),
        updatedAtEpochMs = 1_733_676_600_000L,
    )

    private fun samplePositionPayload() = AssetPositionSharePayload(
        symbol = "AAPL",
        displayName = "Apple Inc.",
        exchange = "NASDAQ",
        position = AlpacaPosition(
            symbol = "AAPL",
            quantity = "25",
            averageEntryPrice = "198.40",
            currentPrice = "224.80",
            marketValue = "5620.00",
            costBasis = "4960.00",
            unrealizedPl = "660.00",
            unrealizedPlpc = "0.1331",
            unrealizedIntradayPl = "142.50",
            unrealizedIntradayPlpc = "0.0260",
        ),
        capturedAtEpochMs = 1_733_676_600_000L,
    )

    private fun samplePositionsPayload() = PositionsSharePayload(
        positions = listOf(
            samplePositionPayload().position,
            AlpacaPosition(
                symbol = "MSFT",
                quantity = "10",
                averageEntryPrice = "405.00",
                currentPrice = "428.00",
                marketValue = "4280.00",
                costBasis = "4050.00",
                unrealizedPl = "230.00",
                unrealizedPlpc = "0.0568",
            ),
            AlpacaPosition(
                symbol = "GOOGL",
                quantity = "15",
                averageEntryPrice = "175.00",
                currentPrice = "182.00",
                marketValue = "2730.00",
                costBasis = "2625.00",
                unrealizedPl = "105.00",
                unrealizedPlpc = "0.0400",
            ),
        ),
        account = AlpacaAccount(id = "acct-1", equity = "25400.00", currency = "USD"),
        capturedAtEpochMs = 1_733_676_600_000L,
    )

    private fun sampleThemePayload(memberCount: Int, includeBrief: Boolean, isChinese: Boolean): ThemeSharePayloadModel {
        val members = (1..memberCount).map { idx ->
            ThemeMember(
                symbol = "TK$idx",
                name = "Theme Stock $idx",
                quote = ThemeMemberQuote(
                    symbol = "TK$idx",
                    lastPrice = BigDecimal(100 + idx),
                    changePercent = BigDecimal(if (idx % 3 == 0) -idx else idx).divide(BigDecimal("2")),
                ),
            )
        }
        val quote = ThemeQuoteSummary(
            changePercent = BigDecimal("2.84"),
            advancers = (memberCount * 2) / 3,
            decliners = memberCount - (memberCount * 2) / 3,
            total = memberCount,
            asOfIso = "2026-12-08T15:00:00Z",
            sessionDateIso = "2026-12-08",
        )
        val brief = if (includeBrief) {
            CloudThemeBrief(
                slug = "ai-infra",
                sessionDateIso = "2026-12-08",
                driverEn = "Cloud capex revision pushes compute suppliers higher",
                driverZh = "云厂商上调资本开支预期带动算力链走强",
                breadthEn = "Advancers outpaced decliners 2:1 across the basket",
                breadthZh = "成分股涨跌比达到 2:1，龙头放量突破",
                slot = ThemeBriefSlot.INTRADAY,
            )
        } else {
            null
        }
        return ThemeSharePayloadModel.create(
            theme = InvestmentTheme(
                id = "ai-infra",
                title = if (isChinese) "AI 算力基础设施" else "AI Infrastructure",
                heat = ThemeHeat(rank = 1, score = BigDecimal("94"), sessionDateIso = "2026-12-08"),
            ),
            quote = quote,
            members = members,
            cloudBrief = brief,
            isChinese = isChinese,
            capturedAtEpochMs = 1_733_676_600_000L,
        )
    }

    private fun assertValidPng(canvas: JvmAwtPosterCanvas, expectedW: Int, expectedH: Int) {
        val bytes = canvas.toPngBytes()
        assertTrue("PNG bytes must be non-trivial", bytes.size > 4_000)
        // Standard PNG signature: 89 50 4E 47 0D 0A 1A 0A
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals(0x50.toByte(), bytes[1])
        assertEquals(0x4E.toByte(), bytes[2])
        assertEquals(0x47.toByte(), bytes[3])
        val decoded = ImageIO.read(bytes.inputStream())
        assertEquals(expectedW, decoded.width)
        assertEquals(expectedH, decoded.height)
        assertTrue("Poster should contain substantial non-background pixels", canvas.nonBackgroundCoverage() > 0.03)
    }

    @Test
    fun `all four posters render valid PNGs in Light and Dark with expected luminance shift`() {
        val en = SharePosterStrings.forLocale(isChinese = false)
        val zh = SharePosterStrings.forLocale(isChinese = true)

        for (isDark in listOf(false, true)) {
            val assetCanvas = JvmAwtPosterCanvas(SharePosterRenderer.STANDARD_WIDTH, SharePosterRenderer.STANDARD_HEIGHT)
            val assetRecorder = RecordingPosterCanvas(assetCanvas)
            SharePosterRenderer.renderAssetShare(assetRecorder, sampleAssetPayload(), if (isDark) zh else en, isDark)
            assertValidPng(assetCanvas, 1080, 1350)
            assertTrue(assetRecorder.polylineCount >= 1)
            assertTrue(assetRecorder.drawnTexts.contains("NVDA"))
            assetCanvas.dispose()

            val posCanvas = JvmAwtPosterCanvas(SharePosterRenderer.STANDARD_WIDTH, SharePosterRenderer.STANDARD_HEIGHT)
            SharePosterRenderer.renderAssetPositionShare(
                posCanvas,
                samplePositionPayload(),
                AssetPositionShareScope.POSITION,
                hideAmounts = false,
                strings = if (isDark) zh else en,
                isDark = isDark,
            )
            assertValidPng(posCanvas, 1080, 1350)
            posCanvas.dispose()

            val portfolioCanvas = JvmAwtPosterCanvas(SharePosterRenderer.STANDARD_WIDTH, SharePosterRenderer.STANDARD_HEIGHT)
            val portfolioRecorder = RecordingPosterCanvas(portfolioCanvas)
            SharePosterRenderer.renderPositionsShare(
                portfolioRecorder,
                samplePositionsPayload(),
                hideAmounts = false,
                strings = if (isDark) zh else en,
                isDark = isDark,
            )
            assertValidPng(portfolioCanvas, 1080, 1350)
            assertTrue(portfolioRecorder.arcCount >= 1)
            portfolioCanvas.dispose()

            val themeCanvas = JvmAwtPosterCanvas(SharePosterRenderer.THEME_WIDTH, SharePosterRenderer.THEME_HEIGHT)
            SharePosterRenderer.renderThemeShare(
                themeCanvas,
                sampleThemePayload(memberCount = 18, includeBrief = true, isChinese = isDark),
                strings = if (isDark) zh else en,
                isDark = isDark,
            )
            assertValidPng(themeCanvas, 1200, 1600)
            themeCanvas.dispose()
        }

        val lightCanvas = JvmAwtPosterCanvas(SharePosterRenderer.STANDARD_WIDTH, SharePosterRenderer.STANDARD_HEIGHT)
        val darkCanvas = JvmAwtPosterCanvas(SharePosterRenderer.STANDARD_WIDTH, SharePosterRenderer.STANDARD_HEIGHT)
        SharePosterRenderer.renderAssetShare(lightCanvas, sampleAssetPayload(), en, isDark = false)
        SharePosterRenderer.renderAssetShare(darkCanvas, sampleAssetPayload(), en, isDark = true)
        assertTrue(
            "Light poster luminance (${lightCanvas.meanLuminance()}) must exceed Dark (${darkCanvas.meanLuminance()})",
            lightCanvas.meanLuminance() > darkCanvas.meanLuminance() + 0.4,
        )
        lightCanvas.dispose()
        darkCanvas.dispose()
    }

    @Test
    fun `hideAmounts masks dollar figures while preserving percentage strings on position and portfolio posters`() {
        val en = SharePosterStrings.forLocale(isChinese = false)
        val visiblePos = RecordingPosterCanvas(JvmAwtPosterCanvas(1080, 1350))
        val hiddenPos = RecordingPosterCanvas(JvmAwtPosterCanvas(1080, 1350))

        SharePosterRenderer.renderAssetPositionShare(
            visiblePos,
            samplePositionPayload(),
            AssetPositionShareScope.POSITION,
            hideAmounts = false,
            strings = en,
            isDark = true,
        )
        SharePosterRenderer.renderAssetPositionShare(
            hiddenPos,
            samplePositionPayload(),
            AssetPositionShareScope.POSITION,
            hideAmounts = true,
            strings = en,
            isDark = true,
        )

        assertTrue(visiblePos.drawnTexts.any { it.contains("$660.00") })
        assertFalse("Dollar P/L must be masked", hiddenPos.drawnTexts.any { it.contains("$660.00") })
        assertTrue("Percentage P/L must stay visible", hiddenPos.drawnTexts.any { it.contains("+13.31%") })
        assertTrue(hiddenPos.drawnTexts.contains(en.amountsHiddenLabel))

        val visiblePortfolio = RecordingPosterCanvas(JvmAwtPosterCanvas(1080, 1350))
        val hiddenPortfolio = RecordingPosterCanvas(JvmAwtPosterCanvas(1080, 1350))
        SharePosterRenderer.renderPositionsShare(visiblePortfolio, samplePositionsPayload(), hideAmounts = false, strings = en, isDark = false)
        SharePosterRenderer.renderPositionsShare(hiddenPortfolio, samplePositionsPayload(), hideAmounts = true, strings = en, isDark = false)

        assertTrue(visiblePortfolio.drawnTexts.any { it.contains("$995.00") })
        assertFalse(hiddenPortfolio.drawnTexts.any { it.contains("$995.00") })
        assertTrue(hiddenPortfolio.drawnTexts.any { it.contains("%") })
        assertTrue(hiddenPortfolio.drawnTexts.contains(en.amountsHiddenLabel))
    }

    @Test
    fun `theme share handles zero, one, three, eighteen, and twenty-four member counts across EN and zh-CN`() {
        val en = SharePosterStrings.forLocale(isChinese = false)
        val zh = SharePosterStrings.forLocale(isChinese = true)

        for (count in listOf(0, 1, 3, 18, 24)) {
            val cEn = JvmAwtPosterCanvas(1200, 1600)
            val rEn = RecordingPosterCanvas(cEn)
            SharePosterRenderer.renderThemeShare(rEn, sampleThemePayload(count, includeBrief = count % 2 == 0, isChinese = false), en, isDark = false)
            assertValidPng(cEn, 1200, 1600)
            cEn.dispose()

            val cZh = JvmAwtPosterCanvas(1200, 1600)
            val rZh = RecordingPosterCanvas(cZh)
            SharePosterRenderer.renderThemeShare(rZh, sampleThemePayload(count, includeBrief = true, isChinese = true), zh, isDark = true)
            assertValidPng(cZh, 1200, 1600)
            assertTrue(rZh.drawnTexts.any { it.contains("AI 算力基础设施") })
            assertTrue(rEn.drawnTexts != rZh.drawnTexts)
            cZh.dispose()
        }
    }
}
