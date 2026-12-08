package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudStockInsight
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.MarketPulseIndex
import com.zhmushan.vicu.core.model.MarketPulseNews
import com.zhmushan.vicu.core.model.MarketPulsePoint
import com.zhmushan.vicu.core.model.MarketPulsePointTag
import com.zhmushan.vicu.core.model.MarketPulseThemeFlow
import com.zhmushan.vicu.core.model.MarketPulseThemeNote
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.StockInsightMetrics
import com.zhmushan.vicu.core.model.ThemeBriefMode
import com.zhmushan.vicu.core.model.ThemeBriefSlot
import com.zhmushan.vicu.core.model.ThemeBriefSource
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Deterministic bilingual Demo fixtures for Market Pulse, Theme Briefs, and Stock Insights.
 */
object DemoIntelligenceFixture {

    private val NY_ZONE: ZoneId = ZoneId.of("America/New_York")

    fun marketPulse(todayIso: String = LocalDate.now(NY_ZONE).toString()): CloudMarketPulse {
        val generatedAt = Instant.now().minusSeconds(180).toString()
        return CloudMarketPulse(
            headline = "Semiconductors Lead Risk-On Breadth",
            summary = "9 of 12 tracked themes advance as AI hardware capex and cloud software attract steady institutional net inflows.",
            sessionLabel = "Intraday",
            asOfIso = generatedAt,
            sessionDateIso = todayIso,
            risingThemes = 9,
            totalThemes = 12,
            summaryEn = "9 of 12 tracked themes are higher today. Compute infrastructure and hyperscale AI continue leading institutional net inflows while yield-sensitive clean energy consolidates.",
            summaryZh = "今日跟踪的 12 个市场主题中有 9 个上涨。AI 算力基建与云软件持续录得机构净流入，而高利率敏感板块小幅整固。",
            leadingSlug = "ai-infrastructure",
            laggingSlug = "clean-energy",
            suggestedPromptsEn = listOf(
                "Why is AI Infrastructure leading today?",
                "How do today's flows overlap with my portfolio?",
                "What risk factors should I watch into close?",
            ),
            suggestedPromptsZh = listOf(
                "为什么 AI 算力基建今日领涨？",
                "当前板块轮动对我的持仓有何影响？",
                "尾盘需要重点关注哪些风险指标？",
            ),
            generatedAtIso = generatedAt,
            slot = ThemeBriefSlot.INTRADAY,
            points = listOf(
                MarketPulsePoint(
                    tag = MarketPulsePointTag.INDEX,
                    textEn = "QQQ (+1.28%) outperforms SPY (+0.86%) and DIA (+0.42%) above its 20-day moving average.",
                    textZh = "纳指 QQQ（+1.28%）跑赢标普 SPY（+0.86%）与道指 DIA（+0.42%），站稳 20 日均线上方。",
                ),
                MarketPulsePoint(
                    tag = MarketPulsePointTag.FLOW,
                    textEn = "Large-order institutional inflows concentrate in semiconductors (+$84.2M) and cloud security (+$41.6M).",
                    textZh = "大单机构资金主要净流入半导体（+$84.2M）与云安全（+$41.6M）。",
                ),
                MarketPulsePoint(
                    tag = MarketPulsePointTag.THEMES,
                    textEn = "Breadth stands at 75% positive across 12 themes; Clean Energy (-1.15%) lags on Treasury yield firmness.",
                    textZh = "12 个核心主题中有 75% 上涨；受美债收益率韧性影响，清洁能源（-1.15%）暂时垫底。",
                ),
                MarketPulsePoint(
                    tag = MarketPulsePointTag.NEWS,
                    textEn = "Hyperscaler rack-scale GPU deployment updates reinforced visibility into next-quarter accelerator backlog.",
                    textZh = "北美云厂商更新机柜级 GPU 部署节奏，强化下季度算力订单能见度。",
                ),
            ),
            indices = listOf(
                MarketPulseIndex("SPY", BigDecimal("0.86"), BigDecimal("2.14"), BigDecimal("142000000"), BigDecimal("96000000")),
                MarketPulseIndex("QQQ", BigDecimal("1.28"), BigDecimal("3.05"), BigDecimal("198000000"), BigDecimal("134000000")),
                MarketPulseIndex("DIA", BigDecimal("0.42"), BigDecimal("1.10"), BigDecimal("48000000"), BigDecimal("29000000")),
            ),
            inflows = listOf(
                MarketPulseThemeFlow("ai-infrastructure", BigDecimal("84200000")),
                MarketPulseThemeFlow("autonomous-robotics", BigDecimal("41600000")),
                MarketPulseThemeFlow("cybersecurity-cloud", BigDecimal("28900000")),
            ),
            outflows = listOf(
                MarketPulseThemeFlow("clean-energy", BigDecimal("-18400000")),
                MarketPulseThemeFlow("biotech-genomics", BigDecimal("-9200000")),
            ),
            leaders = listOf(
                MarketPulseThemeNote(
                    slug = "ai-infrastructure",
                    changePercent = BigDecimal("2.34"),
                    reasonEn = "NVDA and AVGO lift equalizer weight on rack-scale networking upgrades.",
                    reasonZh = "受益机柜级互联升级，NVDA 与 AVGO 带动等权涨幅居前。",
                ),
                MarketPulseThemeNote(
                    slug = "autonomous-robotics",
                    changePercent = BigDecimal("1.68"),
                    reasonEn = "EV software monetization commentary keeps buyers engaged above 20-day support.",
                    reasonZh = "智驾软件商业化进展提振买盘，稳守 20 日支撑。",
                ),
            ),
            laggards = listOf(
                MarketPulseThemeNote(
                    slug = "clean-energy",
                    changePercent = BigDecimal("-1.15"),
                    reasonEn = "Long-end rate tick weighed on solar & storage developers.",
                    reasonZh = "长端利率小幅回升压制光伏与储能估值弹性。",
                ),
            ),
            news = listOf(
                MarketPulseNews(
                    source = ThemeBriefSource(
                        headline = "Data center rack power & liquid cooling ramp ahead of Q3 deployments",
                        source = "Reuters",
                        url = "https://www.reuters.com/technology/",
                        symbols = listOf("NVDA", "AVGO", "MSFT"),
                        publishedAtIso = generatedAt,
                    ),
                    whyEn = "Supports sustained accelerator attach rates across core AI Infrastructure holdings.",
                    whyZh = "进一步验证 AI 基础设施产业链的高景气与机柜配套增量需求。",
                ),
                MarketPulseNews(
                    source = ThemeBriefSource(
                        headline = "Enterprise AI copilot seat expansion drives software NRR stabilization",
                        source = "Bloomberg",
                        url = "https://www.bloomberg.com/markets",
                        symbols = listOf("MSFT", "PLTR"),
                        publishedAtIso = generatedAt,
                    ),
                    whyEn = "Signals broadening monetization from silicon layer into cloud software platforms.",
                    whyZh = "显示 AI 商业化正由硬件算力层向云软件平台扩散。",
                ),
            ),
            watchEn = listOf(
                "Track whether QQQ holds above its intraday VWAP in the final hour.",
                "Monitor 10Y Treasury auction bid-to-cover for Clean Energy & growth rate sensitivity.",
            ),
            watchZh = listOf(
                "关注尾盘 QQQ 能否稳守日内成交均价（VWAP）上方。",
                "留意 10 年期美债拍卖结果对高久期板块的利率敏感度影响。",
            ),
        )
    }

