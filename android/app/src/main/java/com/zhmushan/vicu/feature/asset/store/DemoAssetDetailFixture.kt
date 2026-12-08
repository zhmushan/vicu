package com.zhmushan.vicu.feature.asset.store

import com.zhmushan.vicu.DemoMarketFixture
import com.zhmushan.vicu.DemoPortfolioFixture
import com.zhmushan.vicu.core.model.AlpacaAsset
import com.zhmushan.vicu.core.model.AlpacaDateParser
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaNewsArticle
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockSnapshot
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetSessionInterval
import com.zhmushan.vicu.core.model.AssetSessionProgress
import com.zhmushan.vicu.core.model.AssetSessionScheduleBuilder
import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.MarketSessionKind
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.ZonedDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sin

/**
 * Rich, deterministic Demo dataset generator for any ticker so Demo Mode and previews render
 * realistic multi-timeframe candles, session bands, Level 1 spread, valuation stats, news, and fills.
 */
object DemoAssetDetailFixture {

    private data class SymbolProfile(
        val symbol: String,
        val nameEn: String,
        val nameZh: String,
        val exchange: String,
        val sector: String,
        val industry: String,
        val price: BigDecimal,
        val prevClose: BigDecimal,
        val spread: BigDecimal,
        val marketCap: BigDecimal,
        val peRatio: BigDecimal,
        val pbRatio: BigDecimal,
        val divYieldPct: BigDecimal,
        val week52Low: BigDecimal,
        val week52High: BigDecimal,
        val employees: Long,
        val headquarters: String,
        val descriptionEn: String,
        val descriptionZh: String,
        val isEtf: Boolean = false,
    )

    private val nyZone: ZoneId = ZoneId.of("America/New_York")

    // Demo session progress anchored at 2026-04-02 16:45 EDT (early After-Hours) so 1D displays
    // full Pre-Market + Regular + live After-Hours bars with distinct shaded bands & trailing space.
    private val demoReferenceEpochMillis: Long =
        ZonedDateTime.of(2026, 4, 2, 16, 45, 0, 0, nyZone).toInstant().toEpochMilli()

    val demoSessionProgress: AssetSessionProgress by lazy {
        val intervals = AssetSessionScheduleBuilder.buildIntervals(
            days = DemoMarketFixture.marketSchedule.calendar,
            overnightDays = DemoMarketFixture.marketSchedule.overnightCalendar,
        )
        AssetSessionProgress(
            intervals = intervals,
            referenceEpochMillis = demoReferenceEpochMillis,
        )
    }

