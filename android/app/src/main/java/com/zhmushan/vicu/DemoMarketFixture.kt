package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.AlpacaCalendarDay
import com.zhmushan.vicu.core.model.AlpacaClock
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.model.AlpacaWatchlistAsset
import com.zhmushan.vicu.core.model.BrokerMarketSchedule
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.MarketActiveSymbol
import com.zhmushan.vicu.core.model.MarketIndexQuote
import com.zhmushan.vicu.core.model.MarketMover
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.MarketSessionKind
import com.zhmushan.vicu.core.model.MarketTemperatureComponent
import com.zhmushan.vicu.core.model.MarketTemperatureKind
import com.zhmushan.vicu.core.model.MarketTemperatureLevel
import com.zhmushan.vicu.core.model.MarketTemperaturePoint
import com.zhmushan.vicu.core.model.SearchableAssetRecord
import com.zhmushan.vicu.core.model.ThemeHeat
import com.zhmushan.vicu.core.model.ThemeMember
import com.zhmushan.vicu.core.model.ThemeMemberQuote
import com.zhmushan.vicu.core.model.ThemeQuoteSummary
import com.zhmushan.vicu.core.model.VicuLiveQuoteUpdate
import java.math.BigDecimal

/**
 * Deterministic read-only Demo fixture for Markets, Temperature, Themes (with ThemeHeat),
 * Hybrid Search catalog, and Multi-Watchlist previews.
 */
object DemoMarketFixture {
    val marketSchedule: BrokerMarketSchedule = BrokerMarketSchedule(
        clock = AlpacaClock(
            timestamp = "2026-04-02T14:45:00Z",
            isMarketDay = true,
            isOpen = true,
            nextOpen = "2026-04-03T13:30:00Z",
            nextClose = "2026-04-02T20:00:00Z",
            phase = "open",
            phaseUntil = "2026-04-02T20:00:00Z",
        ),
        calendar = listOf(
            AlpacaCalendarDay(
                date = "2026-04-02",
                coreStart = "09:30",
                coreEnd = "16:00",
                preStart = "04:00",
                preEnd = "09:30",
                postStart = "16:00",
                postEnd = "20:00",
            ),
        ),
        overnightCalendar = listOf(
            AlpacaCalendarDay(date = "2026-04-02", coreStart = "20:00", coreEnd = "04:00"),
        ),
    )

    val indexQuotes: List<MarketIndexQuote> = listOf(
        MarketIndexQuote(
            symbol = "SPY",
            indexName = "S&P 500",
            price = BigDecimal("574.82"),
            prevClose = BigDecimal("569.40"),
            change = BigDecimal("5.42"),
            changePercent = BigDecimal("0.95"),
            session = MarketSessionKind.REGULAR,
        ),
        MarketIndexQuote(
            symbol = "QQQ",
            indexName = "Nasdaq 100",
            price = BigDecimal("522.35"),
            prevClose = BigDecimal("515.05"),
            change = BigDecimal("7.30"),
            changePercent = BigDecimal("1.42"),
            session = MarketSessionKind.REGULAR,
        ),
        MarketIndexQuote(
            symbol = "DIA",
            indexName = "Dow 30",
            price = BigDecimal("432.16"),
            prevClose = BigDecimal("430.90"),
            change = BigDecimal("1.26"),
            changePercent = BigDecimal("0.29"),
            session = MarketSessionKind.REGULAR,
        ),
    )

