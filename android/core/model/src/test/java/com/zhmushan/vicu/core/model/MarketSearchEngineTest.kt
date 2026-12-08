package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class MarketSearchEngineTest {
    private fun asset(
        symbol: String,
        name: String,
        exchange: String = "NASDAQ",
        assetClass: String = "us_equity",
        fractionable: Boolean = true,
    ) = SearchableAssetRecord(
        symbol = symbol,
        name = name,
        exchange = exchange,
        assetClass = assetClass,
        tradable = true,
        marginable = true,
        shortable = true,
        fractionable = fractionable,
    )

    @Test
    fun exactSymbolBeatsBoostedPrefixMatch() {
        val index = MarketSearchIndex(
            listOf(
                asset("AAPL", "Apple Inc."),
                asset("AALR", "American Air Lines Related Holdings", exchange = "NYSE"),
                asset("AAL", "American Airlines Group Inc."),
            ),
        )
        // AALR is owned (-40 boost), yet exact query "AAL" must still rank AAL first (score 0).
        val results = index.search(
            query = "AAL",
            ownedSymbols = setOf("AALR"),
        )
        assertEquals(listOf("AAL", "AALR"), results.map { it.symbol })
    }

    @Test
    fun heldAndFavoriteBoostOrderingRespectsHierarchy() {
        val index = MarketSearchIndex(
            listOf(
                asset("APPF", "AppFolio Inc"),
                asset("APPN", "Appian Corporation"),
                asset("APPL", "Example Holding Corp"),
            ),
        )
        val results = index.search(
            query = "APP",
            ownedSymbols = setOf("APPL"),
            favoriteSymbols = setOf("APPN"),
        )
        // Base prefix score is 104 for all 4-char symbols, so held (-40) beats favorite (-22) beats neutral (0).
        assertEquals(listOf("APPL", "APPN", "APPF"), results.map { it.symbol })
    }

    @Test
    fun otcExchangeIsPenalizedBehindMajorExchange() {
        val index = MarketSearchIndex(
            listOf(
                asset("ACME", "Acme OTC Ltd", exchange = "OTC"),
                asset("ACMR", "ACM Research Inc", exchange = "NASDAQ"),
            ),
        )
        val results = index.search(query = "ACM")
        assertEquals(listOf("ACMR", "ACME"), results.map { it.symbol })
    }

    @Test
    fun compactSymbolMatchesDashAndDotTickersAndLooksLikeTicker() {
        val index = MarketSearchIndex(
            listOf(
                asset("BRK.B", "Berkshire Hathaway Inc. Class B", exchange = "NYSE"),
            ),
        )
        assertEquals(listOf("BRK.B"), index.search("BRK-B").map { it.symbol })
        assertEquals(listOf("BRK.B"), index.search("BRKB").map { it.symbol })
        assertTrue(MarketSearchIndex.looksLikeTicker("brk.b"))
        assertTrue(MarketSearchIndex.looksLikeTicker("NVDA"))
        assertFalse(MarketSearchIndex.looksLikeTicker("artificial intelligence"))
        assertFalse(MarketSearchIndex.looksLikeTicker(""))
    }

    @Test
    fun shortQuerySkipsInfixWhileThreeCharMatchesInfix() {
        val index = MarketSearchIndex(
            listOf(
                asset("NVDA", "NVIDIA Corporation"),
                asset("CRWD", "CrowdStrike Holdings"),
            ),
        )
        // 2-char "VD" skips infix matching on NVDA.
        assertTrue(index.search("VD").isEmpty())
        // 3-char "VDA" matches NVDA infix.
        assertEquals(listOf("NVDA"), index.search("VDA").map { it.symbol })
        // 1-char "N" hits 1-char bucket for NVDA.
        assertEquals(listOf("NVDA"), index.search("N").map { it.symbol })

        // Repeated first letter across multiple words must never produce duplicate hits on 1-char lookup.
        val dedupIndex = MarketSearchIndex(
            listOf(asset("MMM", "Minnesota Mining Manufacturing")),
        )
        assertEquals(listOf("MMM"), dedupIndex.search("M").map { it.symbol })
    }

    @Test
    fun savedScopeFastPathFiltersToOwnedAndFavoriteAndSkipsOptions() {
        val index = MarketSearchIndex(
            listOf(
                asset("NVDA", "NVIDIA Corp"),
                asset("AMD", "Advanced Micro Devices"),
                asset("QQQ", "Invesco QQQ Trust", assetClass = "etf"),
                asset("NVDA260618C00150000", "NVDA Call Option", assetClass = "us_option"),
            ),
        )
        assertFalse(index.containsSymbol("NVDA260618C00150000"))

        val savedAll = index.search(
            query = "",
            scope = MarketSearchScope.SAVED,
            ownedSymbols = setOf("AMD"),
            favoriteSymbols = setOf("QQQ"),
        )
        assertEquals(listOf("AMD", "QQQ"), savedAll.map { it.symbol })

        val etfs = index.search(query = "", scope = MarketSearchScope.ETF)
        assertEquals(listOf("QQQ"), etfs.map { it.symbol })
    }

    @Test
    fun largeCatalogSearchLatencyStaysFast() {
        val records = (0 until 12_000).map { i ->
            asset(
                symbol = "SYM$i",
                name = "Test Holdings Corp Number $i",
                exchange = if (i % 5 == 0) "NYSE" else "NASDAQ",
                fractionable = i % 2 == 0,
            )
        }
        val index = MarketSearchIndex(records)
        assertEquals(12_000, index.size)

        val startNs = System.nanoTime()
        val hits = index.search("SYM123")
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertTrue(hits.any { it.symbol == "SYM123" })
        assertTrue("Expected < 250ms search time, took ${elapsedMs}ms", elapsedMs < 250L)
    }

    @Test
    fun themeMatcherAndWatchlistSymbolParserBehaveDeterministically() {
        val themes = listOf(
            InvestmentTheme(
                id = "ai-infra",
                title = "AI Infrastructure",
                subtitle = "Data centers & GPUs",
                sampleTickers = listOf("NVDA", "AVGO"),
                heat = ThemeHeat(rank = 1, score = BigDecimal("92.4")),
            ),
            InvestmentTheme(
                id = "cyber",
                title = "Cybersecurity",
                subtitle = "Zero-trust cloud defense",
                sampleTickers = listOf("CRWD", "PANW"),
                heat = ThemeHeat(rank = 3, score = BigDecimal("78.1")),
            ),
        )
        assertEquals(listOf("ai-infra"), MarketSearchThemeMatcher.matchThemes("NVDA", themes).map { it.id })
        assertEquals(
            listOf("AAPL", "MSFT", "BRK.B", "BRK-A"),
            WatchlistSymbolParser.parse(" aapl, msft\nbrk.b; brk-a AAPL @bad SYMBOLTOOLONG12345"),
        )
    }
}
