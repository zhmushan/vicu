package com.zhmushan.vicu.feature.share

import android.content.res.Resources
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartTradeMarker
import com.zhmushan.vicu.core.charts.FinancialChartTradeSide
import com.zhmushan.vicu.core.charts.engine.FinancialChartDownsampler
import com.zhmushan.vicu.core.charts.treemap.SquarifiedTreemapLayout
import com.zhmushan.vicu.core.charts.treemap.TreemapRect
import com.zhmushan.vicu.core.designsystem.share.PosterCanvas
import com.zhmushan.vicu.core.designsystem.share.PosterColor
import com.zhmushan.vicu.core.designsystem.share.PosterFontWeight
import com.zhmushan.vicu.core.designsystem.share.PosterPoint
import com.zhmushan.vicu.core.designsystem.share.PosterRect
import com.zhmushan.vicu.core.designsystem.share.PosterTextAlign
import com.zhmushan.vicu.core.designsystem.share.PosterTextStyle
import com.zhmushan.vicu.core.designsystem.share.PositionsSharePalette
import com.zhmushan.vicu.core.designsystem.share.SharePosterStyle
import com.zhmushan.vicu.core.designsystem.share.ThemeShareHeatPalette
import com.zhmushan.vicu.core.model.AlpacaAccount
import com.zhmushan.vicu.core.model.AlpacaPosition
import com.zhmushan.vicu.core.model.AppFormatting
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetPositionShareScope
import com.zhmushan.vicu.core.model.BigDecimalMath
import com.zhmushan.vicu.core.model.PositionsShareCalculator
import com.zhmushan.vicu.core.model.ThemeBriefSlot
import com.zhmushan.vicu.core.model.ThemeSharePayloadModel
import com.zhmushan.vicu.core.model.ThemeShareSession
import com.zhmushan.vicu.core.model.ThemeShareTile
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class AssetSharePayload(
    val symbol: String,
    val displayName: String,
    val exchange: String,
    val assetClass: String,
    val range: AssetChartRange,
    val points: List<FinancialChartPoint>,
    val tradeMarkers: List<FinancialChartTradeMarker>,
    val showsTradeMarkers: Boolean,
    val currentPrice: BigDecimal?,
    val priceChange: BigDecimal?,
    val percentChangeFraction: BigDecimal?,
    val isPositive: Boolean,
    val open: BigDecimal?,
    val high: BigDecimal?,
    val low: BigDecimal?,
    val volume: BigDecimal?,
    val updatedAtEpochMs: Long,
)

data class AssetPositionSharePayload(
    val symbol: String,
    val displayName: String,
    val exchange: String,
    val position: AlpacaPosition,
    val currencyCode: String = "USD",
    val capturedAtEpochMs: Long = System.currentTimeMillis(),
)

data class PositionsSharePayload(
    val positions: List<AlpacaPosition>,
    val account: AlpacaAccount?,
    val capturedAtEpochMs: Long = System.currentTimeMillis(),
) {
    val currencyCode: String
        get() = account?.currency?.takeIf { it.isNotBlank() } ?: "USD"
}

/**
 * Pure locale string bundle allowing posters to render identically both on Android devices
 * (`fromResources`) and in pure-JVM offline regression tests (`forLocale`).
 */
