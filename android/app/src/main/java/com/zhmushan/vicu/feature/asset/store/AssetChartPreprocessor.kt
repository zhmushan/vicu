package com.zhmushan.vicu.feature.asset.store

import com.zhmushan.vicu.core.charts.FinancialChartBaselinePolicy
import com.zhmushan.vicu.core.charts.FinancialChartKind
import com.zhmushan.vicu.core.charts.FinancialChartPoint
import com.zhmushan.vicu.core.charts.FinancialChartSeries
import com.zhmushan.vicu.core.charts.FinancialChartYScaleConfig
import com.zhmushan.vicu.core.charts.mapper.AssetChartTradeMarkerSet
import com.zhmushan.vicu.core.charts.mapper.AssetIntradaySessionContext
import com.zhmushan.vicu.core.charts.mapper.AssetIntradaySessionMapper
import com.zhmushan.vicu.core.charts.mapper.AssetParsedMarketBar
import com.zhmushan.vicu.core.charts.mapper.AssetTradeMarkerMapper
import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaMarketDataFeed
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaStockQuote
import com.zhmushan.vicu.core.model.AlpacaStockTrade
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.AssetSessionProgress
import java.math.BigDecimal

data class AssetPreparedChartOutput(
    val series: FinancialChartSeries,
    val tradeMarkerSet: AssetChartTradeMarkerSet,
    val effectiveBaseline: BigDecimal?,
)

/**
 * Pure preprocessing pipeline converting raw OHLC bars, session progress, and trade history
 * into immutable `FinancialChartSeries` ready for Compose Canvas rendering.
 */
object AssetChartPreprocessor {

    fun build(
        symbol: String,
        sourceBars: List<AlpacaMarketBar>,
        range: AssetChartRange,
        chartKind: FinancialChartKind,
        feed: AlpacaMarketDataFeed,
        priceChangeBaseline: BigDecimal?,
        sessionProgress: AssetSessionProgress? = null,
        latestTrade: AlpacaStockTrade? = null,
        quote: AlpacaStockQuote? = null,
        latestOvernightBar: AlpacaMarketBar? = null,
        overnightSupplementEntries: List<AssetParsedMarketBar> = emptyList(),
        orders: List<AlpacaOrder> = emptyList(),
        showsTradeMarkers: Boolean = true,
    ): AssetPreparedChartOutput {
        val renderInput = AssetIntradaySessionMapper.makeRenderInput(
            sourceBars = sourceBars,
            range = range,
            priceChangeBaseline = priceChangeBaseline,
            context = AssetIntradaySessionContext(
                symbol = symbol,
                feed = feed,
                sessionProgress = sessionProgress,
                latestTrade = latestTrade,
                quote = quote,
                latestOvernightBar = latestOvernightBar,
                overnightSupplementEntries = overnightSupplementEntries,
            ),
        )

        val points = renderInput.bars.mapNotNull { input ->
            val epochMs = input.epochMillis ?: return@mapNotNull null
            val open = input.bar.open?.toDouble()
            val close = input.bar.close?.toDouble() ?: return@mapNotNull null
            val resolvedOpen = open ?: close
            val high = input.bar.high?.toDouble() ?: maxOf(resolvedOpen, close)
            val low = input.bar.low?.toDouble() ?: minOf(resolvedOpen, close)
            FinancialChartPoint.ohlc(
                epochMillis = epochMs,
                x = input.xPosition,
                open = resolvedOpen,
                high = high,
                low = low,
                close = close,
                volume = input.bar.volume?.toDouble() ?: 0.0,
                session = input.session,
            )
        }

        val markerSet = if (orders.isNotEmpty() && points.isNotEmpty()) {
            val executions = AssetTradeMarkerMapper.executions(orders, symbol)
            AssetTradeMarkerMapper.map(
                executions = executions,
                points = points,
                range = range,
            )
        } else {
            AssetChartTradeMarkerSet.Empty
        }

        val visibleMarkers = if (showsTradeMarkers) markerSet.markers else emptyList()
        val effectiveBaseline = priceChangeBaseline ?: sourceBars.firstOrNull()?.let { it.open ?: it.close }
        val baselinePolicy = effectiveBaseline?.toDouble()?.let {
            FinancialChartBaselinePolicy.SoftInclude(
                value = it,
                maxExpansionRatio = 0.55,
                showsReferenceLine = true,
            )
        } ?: FinancialChartBaselinePolicy.None

        val series = FinancialChartSeries.create(
            kind = chartKind,
            points = points,
            xDomain = renderInput.xDomain,
            baselinePolicy = baselinePolicy,
            yScaleConfig = FinancialChartYScaleConfig.FinancialPrice,
            allowsZoomAndPan = chartKind == FinancialChartKind.CANDLES || range != AssetChartRange.ONE_DAY,
            tradeMarkers = visibleMarkers,
            tradeMarkersDigest = if (showsTradeMarkers) markerSet.digest else 0L,
            sessionBands = renderInput.sessionBands,
        )

        return AssetPreparedChartOutput(
            series = series,
            tradeMarkerSet = markerSet,
            effectiveBaseline = effectiveBaseline,
        )
    }
}