    private val profiles: Map<String, SymbolProfile> = listOf(
        SymbolProfile(
            symbol = "NVDA",
            nameEn = "NVIDIA Corporation",
            nameZh = "英伟达公司",
            exchange = "NASDAQ",
            sector = "Technology",
            industry = "Semiconductors",
            price = BigDecimal("142.50"),
            prevClose = BigDecimal("139.10"),
            spread = BigDecimal("0.02"),
            marketCap = BigDecimal("3480000000000"),
            peRatio = BigDecimal("48.6"),
            pbRatio = BigDecimal("41.2"),
            divYieldPct = BigDecimal("0.03"),
            week52Low = BigDecimal("75.60"),
            week52High = BigDecimal("153.13"),
            employees = 29_600L,
            headquarters = "Santa Clara, California",
            descriptionEn = "NVIDIA designs accelerated computing platforms, GPUs, and full-stack AI infrastructure powering data centers, autonomous systems, and visualization.",
            descriptionZh = "英伟达专注加速计算平台、GPU 芯片与全栈 AI 基础设施，核心服务数据中心训练推理、自动驾驶与专业图形领域。",
        ),
        SymbolProfile(
            symbol = "AAPL",
            nameEn = "Apple Inc.",
            nameZh = "苹果公司",
            exchange = "NASDAQ",
            sector = "Technology",
            industry = "Consumer Electronics",
            price = BigDecimal("243.00"),
            prevClose = BigDecimal("239.40"),
            spread = BigDecimal("0.03"),
            marketCap = BigDecimal("3690000000000"),
            peRatio = BigDecimal("35.4"),
            pbRatio = BigDecimal("49.8"),
            divYieldPct = BigDecimal("0.42"),
            week52Low = BigDecimal("164.08"),
            week52High = BigDecimal("260.10"),
            employees = 164_000L,
            headquarters = "Cupertino, California",
            descriptionEn = "Apple designs consumer hardware, silicon, software ecosystems, and recurring services across iPhone, Mac, iPad, wearables, and Cloud services.",
            descriptionZh = "苹果公司研发自研芯片硬件、操作系统生态及订阅服务，产品覆盖 iPhone、Mac、iPad 与可穿戴设备。",
        ),
        SymbolProfile(
            symbol = "MSFT",
            nameEn = "Microsoft Corporation",
            nameZh = "微软公司",
            exchange = "NASDAQ",
            sector = "Technology",
            industry = "Software - Infrastructure",
            price = BigDecimal("441.20"),
            prevClose = BigDecimal("437.85"),
            spread = BigDecimal("0.04"),
            marketCap = BigDecimal("3280000000000"),
            peRatio = BigDecimal("34.1"),
            pbRatio = BigDecimal("12.6"),
            divYieldPct = BigDecimal("0.75"),
            week52Low = BigDecimal("385.58"),
            week52High = BigDecimal("468.35"),
            employees = 228_000L,
            headquarters = "Redmond, Washington",
            descriptionEn = "Microsoft builds enterprise cloud infrastructure (Azure), productivity software, developer tooling, and integrated enterprise AI copilots worldwide.",
            descriptionZh = "微软提供全球企业云计算基础设施（Azure）、生产力办公套件、开发者工具链及企业级 AI Copilot 服务。",
        ),
        SymbolProfile(
            symbol = "GOOGL",
            nameEn = "Alphabet Inc.",
            nameZh = "谷歌母公司 Alphabet",
            exchange = "NASDAQ",
            sector = "Communication Services",
            industry = "Internet Content & Information",
            price = BigDecimal("196.40"),
            prevClose = BigDecimal("193.15"),
            spread = BigDecimal("0.02"),
            marketCap = BigDecimal("2410000000000"),
            peRatio = BigDecimal("23.8"),
            pbRatio = BigDecimal("7.4"),
            divYieldPct = BigDecimal("0.41"),
            week52Low = BigDecimal("148.20"),
            week52High = BigDecimal("208.70"),
            employees = 183_323L,
            headquarters = "Mountain View, California",
            descriptionEn = "Alphabet operates Google Search, YouTube, Google Cloud, Android, and DeepMind AI research, monetizing global digital discovery and cloud workloads.",
            descriptionZh = "Alphabet 运营谷歌搜索、YouTube、Google Cloud 与 DeepMind AI 研发，连接全球数字信息检索与云端算力需求。",
        ),
        SymbolProfile(
            symbol = "AMZN",
            nameEn = "Amazon.com, Inc.",
            nameZh = "亚马逊公司",
            exchange = "NASDAQ",
            sector = "Consumer Cyclical",
            industry = "Internet Retail & Cloud",
            price = BigDecimal("212.40"),
            prevClose = BigDecimal("208.90"),
            spread = BigDecimal("0.03"),
            marketCap = BigDecimal("2240000000000"),
            peRatio = BigDecimal("38.9"),
            pbRatio = BigDecimal("8.9"),
            divYieldPct = BigDecimal("0.00"),
            week52Low = BigDecimal("151.61"),
            week52High = BigDecimal("242.52"),
            employees = 1_551_000L,
            headquarters = "Seattle, Washington",
            descriptionEn = "Amazon leads global e-commerce logistics, digital advertising, and Amazon Web Services (AWS) enterprise cloud infrastructure.",
            descriptionZh = "亚马逊领跑全球电商履约网络、数字广告业务以及亚马逊云科技（AWS）企业云基础设施服务。",
        ),
        SymbolProfile(
            symbol = "QQQ",
            nameEn = "Invesco QQQ Trust, Series 1",
            nameZh = "景顺纳斯达克 100 ETF",
            exchange = "NASDAQ",
            sector = "Index ETF",
            industry = "Large Cap Growth ETF",
            price = BigDecimal("522.35"),
            prevClose = BigDecimal("515.05"),
            spread = BigDecimal("0.02"),
            marketCap = BigDecimal("318000000000"),
            peRatio = BigDecimal("31.2"),
            pbRatio = BigDecimal("7.8"),
            divYieldPct = BigDecimal("0.58"),
            week52Low = BigDecimal("423.45"),
            week52High = BigDecimal("540.81"),
            employees = 0L,
            headquarters = "Downers Grove, Illinois",
            descriptionEn = "Invesco QQQ tracks the Nasdaq-100 Index, providing liquid exposure to the 100 largest non-financial companies listed on the Nasdaq Exchange.",
            descriptionZh = "Invesco QQQ 追踪纳斯达克 100 指数，一键覆盖在纳斯达克上市的 100 家最大型非金融科技与成长龙头企业。",
            isEtf = true,
        ),
        SymbolProfile(
            symbol = "SPY",
            nameEn = "SPDR S&P 500 ETF Trust",
            nameZh = "标普 500 指数 ETF",
            exchange = "ARCA",
            sector = "Index ETF",
            industry = "Large Cap Blend ETF",
            price = BigDecimal("574.82"),
            prevClose = BigDecimal("569.40"),
            spread = BigDecimal("0.01"),
            marketCap = BigDecimal("612000000000"),
            peRatio = BigDecimal("25.4"),
            pbRatio = BigDecimal("4.9"),
            divYieldPct = BigDecimal("1.24"),
            week52Low = BigDecimal("490.12"),
            week52High = BigDecimal("613.23"),
            employees = 0L,
            headquarters = "Boston, Massachusetts",
            descriptionEn = "SPDR S&P 500 ETF Trust tracks the benchmark S&P 500 Index of 500 leading large-cap U.S. equities across all major sectors.",
            descriptionZh = "SPDR 标普 500 ETF 追踪美国市场核心基准标普 500 指数，囊括跨行业 500 家核心大盘上市公司。",
            isEtf = true,
        ),
    ).associateBy { it.symbol }