    val marketTemperature: CloudMarketTemperature = CloudMarketTemperature(
        score = BigDecimal("67.4"),
        previousScore = BigDecimal("63.1"),
        level = MarketTemperatureLevel.WARM,
        asOfIso = "2026-04-02T14:45:00Z",
        stale = false,
        summary = "Broadening mega-cap & semiconductor participation keeps risk appetite constructive with subdued volatility.",
        components = listOf(
            MarketTemperatureComponent(
                kind = MarketTemperatureKind.FEAR,
                label = "Volatility (VIX)",
                rawValue = BigDecimal("16.4"),
                score = BigDecimal("74.0"),
                detail = "VIX remains anchored below 18, signaling orderly hedging demand.",
            ),
            MarketTemperatureComponent(
                kind = MarketTemperatureKind.TREND,
                label = "20D Trend Slope",
                rawValue = BigDecimal("2.1"),
                score = BigDecimal("68.5"),
                detail = "SPY holds comfortably above its rising 20-day moving average.",
            ),
            MarketTemperatureComponent(
                kind = MarketTemperatureKind.BREADTH,
                label = "Advancers Breadth",
                rawValue = BigDecimal("61.8"),
                score = BigDecimal("63.0"),
                detail = "Positive advance/decline ratio across cyclical and tech sectors.",
            ),
            MarketTemperatureComponent(
                kind = MarketTemperatureKind.FLOW,
                label = "Net Capital Flow",
                rawValue = BigDecimal("1.8"),
                score = BigDecimal("66.0"),
                detail = "Institutional ETF inflows favor QQQ and semiconductor baskets.",
            ),
            MarketTemperatureComponent(
                kind = MarketTemperatureKind.OPTIONS,
                label = "Put / Call Ratio",
                rawValue = BigDecimal("0.82"),
                score = BigDecimal("70.0"),
                detail = "Balanced upside call skew without euphoric leverage.",
            ),
            MarketTemperatureComponent(
                kind = MarketTemperatureKind.HAVEN,
                label = "Safe Haven Demand",
                rawValue = BigDecimal("-0.4"),
                score = BigDecimal("62.8"),
                detail = "Mild treasury rotation matches steady equity allocation.",
            ),
        ),
        history = listOf(
            MarketTemperaturePoint("2026-03-20", BigDecimal("48.2")),
            MarketTemperaturePoint("2026-03-23", BigDecimal("51.0")),
            MarketTemperaturePoint("2026-03-24", BigDecimal("53.6")),
            MarketTemperaturePoint("2026-03-25", BigDecimal("55.8")),
            MarketTemperaturePoint("2026-03-26", BigDecimal("59.2")),
            MarketTemperaturePoint("2026-03-27", BigDecimal("57.4")),
            MarketTemperaturePoint("2026-03-30", BigDecimal("60.8")),
            MarketTemperaturePoint("2026-03-31", BigDecimal("61.9")),
            MarketTemperaturePoint("2026-04-01", BigDecimal("63.1")),
            MarketTemperaturePoint("2026-04-02", BigDecimal("67.4")),
        ),
    )

    val marketPulse: CloudMarketPulse = CloudMarketPulse(
        headline = "Semiconductors & Cloud AI Extend Rotation Ahead of Payrolls",
        summary = "Large-cap growth benchmarks are leading today's advance as NVDA, AVGO, and MSFT absorb institutional bids.",
        sessionLabel = "Regular Session",
        asOfIso = "2026-04-02T14:40:00Z",
        keyTakeaways = listOf(
            "QQQ +1.42% leads SPY +0.95% on semiconductor capex commentary.",
            "Breadth improved with 62% of tracked theme constituents positive.",
        ),
        providerName = "Vicu Intelligence",
    )

