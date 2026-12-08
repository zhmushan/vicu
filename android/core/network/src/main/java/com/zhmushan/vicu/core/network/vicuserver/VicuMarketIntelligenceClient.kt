package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.CloudStockInsight
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.MarketPulseIndex
import com.zhmushan.vicu.core.model.MarketPulseNews
import com.zhmushan.vicu.core.model.MarketPulsePoint
import com.zhmushan.vicu.core.model.MarketPulsePointTag
import com.zhmushan.vicu.core.model.MarketPulseThemeFlow
import com.zhmushan.vicu.core.model.MarketPulseThemeNote
import com.zhmushan.vicu.core.model.MarketTemperatureComponent
import com.zhmushan.vicu.core.model.MarketTemperatureKind
import com.zhmushan.vicu.core.model.MarketTemperatureLevel
import com.zhmushan.vicu.core.model.MarketTemperaturePoint
import com.zhmushan.vicu.core.model.StockInsightFetch
import com.zhmushan.vicu.core.model.StockInsightMetrics
import com.zhmushan.vicu.core.model.ThemeBriefMode
import com.zhmushan.vicu.core.model.ThemeBriefSlot
import com.zhmushan.vicu.core.model.ThemeBriefSource
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.math.BigDecimal
import java.net.URI

interface VicuMarketIntelligenceService {
    suspend fun getMarketTemperature(historyDays: Int = 14): CloudMarketTemperature
    suspend fun getMarketPulse(): CloudMarketPulse
    suspend fun getThemeBrief(slug: String): CloudThemeBrief
    suspend fun getStockInsight(symbol: String): StockInsightFetch = StockInsightFetch.Unavailable
}