    private fun resolveProfile(symbol: String): SymbolProfile {
        val normalized = symbol.trim().uppercase().ifEmpty { "NVDA" }
        profiles[normalized]?.let { return it }

        // Deterministic fallback for arbitrary searchable tickers
        val hash = abs(normalized.hashCode())
        val basePrice = BigDecimal(45 + (hash % 240)).setScale(2, RoundingMode.HALF_UP)
        val driftSign = if (hash % 3 == 0) BigDecimal("-1") else BigDecimal("1")
        val delta = basePrice.multiply(BigDecimal("0.018")).multiply(driftSign).setScale(2, RoundingMode.HALF_UP)
        val prev = basePrice.subtract(delta).max(BigDecimal("5.00"))
        val pos = DemoPortfolioFixture.positions.firstOrNull { it.symbol.equals(normalized, ignoreCase = true) }
        val finalPrice = pos?.currentPriceDecimal ?: basePrice

        return SymbolProfile(
            symbol = normalized,
            nameEn = "$normalized Holdings Corp.",
            nameZh = "$normalized 股份公司",
            exchange = "NASDAQ",
            sector = "Equities",
            industry = "Growth & Innovation",
            price = finalPrice,
            prevClose = prev,
            spread = BigDecimal("0.02"),
            marketCap = BigDecimal(24_000_000_000L + (hash % 180) * 1_000_000_000L),
            peRatio = BigDecimal("24.8"),
            pbRatio = BigDecimal("5.6"),
            divYieldPct = BigDecimal("0.65"),
            week52Low = finalPrice.multiply(BigDecimal("0.74")).setScale(2, RoundingMode.HALF_UP),
            week52High = finalPrice.multiply(BigDecimal("1.16")).setScale(2, RoundingMode.HALF_UP),
            employees = 14_500L,
            headquarters = "New York, New York",
            descriptionEn = "$normalized is a publicly listed equity covered under Vicu's multi-session trading infrastructure with fractional shares and extended hours support.",
            descriptionZh = "$normalized 为公开交易美股标的，支持盘前盘后延长时段报价、碎股交易及多周期技术图形分析。",
        )
    }