    val themes: List<InvestmentTheme> = listOf(
        InvestmentTheme(
            id = "ai-infrastructure",
            title = "AI Infrastructure",
            subtitle = "Hyperscale accelerators, networking & custom silicon",
            icon = "flame",
            memberCount = 14,
            sampleTickers = listOf("NVDA", "AVGO", "AMD", "SMCI", "MSFT"),
            quote = ThemeQuoteSummary(BigDecimal("2.84"), advancers = 11, decliners = 2, flat = 1, total = 14, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(1, BigDecimal("94.6"), "2026-04-02", BigDecimal("6.42"), BigDecimal("18.75")),
        ),
        InvestmentTheme(
            id = "edge-cloud-security",
            title = "Zero-Trust Cyber",
            subtitle = "Identity defense, SASE & cloud workload protection",
            icon = "shield",
            memberCount = 10,
            sampleTickers = listOf("CRWD", "PANW", "ZS", "NET"),
            quote = ThemeQuoteSummary(BigDecimal("1.92"), advancers = 8, decliners = 2, total = 10, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(2, BigDecimal("88.1"), "2026-04-02", BigDecimal("4.18"), BigDecimal("12.40")),
        ),
        InvestmentTheme(
            id = "nuclear-grid-power",
            title = "Grid & Nuclear Power",
            subtitle = "Baseload data-center power generation & uranium supply",
            icon = "bolt",
            memberCount = 9,
            sampleTickers = listOf("CEG", "VST", "CCJ", "ETN"),
            quote = ThemeQuoteSummary(BigDecimal("3.15"), advancers = 8, decliners = 1, total = 9, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(3, BigDecimal("84.5"), "2026-04-02", BigDecimal("7.05"), BigDecimal("15.20")),
        ),
        InvestmentTheme(
            id = "consumer-platforms",
            title = "Mega-Cap Platforms",
            subtitle = "Global consumer ecosystems & ad monetization",
            icon = "layers",
            memberCount = 8,
            sampleTickers = listOf("AAPL", "AMZN", "META", "GOOGL", "MSFT"),
            quote = ThemeQuoteSummary(BigDecimal("1.14"), advancers = 6, decliners = 2, total = 8, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(4, BigDecimal("79.3"), "2026-04-02", BigDecimal("2.85"), BigDecimal("7.90")),
        ),
        InvestmentTheme(
            id = "autonomous-ev",
            title = "Autonomy & EVs",
            subtitle = "Full self-driving fleets, lidar & battery storage",
            icon = "car",
            memberCount = 11,
            sampleTickers = listOf("TSLA", "RIVN", "ON", "MBLY"),
            quote = ThemeQuoteSummary(BigDecimal("-1.28"), advancers = 3, decliners = 8, total = 11, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(5, BigDecimal("73.8"), "2026-04-02", BigDecimal("-2.40"), BigDecimal("4.12")),
        ),
        InvestmentTheme(
            id = "defense-aerospace",
            title = "Defense Tech",
            subtitle = "Autonomous systems, telemetry & modern defense software",
            icon = "radar",
            memberCount = 9,
            sampleTickers = listOf("PLTR", "LMT", "RTX", "AVAV"),
            quote = ThemeQuoteSummary(BigDecimal("2.08"), advancers = 7, decliners = 2, total = 9, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(6, BigDecimal("71.2"), "2026-04-02", BigDecimal("3.92"), BigDecimal("11.15")),
        ),
        InvestmentTheme(
            id = "glp1-metabolic",
            title = "Metabolic Biotech",
            subtitle = "Next-generation peptide therapies & metabolic R&D",
            icon = "heart",
            memberCount = 8,
            sampleTickers = listOf("LLY", "NVO", "AMGN"),
            quote = ThemeQuoteSummary(BigDecimal("-0.64"), advancers = 3, decliners = 5, total = 8, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(7, BigDecimal("66.4"), "2026-04-02", BigDecimal("-1.15"), BigDecimal("2.80")),
        ),
        InvestmentTheme(
            id = "fintech-rails",
            title = "Modern Payment Rails",
            subtitle = "Card networks, instant clearing & brokerage tech",
            icon = "card",
            memberCount = 10,
            sampleTickers = listOf("V", "MA", "PYPL", "SQ", "HOOD"),
            quote = ThemeQuoteSummary(BigDecimal("0.76"), advancers = 6, decliners = 4, total = 10, session = MarketSessionKind.REGULAR),
            heat = ThemeHeat(8, BigDecimal("63.0"), "2026-04-02", BigDecimal("1.44"), BigDecimal("5.60")),
        ),
    )

    val themeDetailsBySlug: Map<String, InvestmentThemeDetail> by lazy {
        themes.associate { theme ->
            theme.id to InvestmentThemeDetail(
                theme = theme,
                thesis = "Tracks equal-weighted liquid US equities driving ${theme.title.lowercase()} adoption across enterprise and public markets.",
                catalysts = listOf(
                    "Hyperscaler capex guidance & accelerating quarterly backlog revisions.",
                    "Margin expansion from software and high-utilization capacity cycles.",
                ),
                methodology = "Equal-weighted basket rebalanced quarterly across verified US-listed constituents with >\$25M average daily dollar volume.",
                members = theme.sampleTickers.mapIndexed { idx, sym ->
                    val quote = demoQuotesBySymbol[sym]
                    ThemeMember(
                        symbol = sym,
                        name = assetNames[sym] ?: "$sym Holdings",
                        sector = theme.title,
                        exchange = if (sym in setOf("LLY", "V", "MA", "PLTR", "ETN")) "NYSE" else "NASDAQ",
                        role = if (idx == 0) "Core Leader" else "Constituent",
                        quote = ThemeMemberQuote(
                            symbol = sym,
                            lastPrice = quote?.effectivePrice,
                            prevClose = quote?.prevClose,
                            change = quote?.change,
                            changePercent = quote?.changePercent ?: BigDecimal(if (idx % 2 == 0) "1.85" else "-0.42"),
                            session = MarketSessionKind.REGULAR,
                            asOfIso = "2026-04-02T14:45:00Z",
                        ),
                    )
                },
            )
        }
    }

    val demoQuotesBySymbol: Map<String, VicuLiveQuoteUpdate> = mapOf(
        "NVDA" to q("NVDA", "142.50", "137.10"),
        "AAPL" to q("AAPL", "243.00", "240.25"),
        "MSFT" to q("MSFT", "441.20", "437.00"),
        "AMZN" to q("AMZN", "214.10", "215.90"),
        "META" to q("META", "618.40", "609.10"),
        "GOOGL" to q("GOOGL", "184.65", "182.10"),
        "TSLA" to q("TSLA", "343.95", "349.10"),
        "AMD" to q("AMD", "158.30", "152.80"),
        "AVGO" to q("AVGO", "212.40", "205.70"),
        "PLTR" to q("PLTR", "94.25", "91.80"),
        "CRWD" to q("CRWD", "372.10", "364.00"),
        "PANW" to q("PANW", "196.40", "193.50"),
        "SMCI" to q("SMCI", "41.80", "39.65"),
        "CEG" to q("CEG", "268.50", "259.40"),
        "VST" to q("VST", "152.10", "146.90"),
        "CCJ" to q("CCJ", "54.20", "52.80"),
        "ETN" to q("ETN", "318.90", "314.00"),
        "LLY" to q("LLY", "812.40", "819.50"),
        "NVO" to q("NVO", "98.30", "99.10"),
        "V" to q("V", "342.15", "339.40"),
        "MA" to q("MA", "556.80", "552.10"),
        "HOOD" to q("HOOD", "49.15", "47.30"),
        "SPY" to q("SPY", "574.82", "569.40"),
        "QQQ" to q("QQQ", "522.35", "515.05"),
        "DIA" to q("DIA", "432.16", "430.90"),
        "IWM" to q("IWM", "221.65", "220.10"),
        "BRK.B" to q("BRK.B", "492.30", "490.50"),
    )

    private fun q(symbol: String, priceStr: String, prevStr: String): VicuLiveQuoteUpdate {
        val price = BigDecimal(priceStr)
        val prev = BigDecimal(prevStr)
        val chg = price.subtract(prev)
        val pct = com.zhmushan.vicu.core.model.BigDecimalMath.percentChange(price, prev)
        return VicuLiveQuoteUpdate(
            symbol = symbol,
            lastDone = price,
            effectivePrice = price,
            prevClose = prev,
            change = chg,
            changePercent = pct,
            volume = BigDecimal("24850000"),
            session = MarketSessionKind.REGULAR,
            effectiveTimestampIso = "2026-04-02T14:45:00Z",
        )
    }

    private val assetNames: Map<String, String> = mapOf(
        "NVDA" to "NVIDIA Corporation",
        "AAPL" to "Apple Inc.",
        "MSFT" to "Microsoft Corporation",
        "AMZN" to "Amazon.com Inc.",
        "META" to "Meta Platforms Inc.",
        "GOOGL" to "Alphabet Inc. Class A",
        "TSLA" to "Tesla Inc.",
        "AMD" to "Advanced Micro Devices",
        "AVGO" to "Broadcom Inc.",
        "PLTR" to "Palantir Technologies Inc.",
        "CRWD" to "CrowdStrike Holdings Inc.",
        "PANW" to "Palo Alto Networks Inc.",
        "ZS" to "Zscaler Inc.",
        "NET" to "Cloudflare Inc.",
        "SMCI" to "Super Micro Computer Inc.",
        "CEG" to "Constellation Energy Corp.",
        "VST" to "Vistra Corp.",
        "CCJ" to "Cameco Corporation",
        "ETN" to "Eaton Corporation plc",
        "RIVN" to "Rivian Automotive Inc.",
        "ON" to "ON Semiconductor Corp.",
        "MBLY" to "Mobileye Global Inc.",
        "LMT" to "Lockheed Martin Corp.",
        "RTX" to "RTX Corporation",
        "AVAV" to "AeroVironment Inc.",
        "LLY" to "Eli Lilly and Company",
        "NVO" to "Novo Nordisk A/S",
        "AMGN" to "Amgen Inc.",
        "V" to "Visa Inc.",
        "MA" to "Mastercard Incorporated",
        "PYPL" to "PayPal Holdings Inc.",
        "SQ" to "Block Inc.",
        "HOOD" to "Robinhood Markets Inc.",
        "SPY" to "SPDR S&P 500 ETF Trust",
        "QQQ" to "Invesco QQQ Trust",
        "DIA" to "SPDR Dow Jones Industrial Average ETF",
        "IWM" to "iShares Russell 2000 ETF",
        "VOO" to "Vanguard S&P 500 ETF",
        "VTI" to "Vanguard Total Stock Market ETF",
        "SMH" to "VanEck Semiconductor ETF",
        "BRK.B" to "Berkshire Hathaway Inc. Class B",
    )

    val searchableAssets: List<SearchableAssetRecord> = assetNames.entries.map { (sym, name) ->
        val isEtf = sym in setOf("SPY", "QQQ", "DIA", "IWM", "VOO", "VTI", "SMH")
        SearchableAssetRecord(
            symbol = sym,
            name = name,
            exchange = if (sym in setOf("BRK.B", "LLY", "V", "MA", "LMT", "RTX", "ETN")) "NYSE" else "NASDAQ",
            assetClass = if (isEtf) "etf" else "us_equity",
            tradable = true,
            marginable = true,
            shortable = true,
            fractionable = sym != "SMCI",
        )
    }

    val marketOverview: MarketOverview = MarketOverview(
        feed = AlpacaMarketDataFeed.IEX,
        gainers = listOf(
            MarketMover("NVDA", "NVIDIA Corporation", BigDecimal("142.50"), BigDecimal("5.40"), BigDecimal("3.94"), BigDecimal("48200000")),
            MarketMover("CEG", "Constellation Energy", BigDecimal("268.50"), BigDecimal("9.10"), BigDecimal("3.51"), BigDecimal("6100000")),
            MarketMover("AMD", "Advanced Micro Devices", BigDecimal("158.30"), BigDecimal("5.50"), BigDecimal("3.60"), BigDecimal("31900000")),
            MarketMover("AVGO", "Broadcom Inc.", BigDecimal("212.40"), BigDecimal("6.70"), BigDecimal("3.26"), BigDecimal("19400000")),
        ),
        losers = listOf(
            MarketMover("TSLA", "Tesla Inc.", BigDecimal("343.95"), BigDecimal("-5.15"), BigDecimal("-1.48"), BigDecimal("41100000")),
            MarketMover("LLY", "Eli Lilly", BigDecimal("812.40"), BigDecimal("-7.10"), BigDecimal("-0.87"), BigDecimal("3900000")),
        ),
        mostActivesByTrades = listOf(
            MarketActiveSymbol("NVDA", "NVIDIA Corporation", BigDecimal("48200000"), 312_400L, BigDecimal("142.50"), BigDecimal("3.94")),
            MarketActiveSymbol("TSLA", "Tesla Inc.", BigDecimal("41100000"), 248_900L, BigDecimal("343.95"), BigDecimal("-1.48")),
            MarketActiveSymbol("AAPL", "Apple Inc.", BigDecimal("29500000"), 198_300L, BigDecimal("243.00"), BigDecimal("1.14")),
            MarketActiveSymbol("PLTR", "Palantir Technologies", BigDecimal("38400000"), 176_200L, BigDecimal("94.25"), BigDecimal("2.67")),
            MarketActiveSymbol("AMD", "Advanced Micro Devices", BigDecimal("31900000"), 154_100L, BigDecimal("158.30"), BigDecimal("3.60")),
            MarketActiveSymbol("QQQ", "Invesco QQQ Trust", BigDecimal("27800000"), 142_600L, BigDecimal("522.35"), BigDecimal("1.42")),
        ),
        mostActivesByVolume = listOf(
            MarketActiveSymbol("NVDA", "NVIDIA Corporation", BigDecimal("48200000"), 312_400L, BigDecimal("142.50"), BigDecimal("3.94")),
            MarketActiveSymbol("TSLA", "Tesla Inc.", BigDecimal("41100000"), 248_900L, BigDecimal("343.95"), BigDecimal("-1.48")),
            MarketActiveSymbol("PLTR", "Palantir Technologies", BigDecimal("38400000"), 176_200L, BigDecimal("94.25"), BigDecimal("2.67")),
            MarketActiveSymbol("AMD", "Advanced Micro Devices", BigDecimal("31900000"), 154_100L, BigDecimal("158.30"), BigDecimal("3.60")),
            MarketActiveSymbol("AAPL", "Apple Inc.", BigDecimal("29500000"), 198_300L, BigDecimal("243.00"), BigDecimal("1.14")),
            MarketActiveSymbol("SPY", "SPDR S&P 500 ETF Trust", BigDecimal("36500000"), 138_500L, BigDecimal("574.82"), BigDecimal("0.95")),
        ),
        fetchedAtEpochMillis = 1_775_141_100_000L,
        lastUpdatedLabel = "Demo · Regular Session",
    )

    val defaultWatchlists: List<AlpacaWatchlist> = listOf(
        AlpacaWatchlist(
            id = "demo-wl-favorites",
            name = "Favorites",
            assets = listOf("NVDA", "AAPL", "QQQ", "MSFT", "PLTR", "CRWD").map { sym ->
                AlpacaWatchlistAsset(symbol = sym, name = assetNames[sym])
            },
        ),
        AlpacaWatchlist(
            id = "demo-wl-ai",
            name = "AI Leaders",
            assets = listOf("NVDA", "AVGO", "AMD", "CEG", "VST").map { sym ->
                AlpacaWatchlistAsset(symbol = sym, name = assetNames[sym])
            },
        ),
    )
}
