package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class SharePosterDomainTest {

    @Test
    fun `zero boundary signedPercent normalizes negative dust to +0_00 percent`() {
        assertEquals("+0.00%", AppFormatting.signedPercent(BigDecimal("-0.00001")))
        assertEquals("+0.00%", AppFormatting.signedPercent(BigDecimal("-0.0")))
        assertEquals("+2.44%", AppFormatting.signedPercent(BigDecimal("0.0244")))
    }

    @Test
    fun `asset position share selects intraday vs position scope matching upstream tests`() {
        val intradayMoving = AlpacaPosition(
            symbol = "NVDA",
            quantity = "10",
            averageEntryPrice = "120.00",
            currentPrice = "135.00",
            marketValue = "1350.00",
            costBasis = "1200.00",
            unrealizedPl = "150.00",
            unrealizedPlpc = "0.125",
            unrealizedIntradayPl = "25.00",
            unrealizedIntradayPlpc = "0.0188",
        )
        assertEquals(AssetPositionShareScope.INTRADAY, AssetPositionShareScope.defaultScope(intradayMoving))

        val flatTodayOnlyPosition = intradayMoving.copy(
            unrealizedIntradayPl = "0",
            unrealizedIntradayPlpc = "0",
            changeToday = "0",
            lastDayPrice = "135.00",
        )
        assertEquals(AssetPositionShareScope.POSITION, AssetPositionShareScope.defaultScope(flatTodayOnlyPosition))
    }

    @Test
    fun `short position fallback calculation flips gain direction cleanly`() {
        val shortPos = AlpacaPosition(
            symbol = "TSLA",
            side = "short",
            quantity = "-5",
            averageEntryPrice = "250.00",
            currentPrice = "230.00",
            lastDayPrice = "240.00",
            changeToday = "-0.041666",
            marketValue = "-1150.00",
            costBasis = "-1250.00",
        )
        val intraday = AssetPositionShareScope.INTRADAY.performance(shortPos)
        // Price dropped from 240 -> 230 on 5 short shares => +$50 profit
        assertNotNull(intraday.amount)
        assertEquals(BigDecimal("50.00"), intraday.amount!!.setScale(2))
        assertTrue(intraday.isPositive)
    }

    @Test
    fun `theme share payload matches brief date rejects invalid ISO date and collapses overflow tiles`() {
        val theme = InvestmentTheme(
            id = "ai-compute",
            title = "AI Infrastructure",
            heat = ThemeHeat(rank = 1, score = BigDecimal("92"), sessionDateIso = "2026-12-08"),
        )
        val quote = ThemeQuoteSummary(
            changePercent = BigDecimal("3.45"),
            advancers = 18,
            decliners = 4,
            total = 22,
            asOfIso = "2026-12-08T14:30:00Z",
            sessionDateIso = "2026-12-08",
        )
        val members = (1..24).map { i ->
            ThemeMember(
                symbol = "SYM$i",
                quote = ThemeMemberQuote(symbol = "SYM$i", changePercent = BigDecimal(i).divide(BigDecimal("2"))),
            )
        }
        val matchingBrief = CloudThemeBrief(
            slug = "ai-compute",
            sessionDateIso = "2026-12-08",
            driverEn = "GPU orders accelerated",
            driverZh = "算力订单加速",
            slot = ThemeBriefSlot.INTRADAY,
        )
        val staleBrief = matchingBrief.copy(sessionDateIso = "2026-12-07")

        val withMatch = ThemeSharePayloadModel.create(theme, quote, members, matchingBrief, isChinese = false)
        assertNotNull(withMatch.brief)
        assertEquals(ThemeSharePayloadModel.COMPACT_MAX_TILE_COUNT, withMatch.tiles.size)
        assertEquals("+7", withMatch.tiles.last().label)
        assertNull(withMatch.tiles.last().changePercent)

        val withStale = ThemeSharePayloadModel.create(theme, quote, members, staleBrief, isChinese = false)
        assertNull(withStale.brief)
        assertEquals(ThemeSharePayloadModel.MAX_TILE_COUNT, withStale.tiles.size)

        // Rejects invalid calendar date like 2026-02-30 and falls back to capture date
        val capturedAtMs = AlpacaDateParser.parseEpochMillis("2026-12-08T15:00:00Z")!!
        val formattedInvalid = ThemeSharePayloadModel.sessionDateText(
            iso = "2026-02-30",
            isChinese = false,
            nowEpochMs = capturedAtMs,
        )
        assertEquals("Dec 8, 2026", formattedInvalid)
        assertEquals("0.00%", ThemeSharePayloadModel.formattedPercent(BigDecimal("-0.004")))
        assertEquals("+0.01%", ThemeSharePayloadModel.formattedPercent(BigDecimal("0.006")))
    }

    @Test
    fun `positions share calculator and market dynamics meta resolve without mixing`() {
        val positions = (1..8).map { i ->
            AlpacaPosition(
                symbol = "T$i",
                quantity = i.toString(),
                marketValue = (i * 1000).toString(),
                costBasis = (i * 900).toString(),
                unrealizedPl = (i * 100).toString(),
            )
        }
        val slices = PositionsShareCalculator.allocationSlices(positions, limit = 6, otherLabel = "Others")
        assertEquals(6, slices.size)
        assertEquals("Others", slices.last().title)

        val pulseOnlyTs = CloudMarketPulse(
            slot = ThemeBriefSlot.INTRADAY,
            generatedAtIso = "2026-12-08T14:15:00Z",
        )
        val temp = CloudMarketTemperature(
            score = BigDecimal("64.2"),
            slot = ThemeBriefSlot.POST_MARKET,
            generatedAtIso = "2026-12-08T21:15:00Z",
        )
        val meta = MarketDynamicsMeta.resolve(pulseOnlyTs, temp)
        assertEquals(ThemeBriefSlot.INTRADAY, meta.slot)
        assertEquals("2026-12-08T14:15:00Z", meta.generatedAtIso)

        val metaFromTemp = MarketDynamicsMeta.resolve(CloudMarketPulse(slot = ThemeBriefSlot.PRE_MARKET), temp)
        assertEquals(ThemeBriefSlot.POST_MARKET, metaFromTemp.slot)
        assertEquals("2026-12-08T21:15:00Z", metaFromTemp.generatedAtIso)
    }
}