    fun demoAsset(symbol: String): AlpacaAsset {
        val p = resolveProfile(symbol)
        return AlpacaAsset(
            id = "demo-asset-${p.symbol.lowercase()}",
            assetClass = if (p.isEtf) "etf" else "us_equity",
            exchange = p.exchange,
            symbol = p.symbol,
            name = p.nameEn,
            status = "active",
            tradable = true,
            marginable = true,
            maintenanceMarginRequirement = "30",
            shortable = true,
            easyToBorrow = true,
            fractionable = !p.isEtf || p.symbol in setOf("SPY", "QQQ"),
        )
    }

    fun demoCompanyBrief(symbol: String, locale: String = "en-US"): CompanyBrief {
        val p = resolveProfile(symbol)
        val isZh = locale.startsWith("zh", ignoreCase = true)
        return CompanyBrief(
            symbol = p.symbol,
            name = if (isZh) p.nameZh else p.nameEn,
            exchange = p.exchange,
            sector = p.sector,
            industry = p.industry,
            description = if (isZh) p.descriptionZh else p.descriptionEn,
            website = "https://www.${p.symbol.lowercase()}.com",
            country = "US",
            isEtf = p.isEtf,
            nameEn = p.nameEn,
            nameZh = p.nameZh,
            tagline = if (isZh) "${p.exchange} · ${p.industry}" else "${p.exchange} · ${p.industry}",
            marketCap = p.marketCap,
            peRatio = p.peRatio,
            pbRatio = p.pbRatio,
            dividendYieldPercent = p.divYieldPct,
            week52High = p.week52High,
            week52Low = p.week52Low,
            employees = p.employees.takeIf { it > 0L },
            headquarters = p.headquarters,
        )
    }

    fun demoSnapshot(symbol: String): AlpacaStockSnapshot {
        val p = resolveProfile(symbol)
        val halfSpread = p.spread.divide(BigDecimal("2"), MathContext.DECIMAL128)
        val bid = p.price.subtract(halfSpread).setScale(2, RoundingMode.HALF_UP)
        val ask = p.price.add(halfSpread).setScale(2, RoundingMode.HALF_UP)
        val tsIso = AlpacaDateParser.formatIsoUtc(demoReferenceEpochMillis)
        val oneDayBars = demoBars(p.symbol, AssetChartRange.ONE_DAY)
        val hi = oneDayBars.maxOfOrNull { it.high ?: p.price } ?: p.price
        val lo = oneDayBars.minOfOrNull { it.low ?: p.prevClose } ?: p.prevClose
        val open = oneDayBars.firstOrNull { it.timestamp?.contains("T13:30") == true }?.open ?: p.prevClose
        val totalVol = oneDayBars.fold(BigDecimal.ZERO) { acc, b -> acc.add(b.volume ?: BigDecimal.ZERO) }

        return AlpacaStockSnapshot(
            symbol = p.symbol,
            latestTrade = AlpacaStockTrade(timestamp = tsIso, price = p.price, size = BigDecimal("125")),
            latestQuote = AlpacaStockQuote(
                timestamp = tsIso,
                askExchange = "Q",
                askPrice = ask,
                askSize = BigDecimal("320"),
                bidExchange = "Q",
                bidPrice = bid,
                bidSize = BigDecimal("480"),
            ),
            minuteBar = oneDayBars.lastOrNull(),
            dailyBar = AlpacaMarketBar(
                timestamp = tsIso,
                open = open,
                high = hi,
                low = lo,
                close = p.price,
                volume = totalVol,
            ),
            prevDailyBar = AlpacaMarketBar(
                timestamp = AlpacaDateParser.formatIsoUtc(demoReferenceEpochMillis - 86_400_000L),
                open = p.prevClose.multiply(BigDecimal("0.992")).setScale(2, RoundingMode.HALF_UP),
                high = p.prevClose.multiply(BigDecimal("1.006")).setScale(2, RoundingMode.HALF_UP),
                low = p.prevClose.multiply(BigDecimal("0.988")).setScale(2, RoundingMode.HALF_UP),
                close = p.prevClose,
                volume = BigDecimal("38450000"),
            ),
            session = MarketSessionKind.AFTER_HOURS,
            updatedAtIso = tsIso,
        )
    }