    fun themeBrief(
        slug: String,
        title: String = slug,
        changePercent: BigDecimal? = BigDecimal("2.34"),
        todayIso: String = LocalDate.now(NY_ZONE).toString(),
    ): CloudThemeBrief {
        val cleanSlug = slug.trim().lowercase()
        val pct = changePercent ?: BigDecimal("1.85")
        val isPositive = pct >= BigDecimal.ZERO
        val generatedAt = Instant.now().minusSeconds(240).toString()
        val nextUpdateAt = Instant.now().plusSeconds(3600).toString()
        val resolvedMode = if (pct.abs() >= BigDecimal("1.5")) ThemeBriefMode.MOVE else ThemeBriefMode.SUMMARY

        return CloudThemeBrief(
            slug = cleanSlug,
            sessionDateIso = todayIso,
            driverEn = if (isPositive) {
                "$title gains ground on broad institutional accumulation across core constituents."
            } else {
                "$title eases slightly as traders rotate out of rate-sensitive leaders."
            },
            driverZh = if (isPositive) {
                "$title 核心成分股获机构持续加仓，板块整体领跑轮动主线。"
            } else {
                "$title 受短线获利盘与利率扰动小幅承压，资金暂呈分化状态。"
            },
            breadthEn = "Equal-weight participation remains constructive with leaders holding above 20-day moving averages and above-average turnover.",
            breadthZh = "等权成员股广度良好，核心成分站稳 20 日均线且换手温和放大。",
            riskEn = "Watch upcoming macro prints and single-name earnings volatility that could trigger short-term mean reversion.",
            riskZh = "需留意宏观数据发布窗口与龙头财报前的隐含波动率抬升风险。",
            generatedAtIso = generatedAt,
            mode = resolvedMode,
            changePercent = pct,
            slot = ThemeBriefSlot.INTRADAY,
            nextUpdateAtIso = nextUpdateAt,
            pointsEn = listOf(
                "Core leaders maintain positive relative strength versus SPY over 5-day and 20-day windows.",
                "Capital flows skew net positive in large-block transactions.",
                "Implied volatility remains orderly without panic hedging spikes.",
            ),
            pointsZh = listOf(
                "核心龙头股在 5 日与 20 日周期均维持对标普的正向超额收益。",
                "大单资金净流向偏多，承接买盘较为连续。",
                "期权隐含波动率处于健康区间，未见恐慌性对冲飙升。",
            ),
            sources = listOf(
                ThemeBriefSource(
                    headline = "$title constituent supply chain and order momentum update",
                    source = "MarketWatch",
                    url = "https://www.marketwatch.com/",
                    symbols = listOf("NVDA", "MSFT", "AAPL"),
                    publishedAtIso = generatedAt,
                ),
            ),
        )
    }

