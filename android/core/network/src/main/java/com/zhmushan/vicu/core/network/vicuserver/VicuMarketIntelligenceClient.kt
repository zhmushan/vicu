package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.CloudMarketPulse
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.CloudThemeBrief
import com.zhmushan.vicu.core.model.MarketTemperatureComponent
import com.zhmushan.vicu.core.model.MarketTemperatureKind
import com.zhmushan.vicu.core.model.MarketTemperatureLevel
import com.zhmushan.vicu.core.model.MarketTemperaturePoint
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.math.BigDecimal

interface VicuMarketIntelligenceService {
    suspend fun getMarketTemperature(historyDays: Int = 14): CloudMarketTemperature
    suspend fun getMarketPulse(): CloudMarketPulse
    suspend fun getThemeBrief(slug: String): CloudThemeBrief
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
    private data class MarketPulseDto(
        val headline: String = "",
        val summary: String = "",
        val sessionLabel: String = "",
        val asOf: String? = null,
        val asOfIso: String? = null,
        val keyTakeaways: List<String> = emptyList(),
        val providerName: String? = null,
        val stale: Boolean = false,
    ) {
        fun toDomain(): CloudMarketPulse = CloudMarketPulse(
            headline = headline.trim(),
            summary = summary.trim(),
            sessionLabel = sessionLabel.trim(),
            asOfIso = asOfIso ?: asOf.orEmpty(),
            keyTakeaways = keyTakeaways.filter { it.isNotBlank() },
            providerName = providerName?.takeIf { it.isNotBlank() },
            stale = stale,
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
    ) {
        fun toDomain(fallbackSlug: String): CloudThemeBrief = CloudThemeBrief(
            slug = slug.ifBlank { fallbackSlug },
            headline = headline.trim(),
            summary = summary.trim(),
            catalysts = catalysts.filter { it.isNotBlank() },
            risks = risks.filter { it.isNotBlank() },
            asOfIso = asOfIso ?: asOf.orEmpty(),
            stale = stale,
        )
    }

    @Serializable
    private data class GetThemeBriefResponse(
        val brief: ThemeBriefDto? = null,
    )

    override suspend fun getMarketTemperature(historyDays: Int): CloudMarketTemperature {
        val response: GetMarketTemperatureResponse = serverClient.post(
            path = VicuApiPaths.MarketIntelligence.GET_MARKET_TEMPERATURE,
            body = GetMarketTemperatureRequest(historyDays = historyDays.coerceIn(1, 90)),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        return (response.temperature ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun getMarketPulse(): CloudMarketPulse {
        val response: GetMarketPulseResponse = serverClient.post(
            path = VicuApiPaths.MarketIntelligence.GET_MARKET_PULSE,
            body = EmptyRequest(),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        return (response.pulse ?: throw ApiClientError.InvalidResponse).toDomain()
    }

    override suspend fun getThemeBrief(slug: String): CloudThemeBrief {
        val response: GetThemeBriefResponse = serverClient.post(
            path = VicuApiPaths.MarketIntelligence.GET_THEME_BRIEF,
            body = GetThemeBriefRequest(slug = slug.trim()),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        return (response.brief ?: throw ApiClientError.InvalidResponse).toDomain(slug)
    }
}