    fun demoBars(symbol: String, range: AssetChartRange): List<AlpacaMarketBar> {
        val p = resolveProfile(symbol)
        return when (range) {
            AssetChartRange.ONE_DAY -> buildOneDayBars(p)
            else -> buildHistoricalBars(p, range)
        }
    }

    private fun buildOneDayBars(p: SymbolProfile): List<AlpacaMarketBar> {
        // Pre-market (08:00-09:25 ET -> 12:00-13:25 UTC), Regular (09:30-15:55 ET -> 13:30-19:55 UTC),
        // After-hours (16:00-16:45 ET -> 20:00-20:45 UTC) on 2026-04-02 EDT (UTC-4)
        val preStartMs = ZonedDateTime.of(2026, 4, 2, 8, 0, 0, 0, nyZone).toInstant().toEpochMilli()
        val endMs = demoReferenceEpochMillis
        val stepMs = 5 * 60_000L
        val count = ((endMs - preStartMs) / stepMs).toInt() + 1
        val seed = (abs(p.symbol.hashCode()) % 17) + 1
        val startPrice = p.prevClose.toDouble()
        val endPrice = p.price.toDouble()
        val volatility = maxOf(endPrice * 0.0045, 0.12)

        val bars = ArrayList<AlpacaMarketBar>(count)
        var prevCloseVal = startPrice

        for (i in 0 until count) {
            val t = i.toDouble() / maxOf(count - 1, 1).toDouble()
            val epochMs = preStartMs + i * stepMs
            val wave = sin(t * 7.5 + seed) * volatility + sin(t * 17.0 + seed * 0.7) * volatility * 0.45
            val targetClose = if (i == count - 1) {
                endPrice
            } else {
                startPrice + (endPrice - startPrice) * t + wave * (1.0 - t * 0.65)
            }
            val openBd = BigDecimal.valueOf(prevCloseVal).setScale(2, RoundingMode.HALF_UP)
            val closeBd = BigDecimal.valueOf(targetClose).setScale(2, RoundingMode.HALF_UP)
            val wickUp = abs(sin(i * 1.9 + seed)) * volatility * 0.45 + 0.05
            val wickDown = abs(sin(i * 2.3 + seed)) * volatility * 0.40 + 0.05
            val highBd = openBd.max(closeBd).add(BigDecimal.valueOf(wickUp)).setScale(2, RoundingMode.HALF_UP)
            val lowBd = openBd.min(closeBd).subtract(BigDecimal.valueOf(wickDown)).max(BigDecimal("0.50")).setScale(2, RoundingMode.HALF_UP)
            val volumeVal = if (epochMs < preStartMs + 18 * stepMs || epochMs >= endMs - 9 * stepMs) {
                95_000L + (abs(sin(i.toDouble())) * 80_000L).toLong()
            } else {
                420_000L + (abs(sin(i * 0.8 + seed)) * 390_000L).toLong()
            }
            bars.add(
                AlpacaMarketBar(
                    timestamp = AlpacaDateParser.formatIsoUtc(epochMs),
                    open = openBd,
                    high = highBd,
                    low = lowBd,
                    close = closeBd,
                    volume = BigDecimal.valueOf(volumeVal),
                ),
            )
            prevCloseVal = targetClose
        }
        return bars
    }