data class SharePosterStrings(
    val isChinese: Boolean,
    val marketSnapshot: String,
    val openLabel: String,
    val highLabel: String,
    val lowLabel: String,
    val volumeLabel: String,
    val intradayPl: String,
    val positionPl: String,
    val entryPriceLabel: String,
    val latestPriceLabel: String,
    val amountsHiddenLabel: String,
    val portfolioSnapshot: String,
    val unrealizedPlLabel: String,
    val allocationLabel: String,
    val holdingsLabel: String,
    val otherLabel: String,
    val assetCodeColumn: String,
    val entryColumn: String,
    val latestColumn: String,
    val returnColumn: String,
    val themeBriefTitle: String,
    val slotPreMarket: String,
    val slotIntraday: String,
    val slotPostMarket: String,
    val sessionPreMarket: String,
    val sessionRegular: String,
    val sessionClosed: String,
    val sessionAfterHours: String,
    val sessionOvernight: String,
    val heatRankFormat: (Int) -> String,
    val advancersFormat: (Int) -> String,
    val declinersFormat: (Int) -> String,
    val positionCountFormat: (Int) -> String,
    val morePositionsFormat: (Int) -> String,
) {
    fun slotLabel(slot: ThemeBriefSlot?): String = when (slot) {
        ThemeBriefSlot.PRE_MARKET -> "$themeBriefTitle · $slotPreMarket"
        ThemeBriefSlot.INTRADAY -> "$themeBriefTitle · $slotIntraday"
        ThemeBriefSlot.POST_MARKET -> "$themeBriefTitle · $slotPostMarket"
        null -> themeBriefTitle
    }

    fun sessionLabel(session: ThemeShareSession): String = when (session) {
        ThemeShareSession.PRE_MARKET -> sessionPreMarket
        ThemeShareSession.REGULAR -> sessionRegular
        ThemeShareSession.CLOSED -> sessionClosed
        ThemeShareSession.AFTER_HOURS -> sessionAfterHours
        ThemeShareSession.OVERNIGHT -> sessionOvernight
    }

    companion object {
        fun fromResources(resources: Resources, isChinese: Boolean): SharePosterStrings = SharePosterStrings(
            isChinese = isChinese,
            marketSnapshot = resources.getString(R.string.asset_share_market_snapshot),
            openLabel = resources.getString(R.string.asset_share_open),
            highLabel = resources.getString(R.string.asset_share_high),
            lowLabel = resources.getString(R.string.asset_share_low),
            volumeLabel = resources.getString(R.string.asset_share_volume),
            intradayPl = resources.getString(R.string.asset_position_share_intraday_pl),
            positionPl = resources.getString(R.string.asset_position_share_position_pl),
            entryPriceLabel = resources.getString(R.string.asset_position_share_entry_price),
            latestPriceLabel = resources.getString(R.string.asset_position_share_latest_price),
            amountsHiddenLabel = resources.getString(R.string.android_share_amounts_hidden_badge),
            portfolioSnapshot = resources.getString(R.string.positions_share_portfolio_snapshot),
            unrealizedPlLabel = resources.getString(R.string.positions_share_unrealized_pl),
            allocationLabel = resources.getString(R.string.positions_share_allocation),
            holdingsLabel = resources.getString(R.string.positions_share_holdings),
            otherLabel = resources.getString(R.string.positions_share_other),
            assetCodeColumn = resources.getString(R.string.positions_share_asset_code),
            entryColumn = resources.getString(R.string.positions_share_entry_price),
            latestColumn = resources.getString(R.string.positions_share_latest_price),
            returnColumn = resources.getString(R.string.android_share_return_column),
            themeBriefTitle = resources.getString(R.string.markets_theme_brief_title),
            slotPreMarket = resources.getString(R.string.markets_theme_brief_slot_pre_market),
            slotIntraday = resources.getString(R.string.markets_theme_brief_slot_intraday),
            slotPostMarket = resources.getString(R.string.markets_theme_brief_slot_post_market),
            sessionPreMarket = resources.getString(R.string.markets_pre_market),
            sessionRegular = resources.getString(R.string.live_activity_session_phase_regular),
            sessionClosed = resources.getString(R.string.theme_share_session_closed),
            sessionAfterHours = resources.getString(R.string.markets_after_hours),
            sessionOvernight = resources.getString(R.string.markets_overnight),
            heatRankFormat = { r -> resources.getString(R.string.markets_themes_heat_rank_format, r) },
            advancersFormat = { c -> resources.getString(R.string.theme_share_advancers_format, c) },
            declinersFormat = { c -> resources.getString(R.string.theme_share_decliners_format, c) },
            positionCountFormat = { c -> resources.getString(R.string.positions_share_position_count_format, c) },
            morePositionsFormat = { c -> resources.getString(R.string.positions_share_more_positions_format, c) },
        )

        fun forLocale(isChinese: Boolean): SharePosterStrings = if (isChinese) {
            SharePosterStrings(
                isChinese = true,
                marketSnapshot = "市场快照",
                openLabel = "开盘",
                highLabel = "最高",
                lowLabel = "最低",
                volumeLabel = "成交量",
                intradayPl = "今日盈亏",
                positionPl = "持仓盈亏",
                entryPriceLabel = "成本价",
                latestPriceLabel = "最新价",
                amountsHiddenLabel = "已隐藏具体金额",
                portfolioSnapshot = "持仓快照",
                unrealizedPlLabel = "未实现盈亏",
                allocationLabel = "持仓分布",
                holdingsLabel = "持仓明细",
                otherLabel = "其他",
                assetCodeColumn = "代码",
                entryColumn = "成本",
                latestColumn = "现价",
                returnColumn = "收益率",
                themeBriefTitle = "AI 简报",
                slotPreMarket = "盘前",
                slotIntraday = "盘中",
                slotPostMarket = "盘后",
                sessionPreMarket = "盘前",
                sessionRegular = "盘中",
                sessionClosed = "收盘",
                sessionAfterHours = "盘后",
                sessionOvernight = "夜盘",
                heatRankFormat = { r -> "热度 #$r" },
                advancersFormat = { c -> "$c 涨" },
                declinersFormat = { c -> "$c 跌" },
                positionCountFormat = { c -> "$c 项持仓" },
                morePositionsFormat = { c -> "另 $c 项持仓" },
            )
        } else {
            SharePosterStrings(
                isChinese = false,
                marketSnapshot = "Market snapshot",
                openLabel = "Open",
                highLabel = "High",
                lowLabel = "Low",
                volumeLabel = "Volume",
                intradayPl = "Today's P/L",
                positionPl = "Position P/L",
                entryPriceLabel = "Entry price",
                latestPriceLabel = "Latest price",
                amountsHiddenLabel = "Amounts hidden",
                portfolioSnapshot = "Portfolio Snapshot",
                unrealizedPlLabel = "Unrealized P/L",
                allocationLabel = "Allocation",
                holdingsLabel = "Holdings",
                otherLabel = "Others",
                assetCodeColumn = "Asset",
                entryColumn = "Entry",
                latestColumn = "Latest",
                returnColumn = "Return",
                themeBriefTitle = "AI Brief",
                slotPreMarket = "Pre-market",
                slotIntraday = "Intraday",
                slotPostMarket = "Close",
                sessionPreMarket = "Pre-market",
                sessionRegular = "Regular",
                sessionClosed = "At close",
                sessionAfterHours = "After hours",
                sessionOvernight = "Overnight",
                heatRankFormat = { r -> "Heat #$r" },
                advancersFormat = { c -> "$c up" },
                declinersFormat = { c -> "$c down" },
                positionCountFormat = { c -> "$c holdings" },
                morePositionsFormat = { c -> "+$c more positions" },
            )
        }
    }
}

/**
 * Pure vector drawer for all 4 Vicu share posters (`AssetShare`, `AssetPositionShare`,
 * `ThemeShare`, `PositionsShare`). Runs identically on Android `Bitmap` and headless JVM tests.
 */
object SharePosterRenderer {
    const val STANDARD_WIDTH = 1080
    const val STANDARD_HEIGHT = 1350
    const val THEME_WIDTH = 1200
    const val THEME_HEIGHT = 1600