    fun stockInsight(symbol: String, spotPrice: BigDecimal? = null): StockInsightFetch {
        val sym = symbol.trim().uppercase().ifEmpty { "NVDA" }
        val price = spotPrice?.takeIf { it > BigDecimal.ZERO } ?: when (sym) {
            "NVDA" -> BigDecimal("142.50")
            "AAPL" -> BigDecimal("243.00")
            "MSFT" -> BigDecimal("428.60")
            "TSLA" -> BigDecimal("258.40")
            else -> BigDecimal("175.20")
        }
        val ma20 = price.multiply(BigDecimal("0.962")).setScale(2, RoundingMode.HALF_UP)
        val ma50 = price.multiply(BigDecimal("0.918")).setScale(2, RoundingMode.HALF_UP)
        val high20 = price.multiply(BigDecimal("1.045")).setScale(2, RoundingMode.HALF_UP)
        val low20 = price.multiply(BigDecimal("0.905")).setScale(2, RoundingMode.HALF_UP)
        val high60 = price.multiply(BigDecimal("1.088")).setScale(2, RoundingMode.HALF_UP)
        val low60 = price.multiply(BigDecimal("0.842")).setScale(2, RoundingMode.HALF_UP)
        val generatedAt = Instant.now().minusSeconds(120).toString()

        val insight = CloudStockInsight(
            symbol = sym,
            sessionDateIso = LocalDate.now(NY_ZONE).toString(),
            slot = ThemeBriefSlot.INTRADAY,
            headlineEn = "$sym holds above its 20-day moving average with constructive capital inflow",
            headlineZh = "$sym 稳守 20 日均线上方，机构资金保持净流入态势",
            driversEn = "Institutional accumulation and upward earnings estimate revisions continue supporting $sym above short-term moving-average support. Relative volume stays healthy near 1.18x.",
            driversZh = "机构持续配置叠加盈利预期上修，推动 $sym 稳守短期均线支撑；量比维持在 1.18 倍健康水平。",
            valuationEn = "Valuation trades in line with forward growth visibility while large-order net inflows outpace 10-day averages.",
            valuationZh = "当前估值与前瞻成长增速匹配度较高，超大单净流入节奏显著优于近 10 日均值。",
            levelsEn = "Immediate resistance sits near 20-day high ($high20), with first dynamic support along MA20 ($ma20).",
            levelsZh = "上方短线关注 20 日前高（$high20）阻力，下方第一动态支撑看 MA20（$ma20）。",
            metrics = StockInsightMetrics(
                price = price,
                changePercent = BigDecimal("2.44"),
                ma20 = ma20,
                ma50 = ma50,
                high20d = high20,
                low20d = low20,
                high60d = high60,
                low60d = low60,
                change5dPercent = BigDecimal("4.18"),
                change10dPercent = BigDecimal("7.65"),
                change30dPercent = BigDecimal("12.40"),
                changeHalfYearPercent = BigDecimal("28.90"),
                changeYtdPercent = BigDecimal("19.35"),
                upDownVolumeRatio = BigDecimal("1.42"),
                marketCap = if (sym == "NVDA") BigDecimal("3480000000000") else BigDecimal("1850000000000"),
                peTtm = BigDecimal("34.80"),
                pb = BigDecimal("18.40"),
                dividendYieldPercent = BigDecimal("0.04"),
                turnoverRatePercent = BigDecimal("2.15"),
                volumeRatio = BigDecimal("1.18"),
                netInflow = BigDecimal("46500000"),
                largeNetInflow = BigDecimal("31800000"),
            ),
            sources = listOf(
                ThemeBriefSource(
                    headline = "$sym institutional flow & options positioning note",
                    source = "Bloomberg",
                    url = "https://www.bloomberg.com/markets",
                    symbols = listOf(sym),
                    publishedAtIso = generatedAt,
                ),
            ),
            generatedAtIso = generatedAt,
        )
        return StockInsightFetch.Ready(insight = insight, refreshing = false)
    }
}