    private fun buildHistoricalBars(p: SymbolProfile, range: AssetChartRange): List<AlpacaMarketBar> {
        val (count, stepMillis, startMult) = when (range) {
            AssetChartRange.ONE_WEEK -> Triple(76, 3_600_000L, 0.962)
            AssetChartRange.ONE_MONTH -> Triple(22, 86_400_000L, 0.915)
            AssetChartRange.THREE_MONTHS -> Triple(64, 86_400_000L, 0.845)
            AssetChartRange.ONE_YEAR -> Triple(52, 7L * 86_400_000L, 0.720)
            AssetChartRange.ALL -> Triple(90, 14L * 86_400_000L, 0.460)
            AssetChartRange.ONE_DAY -> Triple(60, 300_000L, 0.985)
        }
        val seed = (abs(p.symbol.hashCode()) % 29) + 3
        val endPrice = p.price.toDouble()
        val startPrice = endPrice * startMult
        val amplitude = endPrice * when (range) {
            AssetChartRange.ONE_WEEK -> 0.015
            AssetChartRange.ONE_MONTH -> 0.032
            AssetChartRange.THREE_MONTHS -> 0.055
            AssetChartRange.ONE_YEAR -> 0.090
            AssetChartRange.ALL -> 0.140
            AssetChartRange.ONE_DAY -> 0.005
        }
        val endMs = demoReferenceEpochMillis
        val startMs = endMs - (count - 1).toLong() * stepMillis
        val bars = ArrayList<AlpacaMarketBar>(count)
        var prevClose = startPrice

        for (i in 0 until count) {
            val t = i.toDouble() / maxOf(count - 1, 1).toDouble()
            val osc = sin(t * 8.0 + seed) * amplitude + sin(t * 21.0 + seed * 0.3) * amplitude * 0.45
            val closeVal = if (i == count - 1) {
                endPrice
            } else {
                startPrice + (endPrice - startPrice) * t + osc * (1.0 - t * 0.7)
            }
            val safeClose = maxOf(closeVal, 1.0)
            val openBd = BigDecimal.valueOf(prevClose).setScale(2, RoundingMode.HALF_UP)
            val closeBd = BigDecimal.valueOf(safeClose).setScale(2, RoundingMode.HALF_UP)
            val wickUp = abs(sin(i * 1.3 + seed)) * amplitude * 0.38 + 0.15
            val wickDown = abs(sin(i * 1.7 + seed)) * amplitude * 0.36 + 0.15
            val highBd = openBd.max(closeBd).add(BigDecimal.valueOf(wickUp)).setScale(2, RoundingMode.HALF_UP)
            val lowBd = openBd.min(closeBd).subtract(BigDecimal.valueOf(wickDown)).max(BigDecimal("0.50")).setScale(2, RoundingMode.HALF_UP)
            val vol = 12_000_000L + (abs(sin(i * 0.9 + seed)) * 28_000_000L).toLong()

            bars.add(
                AlpacaMarketBar(
                    timestamp = AlpacaDateParser.formatIsoUtc(startMs + i * stepMillis),
                    open = openBd,
                    high = highBd,
                    low = lowBd,
                    close = closeBd,
                    volume = BigDecimal.valueOf(vol),
                ),
            )
            prevClose = safeClose
        }
        return bars
    }

    fun demoTradeOrders(symbol: String): List<AlpacaOrder> {
        val p = resolveProfile(symbol)
        val ts1 = ZonedDateTime.of(2026, 4, 2, 10, 15, 0, 0, nyZone).toInstant().toEpochMilli()
        val ts2 = ZonedDateTime.of(2026, 4, 2, 14, 10, 0, 0, nyZone).toInstant().toEpochMilli()
        val buyPrice = p.prevClose.multiply(BigDecimal("1.004")).setScale(2, RoundingMode.HALF_UP)
        val sellPrice = p.price.multiply(BigDecimal("0.996")).setScale(2, RoundingMode.HALF_UP)

        val orders = mutableListOf(
            AlpacaOrder(
                id = "demo-fill-${p.symbol}-1",
                symbol = p.symbol,
                quantity = "25",
                filledQuantity = "25",
                filledAveragePrice = buyPrice.toPlainString(),
                side = "buy",
                type = "limit",
                status = "filled",
                filledAt = AlpacaDateParser.formatIsoUtc(ts1),
            ),
            AlpacaOrder(
                id = "demo-fill-${p.symbol}-2",
                symbol = p.symbol,
                quantity = "10",
                filledQuantity = "10",
                filledAveragePrice = sellPrice.toPlainString(),
                side = "sell",
                type = "limit",
                status = "filled",
                filledAt = AlpacaDateParser.formatIsoUtc(ts2),
            ),
        )
        // Include older historical fill matching 1M / 3M lookback
        orders.add(
            AlpacaOrder(
                id = "demo-fill-${p.symbol}-3",
                symbol = p.symbol,
                quantity = "50",
                filledQuantity = "50",
                filledAveragePrice = p.prevClose.multiply(BigDecimal("0.91")).setScale(2, RoundingMode.HALF_UP).toPlainString(),
                side = "buy",
                type = "market",
                status = "filled",
                filledAt = AlpacaDateParser.formatIsoUtc(demoReferenceEpochMillis - 12L * 86_400_000L),
            ),
        )
        return orders
    }