class VicuMarketIntelligenceClient(
    private val serverClient: VicuServerClient,
) : VicuMarketIntelligenceService {

    @Serializable
    private data class GetMarketTemperatureRequest(
        val historyDays: Int,
    )

    @Serializable
    private data class TemperatureComponentDto(
        val kind: String = "",
        val label: String = "",
        val value: JsonElement? = null,
        val rawValue: JsonElement? = null,
        val score: JsonElement? = null,
        val isRealizedVolatilityFallback: Boolean = false,
        val detail: String? = null,
    ) {
        fun toDomain(): MarketTemperatureComponent {
            val parsedKind = MarketTemperatureKind.parse(kind)
            return MarketTemperatureComponent(
                kind = parsedKind,
                label = label.trim().ifEmpty { parsedKind.rawValue },
                rawValue = VicuProtoJson.decodeProtoBigDecimal(rawValue ?: value),
                score = VicuProtoJson.decodeProtoBigDecimal(score) ?: BigDecimal.ZERO,
                isRealizedVolatilityFallback = isRealizedVolatilityFallback,
                detail = detail?.takeIf { it.isNotBlank() },
            )
        }
    }

    @Serializable
    private data class TemperaturePointDto(
        val date: String = "",
        val dateIso: String = "",
        val score: JsonElement? = null,
    ) {
        fun toDomain(): MarketTemperaturePoint? {
            val rawDate = dateIso.ifBlank { date }.trim()
            val sc = VicuProtoJson.decodeProtoBigDecimal(score) ?: return null
            val point = MarketTemperaturePoint(dateIso = rawDate, score = sc)
            return point.takeIf { it.parsedDate != null }
        }
    }

    @Serializable
    private data class MarketTemperatureDto(
        val score: JsonElement? = null,
        val previousScore: JsonElement? = null,
        val level: String? = null,
        val asOf: String? = null,
        val asOfIso: String? = null,
        val stale: Boolean = false,
        val components: List<TemperatureComponentDto> = emptyList(),
        val history: List<TemperaturePointDto> = emptyList(),
        val summary: String = "",
        val generatedAt: String? = null,
        val slot: String? = null,
    ) {
        fun toDomain(): CloudMarketTemperature {
            val resolvedScore = VicuProtoJson.decodeProtoBigDecimal(score) ?: BigDecimal.ZERO
            val resolvedLevel = level?.trim()?.lowercase()?.let { raw ->
                MarketTemperatureLevel.entries.firstOrNull { it.rawValue == raw }
            } ?: MarketTemperatureLevel.fromScore(resolvedScore)
            return CloudMarketTemperature(
                score = resolvedScore,
                previousScore = VicuProtoJson.decodeProtoBigDecimal(previousScore),
                level = resolvedLevel,
                asOfIso = asOfIso ?: asOf.orEmpty(),
                stale = stale,
                components = components.map { it.toDomain() },
                history = history.mapNotNull { it.toDomain() }.sortedBy { it.dateIso },
                summary = summary.trim(),
                generatedAtIso = generatedAt?.trim()?.takeIf { it.isNotEmpty() },
                slot = ThemeBriefSlot.parse(slot),
            )
        }
    }

    @Serializable
    private data class GetMarketTemperatureResponse(
        val temperature: MarketTemperatureDto? = null,
    )

    @Serializable
    private class EmptyRequest

    @Serializable
    private data class ThemeBriefSourceDto(
        val headline: String? = null,
        val source: String? = null,
        val url: String? = null,
        val symbols: List<String> = emptyList(),
        val publishedAt: String? = null,
        val publishedAtIso: String? = null,
    ) {
        fun toDomain(): ThemeBriefSource? {
            val cleanHeadline = headline?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return ThemeBriefSource(
                headline = cleanHeadline,
                source = source?.trim().orEmpty(),
                url = sanitizeHttpUrl(url),
                symbols = symbols.map { it.trim().uppercase() }.filter { it.isNotEmpty() },
                publishedAtIso = publishedAtIso?.takeIf { it.isNotBlank() }
                    ?: publishedAt?.takeIf { it.isNotBlank() },
            )
        }
    }

    @Serializable
    private data class MarketPulsePointDto(
        val tag: String? = null,
        val textEn: String? = null,
        val textZh: String? = null,
    ) {
        fun toDomain(): MarketPulsePoint? {
            val parsedTag = MarketPulsePointTag.parse(tag) ?: return null
            val en = textEn?.trim().orEmpty()
            val zh = textZh?.trim().orEmpty()
            if (en.isEmpty() && zh.isEmpty()) return null
            return MarketPulsePoint(tag = parsedTag, textEn = en, textZh = zh)
        }
    }

    @Serializable
    private data class MarketPulseIndexDto(
        val symbol: String? = null,
        val changePercent: JsonElement? = null,
        val vsMa20Percent: JsonElement? = null,
        val netInflow: JsonElement? = null,
        val largeNetInflow: JsonElement? = null,
    ) {
        fun toDomain(): MarketPulseIndex? {
            val cleanSym = symbol?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
            return MarketPulseIndex(
                symbol = cleanSym,
                changePercent = VicuProtoJson.decodeProtoBigDecimal(changePercent),
                vsMa20Percent = VicuProtoJson.decodeProtoBigDecimal(vsMa20Percent),
                netInflow = VicuProtoJson.decodeProtoBigDecimal(netInflow),
                largeNetInflow = VicuProtoJson.decodeProtoBigDecimal(largeNetInflow),
            )
        }
    }

    @Serializable
    private data class MarketPulseThemeFlowDto(
        val slug: String? = null,
        val netInflow: JsonElement? = null,
    ) {
        fun toDomain(): MarketPulseThemeFlow? {
            val cleanSlug = slug?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return MarketPulseThemeFlow(
                slug = cleanSlug,
                netInflow = VicuProtoJson.decodeProtoBigDecimal(netInflow) ?: BigDecimal.ZERO,
            )
        }
    }

    @Serializable
    private data class MarketPulseThemeNoteDto(
        val slug: String? = null,
        val changePercent: JsonElement? = null,
        val reasonEn: String? = null,
        val reasonZh: String? = null,
    ) {
        fun toDomain(): MarketPulseThemeNote? {
            val cleanSlug = slug?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return MarketPulseThemeNote(
                slug = cleanSlug,
                changePercent = VicuProtoJson.decodeProtoBigDecimal(changePercent) ?: BigDecimal.ZERO,
                reasonEn = reasonEn?.trim().orEmpty(),
                reasonZh = reasonZh?.trim().orEmpty(),
            )
        }
    }

    @Serializable
    private data class MarketPulseNewsDto(
        val source: ThemeBriefSourceDto? = null,
        val whyEn: String? = null,
        val whyZh: String? = null,
    ) {
        fun toDomain(): MarketPulseNews? {
            val domSource = source?.toDomain() ?: return null
            return MarketPulseNews(
                source = domSource,
                whyEn = whyEn?.trim().orEmpty(),
                whyZh = whyZh?.trim().orEmpty(),
            )
        }
    }

    @Serializable
    private data class MarketPulseDto(
        val headline: String = "",
        val summary: String = "",
        val sessionLabel: String = "",
        val asOf: String? = null,
        val asOfIso: String? = null,
        val keyTakeaways: List<String> = emptyList(),
        val providerName: String? = null,
        val stale: Boolean = false,
        // Upstream Phase 3A Connect-JSON fields
        val sessionDateIso: String? = null,
        val risingThemes: Int = 0,
        val totalThemes: Int = 0,
        val summaryEn: String = "",
        val summaryZh: String = "",
        val leadingSlug: String? = null,
        val laggingSlug: String? = null,
        val suggestedPromptsEn: List<String> = emptyList(),
        val suggestedPromptsZh: List<String> = emptyList(),
        val generatedAt: String? = null,
        val slot: String? = null,
        val points: List<MarketPulsePointDto> = emptyList(),
        val indices: List<MarketPulseIndexDto> = emptyList(),
        val inflows: List<MarketPulseThemeFlowDto> = emptyList(),
        val outflows: List<MarketPulseThemeFlowDto> = emptyList(),
        val leaders: List<MarketPulseThemeNoteDto> = emptyList(),
        val laggards: List<MarketPulseThemeNoteDto> = emptyList(),
        val news: List<MarketPulseNewsDto> = emptyList(),
        val watchEn: List<String> = emptyList(),
        val watchZh: List<String> = emptyList(),
    ) {
        fun toDomain(): CloudMarketPulse = CloudMarketPulse(
            headline = headline.trim(),
            summary = summary.trim().ifEmpty { summaryEn.trim().ifEmpty { summaryZh.trim() } },
            sessionLabel = sessionLabel.trim(),
            asOfIso = asOfIso ?: asOf ?: generatedAt.orEmpty(),
            keyTakeaways = keyTakeaways.filter { it.isNotBlank() },
            providerName = providerName?.takeIf { it.isNotBlank() },
            stale = stale,
            sessionDateIso = sessionDateIso?.trim()?.takeIf { it.isNotEmpty() },
            risingThemes = risingThemes,
            totalThemes = totalThemes,
            summaryEn = summaryEn.trim().ifEmpty { summary.trim() },
            summaryZh = summaryZh.trim(),
            leadingSlug = leadingSlug?.trim()?.takeIf { it.isNotEmpty() },
            laggingSlug = laggingSlug?.trim()?.takeIf { it.isNotEmpty() },
            suggestedPromptsEn = suggestedPromptsEn.filter { it.isNotBlank() },
            suggestedPromptsZh = suggestedPromptsZh.filter { it.isNotBlank() },
            generatedAtIso = generatedAt?.trim()?.takeIf { it.isNotEmpty() },
            slot = ThemeBriefSlot.parse(slot),
            points = points.mapNotNull { it.toDomain() },
            indices = indices.mapNotNull { it.toDomain() },
            inflows = inflows.mapNotNull { it.toDomain() },
            outflows = outflows.mapNotNull { it.toDomain() },
            leaders = leaders.mapNotNull { it.toDomain() },
            laggards = laggards.mapNotNull { it.toDomain() },
            news = news.mapNotNull { it.toDomain() },
            watchEn = watchEn.filter { it.isNotBlank() },
            watchZh = watchZh.filter { it.isNotBlank() },
        )
    }

    @Serializable
    private data class GetMarketPulseResponse(
        val pulse: MarketPulseDto? = null,
    )

    @Serializable
    private data class GetThemeBriefRequest(val slug: String)

    @Serializable
    private data class ThemeBriefDto(
        val slug: String = "",
        val headline: String = "",
        val summary: String = "",
        val catalysts: List<String> = emptyList(),
        val risks: List<String> = emptyList(),
        val asOf: String? = null,
        val asOfIso: String? = null,
        val stale: Boolean = false,
        // Upstream Phase 3A Connect-JSON fields
        val sessionDateIso: String? = null,
        val driverEn: String = "",
        val driverZh: String = "",
        val breadthEn: String = "",
        val breadthZh: String = "",
        val riskEn: String = "",
        val riskZh: String = "",
        val generatedAt: String? = null,
        val mode: String? = null,
        val changePercent: JsonElement? = null,
        val sources: List<ThemeBriefSourceDto> = emptyList(),
        val slot: String? = null,
        val nextUpdateAt: String? = null,
        val pointsEn: List<String> = emptyList(),
        val pointsZh: List<String> = emptyList(),
    ) {
        fun toDomain(fallbackSlug: String): CloudThemeBrief {
            val resolvedMode = when (mode?.trim()) {
                "THEME_BRIEF_MODE_MOVE", "move" -> ThemeBriefMode.MOVE
                else -> ThemeBriefMode.SUMMARY
            }
            return CloudThemeBrief(
                slug = slug.trim().ifBlank { fallbackSlug },
                headline = headline.trim().ifEmpty { driverEn.trim().ifEmpty { driverZh.trim() } },
                summary = summary.trim().ifEmpty { breadthEn.trim().ifEmpty { breadthZh.trim() } },
                catalysts = catalysts.filter { it.isNotBlank() },
                risks = risks.filter { it.isNotBlank() },
                asOfIso = asOfIso ?: asOf ?: generatedAt.orEmpty(),
                stale = stale,
                sessionDateIso = sessionDateIso?.trim()?.takeIf { it.isNotEmpty() },
                driverEn = driverEn.trim().ifEmpty { headline.trim() },
                driverZh = driverZh.trim(),
                breadthEn = breadthEn.trim().ifEmpty { summary.trim() },
                breadthZh = breadthZh.trim(),
                riskEn = riskEn.trim().ifEmpty { risks.firstOrNull().orEmpty() },
                riskZh = riskZh.trim(),
                generatedAtIso = generatedAt?.trim()?.takeIf { it.isNotEmpty() },
                mode = resolvedMode,
                changePercent = VicuProtoJson.decodeProtoBigDecimal(changePercent),
                sources = sources.mapNotNull { it.toDomain() },
                slot = ThemeBriefSlot.parse(slot),
                nextUpdateAtIso = nextUpdateAt?.trim()?.takeIf { it.isNotEmpty() },
                pointsEn = pointsEn.filter { it.isNotBlank() }.ifEmpty { catalysts.filter { it.isNotBlank() } },
                pointsZh = pointsZh.filter { it.isNotBlank() },
            )
        }
    }

    @Serializable
    private data class GetThemeBriefResponse(
        val brief: ThemeBriefDto? = null,
    )

    @Serializable
    private data class GetStockInsightRequest(val symbol: String)

    @Serializable
    private data class StockInsightMetricsDto(
        val price: JsonElement? = null,
        val changePercent: JsonElement? = null,
        val ma20: JsonElement? = null,
        val ma50: JsonElement? = null,
        val high20d: JsonElement? = null,
        val low20d: JsonElement? = null,
        val high60d: JsonElement? = null,
        val low60d: JsonElement? = null,
        val change5dPercent: JsonElement? = null,
        val change10dPercent: JsonElement? = null,
        val change30dPercent: JsonElement? = null,
        val changeHalfYearPercent: JsonElement? = null,
        val changeYtdPercent: JsonElement? = null,
        val upDownVolumeRatio: JsonElement? = null,
        val marketCap: JsonElement? = null,
        val peTtm: JsonElement? = null,
        val pb: JsonElement? = null,
        val dividendYieldPercent: JsonElement? = null,
        val turnoverRatePercent: JsonElement? = null,
        val volumeRatio: JsonElement? = null,
        val netInflow: JsonElement? = null,
        val largeNetInflow: JsonElement? = null,
    ) {
        fun toDomain(): StockInsightMetrics = StockInsightMetrics(
            price = VicuProtoJson.decodeProtoBigDecimal(price),
            changePercent = VicuProtoJson.decodeProtoBigDecimal(changePercent),
            ma20 = VicuProtoJson.decodeProtoBigDecimal(ma20),
            ma50 = VicuProtoJson.decodeProtoBigDecimal(ma50),
            high20d = VicuProtoJson.decodeProtoBigDecimal(high20d),
            low20d = VicuProtoJson.decodeProtoBigDecimal(low20d),
            high60d = VicuProtoJson.decodeProtoBigDecimal(high60d),
            low60d = VicuProtoJson.decodeProtoBigDecimal(low60d),
            change5dPercent = VicuProtoJson.decodeProtoBigDecimal(change5dPercent),
            change10dPercent = VicuProtoJson.decodeProtoBigDecimal(change10dPercent),
            change30dPercent = VicuProtoJson.decodeProtoBigDecimal(change30dPercent),
            changeHalfYearPercent = VicuProtoJson.decodeProtoBigDecimal(changeHalfYearPercent),
            changeYtdPercent = VicuProtoJson.decodeProtoBigDecimal(changeYtdPercent),
            upDownVolumeRatio = VicuProtoJson.decodeProtoBigDecimal(upDownVolumeRatio),
            marketCap = VicuProtoJson.decodeProtoBigDecimal(marketCap),
            peTtm = VicuProtoJson.decodeProtoBigDecimal(peTtm),
            pb = VicuProtoJson.decodeProtoBigDecimal(pb),
            dividendYieldPercent = VicuProtoJson.decodeProtoBigDecimal(dividendYieldPercent),
            turnoverRatePercent = VicuProtoJson.decodeProtoBigDecimal(turnoverRatePercent),
            volumeRatio = VicuProtoJson.decodeProtoBigDecimal(volumeRatio),
            netInflow = VicuProtoJson.decodeProtoBigDecimal(netInflow),
            largeNetInflow = VicuProtoJson.decodeProtoBigDecimal(largeNetInflow),
        )
    }

    @Serializable
    private data class StockInsightDto(
        val symbol: String? = null,
        val sessionDateIso: String? = null,
        val slot: String? = null,
        val headlineEn: String? = null,
        val headlineZh: String? = null,
        val driversEn: String? = null,
        val driversZh: String? = null,
        val valuationEn: String? = null,
        val valuationZh: String? = null,
        val levelsEn: String? = null,
        val levelsZh: String? = null,
        val metrics: StockInsightMetricsDto? = null,
        val sources: List<ThemeBriefSourceDto> = emptyList(),
        val generatedAt: String? = null,
    ) {
        fun toDomain(fallbackSymbol: String): CloudStockInsight? {
            val cleanEn = headlineEn?.trim().orEmpty()
            val cleanZh = headlineZh?.trim().orEmpty()
            if (cleanEn.isEmpty() && cleanZh.isEmpty()) return null
            val resolvedSymbol = symbol?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                ?: fallbackSymbol.trim().uppercase()
            return CloudStockInsight(
                symbol = resolvedSymbol,
                sessionDateIso = sessionDateIso?.trim()?.takeIf { it.isNotEmpty() },
                slot = ThemeBriefSlot.parse(slot),
                headlineEn = cleanEn,
                headlineZh = cleanZh,
                driversEn = driversEn?.trim().orEmpty(),
                driversZh = driversZh?.trim().orEmpty(),
                valuationEn = valuationEn?.trim().orEmpty(),
                valuationZh = valuationZh?.trim().orEmpty(),
                levelsEn = levelsEn?.trim().orEmpty(),
                levelsZh = levelsZh?.trim().orEmpty(),
                metrics = metrics?.toDomain() ?: StockInsightMetrics(),
                sources = sources.mapNotNull { it.toDomain() },
                generatedAtIso = generatedAt?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
    }

    @Serializable
    private data class GetStockInsightResponse(
        val state: String? = null,
        val insight: StockInsightDto? = null,
        val refreshing: Boolean? = null,
    ) {
        fun toDomain(fallbackSymbol: String): StockInsightFetch = when (state?.trim()) {
            "STOCK_INSIGHT_STATE_READY" -> {
                val decoded = insight?.toDomain(fallbackSymbol)
                if (decoded != null) {
                    StockInsightFetch.Ready(insight = decoded, refreshing = refreshing ?: false)
                } else {
                    StockInsightFetch.Unavailable
                }
            }
            "STOCK_INSIGHT_STATE_PENDING" -> StockInsightFetch.Pending
            else -> StockInsightFetch.Unavailable
        }
    }

    override suspend fun getMarketTemperature(historyDays: Int): CloudMarketTemperature {
        val response: GetMarketTemperatureResponse = serverClient.post(
            path = VicuApiPaths.MarketIntelligence.GET_MARKET_TEMPERATURE,
            body = GetMarketTemperatureRequest(historyDays = historyDays.coerceIn(1, 90)),
            auth = VicuSigningAuthMode.OPTIONAL_SESSION,
        )
        return (response.temperature ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun getMarketPulse(): CloudMarketPulse {
        val response: GetMarketPulseResponse = serverClient.post(
            path = VicuApiPaths.MarketIntelligence.GET_MARKET_PULSE,
            body = EmptyRequest(),
            auth = VicuSigningAuthMode.OPTIONAL_SESSION,
        )
        return (response.pulse ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun getThemeBrief(slug: String): CloudThemeBrief {
        val normalized = slug.trim().lowercase()
        val response: GetThemeBriefResponse = serverClient.post(
            path = VicuApiPaths.MarketIntelligence.GET_THEME_BRIEF,
            body = GetThemeBriefRequest(slug = normalized),
            auth = VicuSigningAuthMode.OPTIONAL_SESSION,
        )
        return (response.brief ?: throw ApiClientError.InvalidResponse).toDomain(normalized)
    }

    override suspend fun getStockInsight(symbol: String): StockInsightFetch {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return StockInsightFetch.Unavailable
        val response: GetStockInsightResponse = serverClient.post(
            path = VicuApiPaths.MarketIntelligence.GET_STOCK_INSIGHT,
            body = GetStockInsightRequest(symbol = normalized),
            auth = VicuSigningAuthMode.OPTIONAL_SESSION,
        )
        return response.toDomain(normalized)
    }

    private companion object {
        fun sanitizeHttpUrl(raw: String?): String? {
            val cleaned = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            if (uri.host.isNullOrBlank()) return null
            return uri.toString()
        }
    }
}
