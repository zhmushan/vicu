package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class HomeAllocationAndTemperatureTest {
    @Test
    fun allocationComputesGrossWeightsAndExcludesNegativeMarginCash() {
        val account = AlpacaAccount(
            id = "acc-1",
            equity = "10000.00",
            cash = "-2500.00",
            buyingPower = "15000.00",
            shortMarketValue = "-3000.00",
            multiplier = "2",
        )
        val positions = listOf(
            AlpacaPosition(symbol = "NVDA", marketValue = "7500.00", assetClass = "us_equity"),
            AlpacaPosition(symbol = "QQQ", marketValue = "-2500.00", assetClass = "us_equity"),
        )
        val breakdown = PortfolioAllocationCalculator.compute(account, positions)
        assertTrue(breakdown.isMarginActive)
        // Gross = 7500 (Stocks) + 2500 (ETFs short abs) = 10000; negative cash is excluded as a slice.
        assertEquals(0, BigDecimal("10000.00").compareTo(breakdown.totalGrossExposure))
        assertEquals(
            listOf(PortfolioAllocationCategory.STOCKS, PortfolioAllocationCategory.ETFS),
            breakdown.segments.map { it.category },
        )
        assertEquals(0, BigDecimal("75.0000").compareTo(breakdown.segments[0].percentOfGross))
        assertEquals(0, BigDecimal("25.0000").compareTo(breakdown.segments[1].percentOfGross))
    }

    @Test
    fun allocationIncludesPositiveCashSliceWithoutMargin() {
        val account = AlpacaAccount(
            id = "acc-2",
            equity = "10000.00",
            cash = "2000.00",
            buyingPower = "2000.00",
            shortMarketValue = "0.00",
            multiplier = "1",
        )
        val positions = listOf(
            AlpacaPosition(symbol = "AAPL", marketValue = "8000.00", assetClass = "us_equity"),
        )
        val breakdown = PortfolioAllocationCalculator.compute(account, positions)
        assertFalse(breakdown.isMarginActive)
        assertEquals(
            listOf(PortfolioAllocationCategory.STOCKS, PortfolioAllocationCategory.CASH),
            breakdown.segments.map { it.category },
        )
        assertEquals(0, BigDecimal("80.0000").compareTo(breakdown.segments[0].percentOfGross))
        assertEquals(0, BigDecimal("20.0000").compareTo(breakdown.segments[1].percentOfGross))
    }

    @Test
    fun temperatureBandsValidHistoryAndNegativeZeroFormatting() {
        assertEquals(MarketTemperatureLevel.FREEZING, MarketTemperatureLevel.fromScore(BigDecimal("12.0")))
        assertEquals(MarketTemperatureLevel.COLD, MarketTemperatureLevel.fromScore(BigDecimal("25.0")))
        assertEquals(MarketTemperatureLevel.MILD, MarketTemperatureLevel.fromScore(BigDecimal("50.0")))
        assertEquals(MarketTemperatureLevel.WARM, MarketTemperatureLevel.fromScore(BigDecimal("72.0")))
        assertEquals(MarketTemperatureLevel.HOT, MarketTemperatureLevel.fromScore(BigDecimal("94.0")))

        assertEquals("0.0%", BigDecimalMath.formatSignedFigure(BigDecimal("-0.004"), decimals = 1, suffix = "%"))
        assertEquals("+1.5%", BigDecimalMath.formatSignedFigure(BigDecimal("1.54"), decimals = 1, suffix = "%"))
        assertEquals("-2.3", BigDecimalMath.formatSignedFigure(BigDecimal("-2.31"), decimals = 1, suffix = ""))

        val temp = CloudMarketTemperature(
            score = BigDecimal("63.4"),
            history = listOf(
                MarketTemperaturePoint("bad-date", BigDecimal("40")),
                MarketTemperaturePoint("2026-04-02", BigDecimal("61")),
                MarketTemperaturePoint("2026-04-01", BigDecimal("58")),
                MarketTemperaturePoint("", BigDecimal("50")),
            ),
        )
        assertEquals(listOf("2026-04-01", "2026-04-02"), temp.validHistory.map { it.dateIso })
    }

    @Test
    fun themeSortingAndVersionedRaceProtection() {
        val ai = InvestmentTheme(
            id = "ai",
            title = "AI Chips",
            heat = ThemeHeat(rank = 1, score = BigDecimal("95")),
            quote = ThemeQuoteSummary(BigDecimal("1.2"), advancers = 8, decliners = 2, total = 10),
        )
        val biotech = InvestmentTheme(
            id = "bio",
            title = "Biotech",
            heat = ThemeHeat(rank = 3, score = BigDecimal("60")),
            quote = ThemeQuoteSummary(BigDecimal("3.8"), advancers = 6, decliners = 4, total = 10),
        )
        val energy = InvestmentTheme(
            id = "en",
            title = "Clean Energy",
            heat = null,
            quote = ThemeQuoteSummary(BigDecimal("-1.4"), advancers = 2, decliners = 8, total = 10),
        )

        assertEquals(listOf("ai", "bio", "en"), InvestmentThemeList.sort(listOf(energy, biotech, ai), InvestmentThemeSort.HOT).map { it.id })
        assertEquals(listOf("bio", "ai", "en"), InvestmentThemeList.sort(listOf(ai, energy, biotech), InvestmentThemeSort.GAINERS).map { it.id })
        assertEquals(listOf("en", "ai", "bio"), InvestmentThemeList.sort(listOf(ai, energy, biotech), InvestmentThemeSort.LOSERS).map { it.id })
        assertEquals(listOf("ai", "bio", "en"), InvestmentThemeList.sort(listOf(energy, biotech, ai), InvestmentThemeSort.BREADTH).map { it.id })

        // Versioned race: live WS version 10 clears "ai" quote (quote = null); stale cache (version 0) MUST NOT resurrect it.
        var quotes = mapOf(
            "ai" to VersionedThemeQuote(version = 10L, quote = null),
        )
        quotes = InvestmentThemeList.applyCachedQuotesIfAbsent(listOf(ai, energy), quotes)
        assertNull(quotes["ai"]?.quote)
        assertEquals(10L, quotes["ai"]?.version)
        assertEquals(BigDecimal("-1.4"), quotes["en"]?.quote?.changePercent)

        // Older WS frame (version 5 < 10) is ignored; newer WS frame (version 11) applies.
        quotes = InvestmentThemeList.applyQuotesFrame(
            ThemeQuotesFrame(
                version = 5L,
                quotesBySlug = mapOf("ai" to ThemeQuoteSummary(BigDecimal("9.9"), 10, 0, 0, 10)),
            ),
            quotes,
        )
        assertNull(quotes["ai"]?.quote)

        // Newer REST detail does not resurrect an explicit null clear held at a newer quotes version.
        val clearedDetail = InvestmentThemeDetail(theme = ai)
        val (mergedDetails, mergedQuotes) = InvestmentThemeList.mergeDetailFromRest(
            slug = "ai",
            incoming = clearedDetail,
            restQuotesVersion = 5L,
            existingDetails = emptyMap(),
            existingQuotes = quotes,
        )
        assertNull(mergedDetails["ai"]?.detail?.theme?.quote)
        assertNull(mergedQuotes["ai"]?.quote)

        // Newer WS detail frame with null summary clears held quote & detail summary cleanly.
        val (_, frameClearedQuotes) = InvestmentThemeList.applyDetailFrame(
            frame = ThemeDetailFrame(slug = "ai", version = 12L, summary = null, membersBySymbol = emptyMap()),
            existingDetails = mergedDetails,
            existingQuotes = mapOf("ai" to VersionedThemeQuote(11L, ai.quote)),
        )
        assertNull(frameClearedQuotes["ai"]?.quote)
    }
}