    fun demoNews(symbol: String): List<AlpacaNewsArticle> {
        val p = resolveProfile(symbol)
        val base = demoReferenceEpochMillis
        return listOf(
            AlpacaNewsArticle(
                id = "demo-news-${p.symbol}-1",
                headline = "${p.nameEn} (${p.symbol}) Posts Stronger-Than-Expected Institutional Order Flow Ahead of Earnings",
                summary = "Institutional desks increased net allocation to ${p.symbol} across extended hours following resilient margin guidance and accelerating enterprise demand across ${p.industry}.",
                author = "Vicu Market Wire",
                createdAt = AlpacaDateParser.formatIsoUtc(base - 35 * 60_000L),
                updatedAt = AlpacaDateParser.formatIsoUtc(base - 35 * 60_000L),
                url = "https://www.reuters.com/markets/",
                symbols = listOf(p.symbol, "QQQ", "SPY"),
                source = "Reuters",
            ),
            AlpacaNewsArticle(
                id = "demo-news-${p.symbol}-2",
                headline = "Analysts Lift ${p.symbol} Price Targets on Expanding ${p.sector} Catalysts",
                summary = "Three Wall Street research desks raised 12-month valuation multiples for ${p.symbol}, citing disciplined capital returns and expanding free-cash-flow conversion.",
                author = "Market Desk",
                createdAt = AlpacaDateParser.formatIsoUtc(base - 3 * 3_600_000L),
                url = "https://www.bloomberg.com/markets",
                symbols = listOf(p.symbol),
                source = "Bloomberg",
            ),
            AlpacaNewsArticle(
                id = "demo-news-${p.symbol}-3",
                headline = "${p.symbol} Extended-Hours Liquidity Holds Tight Bid-Ask Spreads Near Session Highs",
                summary = "Consolidated Level 1 quotes show steady liquidity accumulation near VWAP support as momentum accounts rebalance exposure.",
                author = "Tape Watch",
                createdAt = AlpacaDateParser.formatIsoUtc(base - 9 * 3_600_000L),
                url = "https://www.benzinga.com/",
                symbols = listOf(p.symbol, "SPY"),
                source = "Benzinga",
            ),
            AlpacaNewsArticle(
                id = "demo-news-${p.symbol}-4",
                headline = "Sector Rotation Tracker: Where ${p.symbol} Ranks Among Large-Cap ${p.sector} Leaders",
                summary = "Quantitative breadth models rank ${p.symbol} in the top quartile for 20-day relative strength compared against sector peers.",
                author = "Quant Strategy",
                createdAt = AlpacaDateParser.formatIsoUtc(base - 26 * 3_600_000L),
                url = "https://www.marketwatch.com/",
                symbols = listOf(p.symbol),
                source = "MarketWatch",
            ),
        )
    }

    fun demoQuoteHistory(symbol: String): List<AlpacaStockQuote> {
        val p = resolveProfile(symbol)
        val half = p.spread.divide(BigDecimal("2"), MathContext.DECIMAL128)
        return (0 until 16).map { idx ->
            val offsetBd = BigDecimal.valueOf(((idx % 5) - 2) * 0.01)
            val mid = p.price.add(offsetBd)
            val bid = mid.subtract(half).setScale(2, RoundingMode.HALF_UP)
            val ask = mid.add(half).setScale(2, RoundingMode.HALF_UP)
            AlpacaStockQuote(
                timestamp = AlpacaDateParser.formatIsoUtc(demoReferenceEpochMillis - idx * 45_000L),
                askExchange = "Q",
                askPrice = ask,
                askSize = BigDecimal.valueOf(200L + (idx % 4) * 100L),
                bidExchange = "Q",
                bidPrice = bid,
                bidSize = BigDecimal.valueOf(300L + ((idx + 1) % 5) * 100L),
            )
        }
    }
}