    private const val MAX_SPARKLINE_POINTS = 180
    private val TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US).withZone(ZoneId.systemDefault())
    private val ZH_TIMESTAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE).withZone(ZoneId.systemDefault())

    fun renderAssetShare(
        canvas: PosterCanvas,
        payload: AssetSharePayload,
        strings: SharePosterStrings,
        isDark: Boolean,
    ) {
        val style = SharePosterStyle.forTheme(isDark)
        val tint = if (payload.isPositive) style.positive else style.negative
        drawBackground(canvas, accentTint = tint, style = style)

        val pad = 80f
        val contentW = canvas.width - 2f * pad

        // Header
        val symbolStyle = PosterTextStyle(88f, style.primaryText, PosterFontWeight.BLACK, monospaced = true)
        canvas.drawText(payload.symbol, pad, pad + 72f, symbolStyle)
        val symW = canvas.measureTextWidth(payload.symbol, symbolStyle)

        if (payload.exchange.isNotBlank() && payload.exchange != AppFormatting.PLACEHOLDER) {
            drawPillBadge(
                canvas = canvas,
                text = payload.exchange,
                x = pad + symW + 20f,
                centerY = pad + 42f,
                bg = style.badgeBackground,
                fg = style.badgeText,
                fontSize = 26f,
            )
        }
        canvas.drawText(
            text = payload.displayName,
            x = pad,
            y = pad + 124f,
            style = PosterTextStyle(38f, style.secondaryText, PosterFontWeight.SEMIBOLD),
            maxWidth = contentW - 260f,
        )

        canvas.drawText(
            text = strings.marketSnapshot,
            x = canvas.width - pad,
            y = pad + 40f,
            style = PosterTextStyle(26f, style.secondaryText, PosterFontWeight.BOLD, align = PosterTextAlign.RIGHT),
        )
        if (payload.assetClass.isNotBlank() && payload.assetClass != AppFormatting.PLACEHOLDER) {
            canvas.drawText(
                text = payload.assetClass,
                x = canvas.width - pad,
                y = pad + 78f,
                style = PosterTextStyle(24f, style.tertiaryText, PosterFontWeight.SEMIBOLD, align = PosterTextAlign.RIGHT),
            )
        }

        // Price block
        val priceY = pad + 296f
        canvas.drawText(
            text = AppFormatting.money(payload.currentPrice),
            x = pad,
            y = priceY,
            style = PosterTextStyle(136f, style.primaryText, PosterFontWeight.BLACK, monospaced = true),
            maxWidth = contentW,
        )

        val changeStr = buildString {
            append(AppFormatting.signedMoney(payload.priceChange))
            payload.percentChangeFraction?.let { pct ->
                append(" (")
                append(AppFormatting.signedPercent(pct))
                append(")")
            }
        }
        val badgeW = drawPillBadge(
            canvas = canvas,
            text = changeStr,
            x = pad,
            centerY = priceY + 68f,
            bg = tint.withAlpha(0.16f),
            fg = tint,
            fontSize = 30f,
            monospaced = true,
        )
        drawPillBadge(
            canvas = canvas,
            text = payload.range.title,
            x = pad + badgeW + 16f,
            centerY = priceY + 68f,
            bg = style.pillBackground,
            fg = style.secondaryText,
            fontSize = 26f,
        )

        // Sparkline Chart
        val chartRect = PosterRect(pad, priceY + 140f, contentW, 400f)
        drawSparklineChart(
            canvas = canvas,
            rect = chartRect,
            points = payload.points,
            tradeMarkers = if (payload.showsTradeMarkers) payload.tradeMarkers else emptyList(),
            tint = tint,
            style = style,
        )

        // 4-cell metrics strip
        val stripRect = PosterRect(pad, chartRect.bottom + 48f, contentW, 148f)
        drawMetricsStrip(
            canvas = canvas,
            rect = stripRect,
            items = listOf(
                strings.openLabel to AppFormatting.money(payload.open),
                strings.highLabel to AppFormatting.money(payload.high),
                strings.lowLabel to AppFormatting.money(payload.low),
                strings.volumeLabel to (payload.volume?.let { AppFormatting.compactNumber(it) } ?: AppFormatting.PLACEHOLDER),
            ),
            style = style,
        )

        drawFooter(
            canvas = canvas,
            timestampText = formatTimestamp(payload.updatedAtEpochMs, strings.isChinese),
            style = style,
        )
    }

    fun renderAssetPositionShare(
        canvas: PosterCanvas,
        payload: AssetPositionSharePayload,
        scope: AssetPositionShareScope,
        hideAmounts: Boolean,
        strings: SharePosterStrings,
        isDark: Boolean,
    ) {
        val style = SharePosterStyle.forTheme(isDark)
        val perf = scope.performance(payload.position)
        val tint = if (perf.isPositive) style.positive else style.negative
        drawBackground(canvas, accentTint = tint, style = style)

        val pad = 80f
        val contentW = canvas.width - 2f * pad

        // Header
        val symbolStyle = PosterTextStyle(92f, style.primaryText, PosterFontWeight.BLACK, monospaced = true)
        canvas.drawText(payload.symbol, pad, pad + 76f, symbolStyle)
        val symW = canvas.measureTextWidth(payload.symbol, symbolStyle)

        if (payload.exchange.isNotBlank() && payload.exchange != AppFormatting.PLACEHOLDER) {
            drawPillBadge(
                canvas = canvas,
                text = payload.exchange,
                x = pad + symW + 20f,
                centerY = pad + 44f,
                bg = style.badgeBackground,
                fg = style.badgeText,
                fontSize = 28f,
            )
        }
        canvas.drawText(
            text = payload.displayName,
            x = pad,
            y = pad + 130f,
            style = PosterTextStyle(38f, style.secondaryText, PosterFontWeight.SEMIBOLD),
            maxWidth = contentW - 260f,
        )

        val scopeTitle = if (scope == AssetPositionShareScope.INTRADAY) strings.intradayPl else strings.positionPl
        drawPillBadgeRight(
            canvas = canvas,
            text = scopeTitle,
            rightX = canvas.width - pad,
            centerY = pad + 44f,
            bg = style.pillBackground,
            fg = style.secondaryText,
            fontSize = 28f,
        )

        // Giant Hero P/L block (respecting hideAmounts privacy switch)
        val heroCenterY = canvas.height * 0.45f
        val pctText = AppFormatting.signedPercent(perf.percent)
        canvas.drawText(
            text = pctText,
            x = pad,
            y = heroCenterY,
            style = PosterTextStyle(156f, tint, PosterFontWeight.BLACK, monospaced = true),
            maxWidth = contentW,
        )

        if (hideAmounts) {
            drawPillBadge(
                canvas = canvas,
                text = strings.amountsHiddenLabel,
                x = pad,
                centerY = heroCenterY + 84f,
                bg = style.badgeBackground,
                fg = style.secondaryText,
                fontSize = 30f,
            )
        } else {
            val amountStr = AppFormatting.signedMoney(perf.amount, currencyCode = payload.currencyCode)
            canvas.drawText(
                text = amountStr,
                x = pad,
                y = heroCenterY + 94f,
                style = PosterTextStyle(64f, style.primaryText, PosterFontWeight.BOLD, monospaced = true),
                maxWidth = contentW,
            )
        }

        // Price strip: Entry vs Latest unit price
        val stripRect = PosterRect(pad, canvas.height - pad - 240f, contentW, 152f)
        drawMetricsStrip(
            canvas = canvas,
            rect = stripRect,
            items = listOf(
                strings.entryPriceLabel to AppFormatting.money(payload.position.averageEntryPriceDecimal, payload.currencyCode),
                strings.latestPriceLabel to AppFormatting.money(payload.position.currentPriceDecimal, payload.currencyCode),
            ),
            style = style,
        )

        drawFooter(
            canvas = canvas,
            timestampText = formatTimestamp(payload.capturedAtEpochMs, strings.isChinese),
            style = style,
        )
    }

    fun renderThemeShare(
        canvas: PosterCanvas,
        payload: ThemeSharePayloadModel,
        strings: SharePosterStrings,
        isDark: Boolean,
    ) {
        val style = SharePosterStyle.forTheme(isDark)
        val changePct = payload.quote?.changePercent
        val tint = when {
            changePct == null || changePct.compareTo(BigDecimal.ZERO) == 0 -> PosterColor.BRAND
            changePct > BigDecimal.ZERO -> style.positive
            else -> style.negative
        }
        drawBackground(canvas, accentTint = tint, style = style)

        val pad = 72f
        val contentW = canvas.width - 2f * pad

        // Header: Theme Title + Heat Rank Badge
        var titleMaxW = contentW
        payload.heat?.let { heat ->
            val badgeText = strings.heatRankFormat(heat.rank)
            val badgeW = drawPillBadgeRight(
                canvas = canvas,
                text = badgeText,
                rightX = canvas.width - pad,
                centerY = pad + 34f,
                bg = PosterColor.BRAND.withAlpha(0.18f),
                fg = PosterColor.BRAND,
                fontSize = 28f,
            )
            titleMaxW -= (badgeW + 20f)
        }
        canvas.drawText(
            text = payload.theme.title,
            x = pad,
            y = pad + 52f,
            style = PosterTextStyle(56f, style.primaryText, PosterFontWeight.BLACK),
            maxWidth = titleMaxW,
        )

        // Hero theme change %
        val heroY = pad + 178f
        canvas.drawText(
            text = ThemeSharePayloadModel.formattedPercent(changePct),
            x = pad,
            y = heroY,
            style = PosterTextStyle(112f, tint, PosterFontWeight.BLACK, monospaced = true),
        )

        // Breadth summary + proportional bar
        var nextY = heroY + 46f
        payload.quote?.let { quote ->
            val advStr = strings.advancersFormat(quote.advancers)
            val decStr = strings.declinersFormat(quote.decliners)
            canvas.drawText(
                text = "$advStr  ·  $decStr",
                x = pad,
                y = nextY,
                style = PosterTextStyle(30f, style.secondaryText, PosterFontWeight.SEMIBOLD, monospaced = true),
            )
            nextY += 26f
            drawBreadthBar(
                canvas = canvas,
                rect = PosterRect(pad, nextY, contentW, 14f),
                advancers = quote.advancers,
                unchanged = quote.flat,
                decliners = quote.decliners,
                style = style,
            )
            nextY += 46f
        }

        // Squarified treemap heatmap
        val hasBrief = payload.brief != null
        val footerReserve = 120f
        val briefReserve = if (hasBrief) 310f else 0f
        val heatmapHeight = (canvas.height - nextY - briefReserve - footerReserve - pad).coerceAtLeast(360f)
        val heatmapRect = PosterRect(pad, nextY, contentW, heatmapHeight)
        drawThemeHeatmap(
            canvas = canvas,
            rect = heatmapRect,
            tiles = payload.tiles,
            isDark = isDark,
            style = style,
        )

        // Optional matched-session AI Brief card
        payload.brief?.let { brief ->
            val briefRect = PosterRect(pad, heatmapRect.bottom + 30f, contentW, 250f)
            canvas.drawRoundRect(
                rect = briefRect,
                cornerRadius = 28f,
                fillColor = style.metricBackground,
                strokeColor = style.metricBorder,
                strokeWidth = 2f,
            )
            canvas.drawText(
                text = strings.slotLabel(brief.slot),
                x = briefRect.left + 28f,
                y = briefRect.top + 46f,
                style = PosterTextStyle(26f, PosterColor.BRAND, PosterFontWeight.BOLD),
                maxWidth = briefRect.width - 56f,
            )
            canvas.drawText(
                text = brief.headline,
                x = briefRect.left + 28f,
                y = briefRect.top + 104f,
                style = PosterTextStyle(34f, style.primaryText, PosterFontWeight.BOLD),
                maxWidth = briefRect.width - 56f,
            )
            brief.analysis?.let { analysis ->
                canvas.drawText(
                    text = analysis,
                    x = briefRect.left + 28f,
                    y = briefRect.top + 162f,
                    style = PosterTextStyle(28f, style.secondaryText, PosterFontWeight.REGULAR),
                    maxWidth = briefRect.width - 56f,
                )
            }
        }

        // Footer with session date + optional session pill
        val footerRightText = buildString {
            payload.session?.let { sess ->
                append(strings.sessionLabel(sess))
                append(" · ")
            }
            append(payload.sessionDateText)
        }
        drawFooter(canvas = canvas, timestampText = footerRightText, style = style)
    }

    fun renderPositionsShare(
        canvas: PosterCanvas,
        payload: PositionsSharePayload,
        hideAmounts: Boolean,
        strings: SharePosterStrings,
        isDark: Boolean,
    ) {
        val style = SharePosterStyle.forTheme(isDark)
        val totalPl = PositionsShareCalculator.totalUnrealizedPl(payload.positions)
        val totalPlPct = PositionsShareCalculator.totalUnrealizedPlPercent(payload.positions)
        val isPositive = (totalPl ?: totalPlPct ?: BigDecimal.ZERO) >= BigDecimal.ZERO
        val tint = if (isPositive) style.positive else style.negative
        drawBackground(canvas, accentTint = tint, style = style)

        val pad = 76f
        val contentW = canvas.width - 2f * pad

        // Header
        canvas.drawText(
            text = strings.portfolioSnapshot,
            x = pad,
            y = pad + 44f,
            style = PosterTextStyle(48f, style.primaryText, PosterFontWeight.BLACK),
            maxWidth = contentW - 220f,
        )
        drawPillBadgeRight(
            canvas = canvas,
            text = strings.positionCountFormat(payload.positions.size),
            rightX = canvas.width - pad,
            centerY = pad + 28f,
            bg = style.badgeBackground,
            fg = style.badgeText,
            fontSize = 26f,
            monospaced = true,
        )

        // Hero P/L
        canvas.drawText(
            text = strings.unrealizedPlLabel,
            x = pad,
            y = pad + 114f,
            style = PosterTextStyle(26f, style.metricTitleText, PosterFontWeight.BOLD),
        )
        canvas.drawText(
            text = AppFormatting.signedPercent(totalPlPct),
            x = pad,
            y = pad + 216f,
            style = PosterTextStyle(112f, tint, PosterFontWeight.BLACK, monospaced = true),
            maxWidth = contentW,
        )
        var nextY = pad + 276f
        if (hideAmounts) {
            drawPillBadge(
                canvas = canvas,
                text = strings.amountsHiddenLabel,
                x = pad,
                centerY = nextY - 6f,
                bg = style.badgeBackground,
                fg = style.secondaryText,
                fontSize = 26f,
            )
            nextY += 44f
        } else if (totalPl != null) {
            canvas.drawText(
                text = AppFormatting.signedMoney(totalPl, payload.currencyCode),
                x = pad,
                y = nextY,
                style = PosterTextStyle(48f, style.primaryText, PosterFontWeight.BOLD, monospaced = true),
                maxWidth = contentW,
            )
            nextY += 44f
        }

        // Allocation Donut + Legend Card
        val slices = PositionsShareCalculator.allocationSlices(
            positions = payload.positions,
            limit = 6,
            otherLabel = strings.otherLabel,
        )
        val allocCardRect = PosterRect(pad, nextY + 12f, contentW, 270f)
        canvas.drawRoundRect(
            rect = allocCardRect,
            cornerRadius = 32f,
            fillColor = style.metricBackground,
            strokeColor = style.metricBorder,
            strokeWidth = 2f,
        )
        val donutRect = PosterRect(
            left = allocCardRect.left + 36f,
            top = allocCardRect.top + 38f,
            width = 194f,
            height = 194f,
        )
        drawDonutChart(
            canvas = canvas,
            rect = donutRect,
            slices = slices,
            positionCount = payload.positions.size,
            countSubtitle = strings.positionCountFormat(payload.positions.size),
            style = style,
        )

        val legendX = donutRect.right + 40f
        canvas.drawText(
            text = strings.allocationLabel,
            x = legendX,
            y = allocCardRect.top + 48f,
            style = PosterTextStyle(24f, style.metricTitleText, PosterFontWeight.BOLD),
        )
        var legendY = allocCardRect.top + 86f
        slices.take(5).forEach { slice ->
            val sliceColor = PositionsSharePalette.SLICE_COLORS[slice.colorIndex % PositionsSharePalette.SLICE_COLORS.size]
            canvas.drawCircle(PosterPoint(legendX + 8f, legendY - 8f), 8f, sliceColor)
            canvas.drawText(
                text = slice.title,
                x = legendX + 28f,
                y = legendY,
                style = PosterTextStyle(26f, style.primaryText, PosterFontWeight.BOLD),
                maxWidth = allocCardRect.right - legendX - 130f,
            )
            canvas.drawText(
                text = slice.percentText,
                x = allocCardRect.right - 32f,
                y = legendY,
                style = PosterTextStyle(26f, style.secondaryText, PosterFontWeight.SEMIBOLD, PosterTextAlign.RIGHT, monospaced = true),
            )
            legendY += 36f
        }

        // Holdings table
        val rows = PositionsShareCalculator.visibleRows(payload.positions, limit = 5)
        val hiddenCount = (payload.positions.size - rows.size).coerceAtLeast(0)
        val holdingsHeaderY = allocCardRect.bottom + 54f
        canvas.drawText(
            text = strings.holdingsLabel,
            x = pad,
            y = holdingsHeaderY,
            style = PosterTextStyle(34f, style.primaryText, PosterFontWeight.BLACK),
        )
        if (hiddenCount > 0) {
            canvas.drawText(
                text = strings.morePositionsFormat(hiddenCount),
                x = canvas.width - pad,
                y = holdingsHeaderY,
                style = PosterTextStyle(26f, style.tertiaryText, PosterFontWeight.SEMIBOLD, PosterTextAlign.RIGHT),
            )
        }

        val tableTop = holdingsHeaderY + 24f
        val rowHeight = 64f
        val tableHeight = 56f + rows.size * rowHeight + 16f
        val tableRect = PosterRect(pad, tableTop, contentW, tableHeight)
        canvas.drawRoundRect(
            rect = tableRect,
            cornerRadius = 32f,
            fillColor = style.metricBackground,
            strokeColor = style.metricBorder,
            strokeWidth = 2f,
        )

        val colSymbolX = tableRect.left + 32f
        val colEntryX = tableRect.left + contentW * 0.42f
        val colLatestX = tableRect.left + contentW * 0.68f
        val colReturnX = tableRect.right - 32f

        val headerTextY = tableRect.top + 38f
        val headerStyle = PosterTextStyle(22f, style.metricTitleText, PosterFontWeight.BOLD)
        canvas.drawText(strings.assetCodeColumn, colSymbolX, headerTextY, headerStyle)
        canvas.drawText(strings.entryColumn, colEntryX, headerTextY, headerStyle.copy(align = PosterTextAlign.RIGHT))
        canvas.drawText(strings.latestColumn, colLatestX, headerTextY, headerStyle.copy(align = PosterTextAlign.RIGHT))
        canvas.drawText(strings.returnColumn, colReturnX, headerTextY, headerStyle.copy(align = PosterTextAlign.RIGHT))
        canvas.drawLine(
            PosterPoint(tableRect.left + 24f, tableRect.top + 54f),
            PosterPoint(tableRect.right - 24f, tableRect.top + 54f),
            style.divider,
            2f,
        )

        rows.forEachIndexed { idx, pos ->
            val rowCenterY = tableRect.top + 54f + idx * rowHeight + 42f
            val rowTint = if ((pos.unrealizedPlpcDecimal ?: BigDecimal.ZERO) >= BigDecimal.ZERO) {
                style.positive
            } else {
                style.negative
            }
            canvas.drawText(
                text = pos.symbol.trim().uppercase(),
                x = colSymbolX,
                y = rowCenterY,
                style = PosterTextStyle(28f, style.primaryText, PosterFontWeight.BOLD, monospaced = true),
            )
            // When hideAmounts is enabled, omit dollar amounts/entry cost and show masked token instead.
            val entryText = if (hideAmounts) "••••" else AppFormatting.money(pos.averageEntryPriceDecimal, payload.currencyCode)
            val latestText = if (hideAmounts) "••••" else AppFormatting.money(pos.currentPriceDecimal, payload.currencyCode)
            canvas.drawText(
                text = entryText,
                x = colEntryX,
                y = rowCenterY,
                style = PosterTextStyle(26f, style.secondaryText, PosterFontWeight.MEDIUM, PosterTextAlign.RIGHT, monospaced = true),
            )
            canvas.drawText(
                text = latestText,
                x = colLatestX,
                y = rowCenterY,
                style = PosterTextStyle(26f, style.secondaryText, PosterFontWeight.MEDIUM, PosterTextAlign.RIGHT, monospaced = true),
            )
            canvas.drawText(
                text = AppFormatting.signedPercent(pos.unrealizedPlpcDecimal),
                x = colReturnX,
                y = rowCenterY,
                style = PosterTextStyle(28f, rowTint, PosterFontWeight.BOLD, PosterTextAlign.RIGHT, monospaced = true),
            )
            if (idx < rows.lastIndex) {
                val divY = tableRect.top + 54f + (idx + 1) * rowHeight
                canvas.drawLine(
                    PosterPoint(tableRect.left + 24f, divY),
                    PosterPoint(tableRect.right - 24f, divY),
                    style.divider,
                    1.5f,
                )
            }
        }

        drawFooter(
            canvas = canvas,
            timestampText = formatTimestamp(payload.capturedAtEpochMs, strings.isChinese),
            style = style,
        )
    }

    private fun drawBackground(
        canvas: PosterCanvas,
        accentTint: PosterColor,
        style: SharePosterStyle,
    ) {
        val fullRect = PosterRect(0f, 0f, canvas.width, canvas.height)
        canvas.drawLinearGradient(
            rect = fullRect,
            colors = style.backgroundColors,
            start = PosterPoint(0f, 0f),
            end = PosterPoint(canvas.width, canvas.height),
        )
        canvas.drawRadialGradient(
            center = PosterPoint(canvas.width * 0.92f, canvas.height * 0.14f),
            radius = 720f,
            colors = listOf(
                accentTint.withAlpha(style.ambientGlowOpacity),
                accentTint.withAlpha(style.ambientGlowOpacity * 0.32f),
                PosterColor.TRANSPARENT,
            ),
            stops = listOf(0f, 0.45f, 1f),
        )

        val spacing = 48f
        val radius = 2.5f
        val focalX = canvas.width * 0.88f
        val focalY = canvas.height * 0.22f
        val maxDist = hypot(canvas.width * 0.72f, canvas.height * 0.56f)
        var y = spacing * 0.5f
        while (y < canvas.height) {
            var x = spacing * 0.5f
            while (x < canvas.width) {
                val dist = hypot(x - focalX, y - focalY)
                val norm = max(0f, 1f - dist / maxDist)
                val falloff = norm * norm
                if (falloff > 0.02f) {
                    canvas.drawCircle(
                        center = PosterPoint(x, y),
                        radius = radius,
                        fillColor = style.dotGridColor.withAlpha(style.dotGridOpacity * falloff),
                    )
                }
                x += spacing
            }
            y += spacing
        }
    }

    private fun drawSparklineChart(
        canvas: PosterCanvas,
        rect: PosterRect,
        points: List<FinancialChartPoint>,
        tradeMarkers: List<FinancialChartTradeMarker>,
        tint: PosterColor,
        style: SharePosterStyle,
    ) {
        canvas.drawRoundRect(
            rect = rect,
            cornerRadius = 32f,
            fillColor = style.metricBackground,
            strokeColor = style.metricBorder,
            strokeWidth = 2f,
        )
        val insetRect = rect.inset(28f, 32f)
        for (step in 1..3) {
            val gy = insetRect.top + insetRect.height * (step / 4f)
            canvas.drawLine(
                PosterPoint(insetRect.left, gy),
                PosterPoint(insetRect.right, gy),
                style.chartGrid,
                2f,
            )
        }
        if (points.size < 2) return

        val sampled = FinancialChartDownsampler.lttb(points, MAX_SPARKLINE_POINTS)
        val minClose = sampled.minOf { it.close }
        val maxClose = sampled.maxOf { it.close }
        val span = (maxClose - minClose).coerceAtLeast(1e-6)
        val minX = sampled.first().x
        val maxX = sampled.last().x
        val xSpan = (maxX - minX).coerceAtLeast(1e-6)

        val mapped = sampled.map { pt ->
            val fx = ((pt.x - minX) / xSpan).toFloat().coerceIn(0f, 1f)
            val fy = ((pt.close - minClose) / span).toFloat().coerceIn(0f, 1f)
            PosterPoint(
                x = insetRect.left + fx * insetRect.width,
                y = insetRect.bottom - fy * insetRect.height,
            )
        }

        canvas.drawPolyline(
            points = mapped,
            color = tint,
            strokeWidth = 6f,
            closedFillColors = listOf(
                tint.withAlpha(style.chartFillOpacity),
                tint.withAlpha(0.01f),
            ),
            baselineY = insetRect.bottom,
        )

        // Optional trade execution markers
        for (marker in tradeMarkers) {
            val fx = ((marker.x - minX) / xSpan).toFloat().coerceIn(0f, 1f)
            val fy = ((marker.averagePrice - minClose) / span).toFloat().coerceIn(0f, 1f)
            val mx = insetRect.left + fx * insetRect.width
            val my = insetRect.bottom - fy * insetRect.height
            val mColor = if (marker.side == FinancialChartTradeSide.BUY) style.positive else style.negative
            canvas.drawCircle(PosterPoint(mx, my), 10f, style.primaryText)
            canvas.drawCircle(PosterPoint(mx, my), 7f, mColor)
        }

        mapped.lastOrNull()?.let { endPt ->
            canvas.drawCircle(endPt, 12f, tint.withAlpha(0.28f))
            canvas.drawCircle(endPt, 6.5f, tint)
        }
    }

    private fun drawMetricsStrip(
        canvas: PosterCanvas,
        rect: PosterRect,
        items: List<Pair<String, String>>,
        style: SharePosterStyle,
    ) {
        canvas.drawRoundRect(
            rect = rect,
            cornerRadius = 36f,
            fillColor = style.metricBackground,
            strokeColor = style.metricBorder,
            strokeWidth = 2f,
        )
        if (items.isEmpty()) return
        val cellW = rect.width / items.size
        items.forEachIndexed { idx, (label, value) ->
            val left = rect.left + idx * cellW
            canvas.drawText(
                text = label,
                x = left + 28f,
                y = rect.top + 52f,
                style = PosterTextStyle(24f, style.metricTitleText, PosterFontWeight.BOLD),
                maxWidth = cellW - 44f,
            )
            canvas.drawText(
                text = value,
                x = left + 28f,
                y = rect.top + 108f,
                style = PosterTextStyle(36f, style.primaryText, PosterFontWeight.BLACK, monospaced = true),
                maxWidth = cellW - 44f,
            )
            if (idx < items.lastIndex) {
                val divX = left + cellW
                canvas.drawLine(
                    PosterPoint(divX, rect.top + 28f),
                    PosterPoint(divX, rect.bottom - 28f),
                    style.divider,
                    2f,
                )
            }
        }
    }

    private fun drawBreadthBar(
        canvas: PosterCanvas,
        rect: PosterRect,
        advancers: Int,
        unchanged: Int,
        decliners: Int,
        style: SharePosterStyle,
    ) {
        val segments = listOf(
            advancers to style.positive,
            unchanged to style.badgeBackground,
            decliners to style.negative,
        ).filter { it.first > 0 }

        if (segments.isEmpty()) {
            canvas.drawRoundRect(rect, rect.height * 0.5f, style.badgeBackground)
            return
        }
        val gap = 8f
        val total = segments.sumOf { it.first }.toFloat()
        val usableW = (rect.width - gap * (segments.size - 1)).coerceAtLeast(0f)
        var x = rect.left
        for ((count, color) in segments) {
            val w = usableW * (count / total)
            if (w > 1f) {
                canvas.drawRoundRect(
                    rect = PosterRect(x, rect.top, w, rect.height),
                    cornerRadius = rect.height * 0.5f,
                    fillColor = color,
                )
            }
            x += w + gap
        }
    }

    private fun drawThemeHeatmap(
        canvas: PosterCanvas,
        rect: PosterRect,
        tiles: List<ThemeShareTile>,
        isDark: Boolean,
        style: SharePosterStyle,
    ) {
        if (tiles.isEmpty()) {
            canvas.drawRoundRect(rect, 28f, style.metricBackground, style.metricBorder, 2f)
            return
        }

        val palette = ThemeShareHeatPalette(isDark)
        val smallestMove = ThemeSharePayloadModel.smallestMove(tiles)
        val largestMove = ThemeSharePayloadModel.largestMove(tiles)
        val weights = ThemeSharePayloadModel.weights(tiles)
        val rects = SquarifiedTreemapLayout.rects(weights, rect.width.toDouble(), rect.height.toDouble())

        canvas.drawRoundRect(rect, 24f, style.metricBackground)
        canvas.drawClippedRect(rect) {
            tiles.zip(rects).forEach { (tile, r) ->
                if (r.width <= 0.5 || r.height <= 0.5) return@forEach
                val cellRect = PosterRect(
                    left = rect.left + r.x.toFloat(),
                    top = rect.top + r.y.toFloat(),
                    width = r.width.toFloat(),
                    height = r.height.toFloat(),
                )
                val fill = palette.rgb(tile.changePercent, smallestMove, largestMove)
                drawRoundRect(cellRect.inset(-0.5f, -0.5f), 0f, fill)
            }

            // Inner cell separator lines
            rects.forEach { r ->
                if (r.width <= 0.5 || r.height <= 0.5) return@forEach
                val cellRight = rect.left + r.maxX.toFloat()
                val cellBottom = rect.top + r.maxY.toFloat()
                val cellLeft = rect.left + r.minX.toFloat()
                val cellTop = rect.top + r.minY.toFloat()
                if (r.maxX < rect.width - 1.0) {
                    drawLine(PosterPoint(cellRight, cellTop), PosterPoint(cellRight, cellBottom), palette.separator, 2f)
                }
                if (r.maxY < rect.height - 1.0) {
                    drawLine(PosterPoint(cellLeft, cellBottom), PosterPoint(cellRight, cellBottom), palette.separator, 2f)
                }
            }

            // Cell labels
            tiles.zip(rects).forEach { (tile, r) ->
                if (r.width <= 40.0 || r.height <= 36.0) return@forEach
                drawHeatmapTileLabel(this, tile, rect.left, rect.top, r)
            }
        }
    }

    private fun drawHeatmapTileLabel(
        canvas: PosterCanvas,
        tile: ThemeShareTile,
        originX: Float,
        originY: Float,
        r: TreemapRect,
    ) {
        val cellLeft = originX + r.x.toFloat()
        val cellTop = originY + r.y.toFloat()
        val cellW = r.width.toFloat()
        val cellH = r.height.toFloat()
        val cx = cellLeft + cellW * 0.5f
        val cy = cellTop + cellH * 0.5f
        val availW = (cellW - 18f).coerceAtLeast(16f)
        val availH = (cellH - 16f).coerceAtLeast(16f)

        val baseSize = (min(availW * 0.34f, availH * 0.42f)).coerceIn(18f, 44f)
        val pctLabel = tile.changePercent?.let { ThemeSharePayloadModel.formattedPercent(it) }

        if (pctLabel != null && availH >= 64f && availW >= 78f) {
            val symStyle = PosterTextStyle(baseSize, ThemeShareHeatPalette.LABEL_COLOR, PosterFontWeight.BLACK, PosterTextAlign.CENTER)
            val pctStyle = PosterTextStyle(baseSize * 0.72f, ThemeShareHeatPalette.LABEL_COLOR, PosterFontWeight.BOLD, PosterTextAlign.CENTER, monospaced = true)
            val symW = canvas.measureTextWidth(tile.label, symStyle)
            val pctW = canvas.measureTextWidth(pctLabel, pctStyle)
            val scale = min(1f, availW / max(symW, pctW).coerceAtLeast(1f))
            val adjSym = (baseSize * scale).coerceAtLeast(18f)
            val adjPct = (adjSym * 0.75f).coerceAtLeast(14f)
            canvas.drawText(
                text = tile.label,
                x = cx,
                y = cy - adjPct * 0.15f,
                style = symStyle.copy(sizePx = adjSym),
                maxWidth = availW,
            )
            canvas.drawText(
                text = pctLabel,
                x = cx,
                y = cy + adjPct * 0.95f,
                style = pctStyle.copy(sizePx = adjPct),
                maxWidth = availW,
            )
        } else {
            val symOnlyStyle = PosterTextStyle(
                sizePx = min(baseSize, 28f),
                color = ThemeShareHeatPalette.LABEL_COLOR,
                weight = PosterFontWeight.BLACK,
                align = PosterTextAlign.CENTER,
            )
            canvas.drawText(
                text = tile.label,
                x = cx,
                y = cy + symOnlyStyle.sizePx * 0.35f,
                style = symOnlyStyle,
                maxWidth = availW,
            )
        }
    }

    private fun drawDonutChart(
        canvas: PosterCanvas,
        rect: PosterRect,
        slices: List<com.zhmushan.vicu.core.model.PositionsShareAllocationSlice>,
        positionCount: Int,
        countSubtitle: String,
        style: SharePosterStyle,
    ) {
        val total = slices.fold(BigDecimal.ZERO) { acc, s -> acc.add(s.value) }
        val strokeW = 32f
        if (slices.isEmpty() || total <= BigDecimal.ZERO) {
            canvas.drawDonutArc(rect, 0f, 360f, style.badgeBackground, strokeW)
        } else {
            var startAngle = -90f
            val gapDeg = if (slices.size > 1) 2.5f else 0f
            for (slice in slices) {
                val frac = slice.value.divide(total, 6, RoundingMode.HALF_UP).toFloat()
                val rawSweep = frac * 360f
                val sweep = (rawSweep - gapDeg).coerceAtLeast(1f)
                val color = PositionsSharePalette.SLICE_COLORS[slice.colorIndex % PositionsSharePalette.SLICE_COLORS.size]
                canvas.drawDonutArc(rect, startAngle, sweep, color, strokeW)
                startAngle += rawSweep
            }
        }
        canvas.drawText(
            text = positionCount.toString(),
            x = rect.centerX,
            y = rect.centerY + 8f,
            style = PosterTextStyle(48f, style.primaryText, PosterFontWeight.BLACK, PosterTextAlign.CENTER, monospaced = true),
        )
        canvas.drawText(
            text = countSubtitle,
            x = rect.centerX,
            y = rect.centerY + 34f,
            style = PosterTextStyle(18f, style.tertiaryText, PosterFontWeight.BOLD, PosterTextAlign.CENTER),
            maxWidth = rect.width - 56f,
        )
    }

    private fun drawFooter(
        canvas: PosterCanvas,
        timestampText: String,
        style: SharePosterStyle,
    ) {
        val pad = 80f
        val footerY = canvas.height - pad + 8f
        canvas.drawCircle(PosterPoint(pad + 8f, footerY - 10f), 8f, PosterColor.BRAND)
        canvas.drawText(
            text = "@Vicu",
            x = pad + 28f,
            y = footerY,
            style = PosterTextStyle(34f, style.primaryText, PosterFontWeight.BLACK),
        )
        canvas.drawText(
            text = timestampText,
            x = canvas.width - pad,
            y = footerY,
            style = PosterTextStyle(26f, style.tertiaryText, PosterFontWeight.SEMIBOLD, PosterTextAlign.RIGHT, monospaced = true),
            maxWidth = canvas.width * 0.55f,
        )
    }

    private fun drawPillBadge(
        canvas: PosterCanvas,
        text: String,
        x: Float,
        centerY: Float,
        bg: PosterColor,
        fg: PosterColor,
        fontSize: Float,
        monospaced: Boolean = false,
    ): Float {
        val textStyle = PosterTextStyle(fontSize, fg, PosterFontWeight.BOLD, monospaced = monospaced)
        val textW = canvas.measureTextWidth(text, textStyle)
        val h = fontSize + 24f
        val w = textW + 40f
        canvas.drawRoundRect(
            rect = PosterRect(x, centerY - h * 0.5f, w, h),
            cornerRadius = h * 0.5f,
            fillColor = bg,
        )
        canvas.drawText(text, x + 20f, centerY + fontSize * 0.35f, textStyle)
        return w
    }

    private fun drawPillBadgeRight(
        canvas: PosterCanvas,
        text: String,
        rightX: Float,
        centerY: Float,
        bg: PosterColor,
        fg: PosterColor,
        fontSize: Float,
        monospaced: Boolean = false,
    ): Float {
        val textStyle = PosterTextStyle(fontSize, fg, PosterFontWeight.BOLD, monospaced = monospaced)
        val textW = canvas.measureTextWidth(text, textStyle)
        val h = fontSize + 24f
        val w = textW + 40f
        val x = rightX - w
        canvas.drawRoundRect(
            rect = PosterRect(x, centerY - h * 0.5f, w, h),
            cornerRadius = h * 0.5f,
            fillColor = bg,
        )
        canvas.drawText(text, x + 20f, centerY + fontSize * 0.35f, textStyle)
        return w
    }

    private fun formatTimestamp(epochMs: Long, isChinese: Boolean): String {
        val fmt = if (isChinese) ZH_TIMESTAMP_FORMATTER else TIMESTAMP_FORMATTER
        return fmt.format(Instant.ofEpochMilli(epochMs))
    }
}
