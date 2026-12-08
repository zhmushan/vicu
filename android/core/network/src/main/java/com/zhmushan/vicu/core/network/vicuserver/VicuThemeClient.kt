package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.InvestmentThemeDetail
import com.zhmushan.vicu.core.model.ThemeDetailFrame
import com.zhmushan.vicu.core.model.ThemeHeat
import com.zhmushan.vicu.core.model.ThemeMember
import com.zhmushan.vicu.core.model.ThemeMemberQuote
import com.zhmushan.vicu.core.model.ThemeQuoteSummary
import com.zhmushan.vicu.core.model.ThemeQuotesFrame
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.math.BigDecimal

@Serializable
data class ThemeHeatDto(
    val rank: JsonElement? = null,
    val score: JsonElement? = null,
    val sessionDate: String? = null,
    @SerialName("session_date") val sessionDateSnake: String? = null,
    val sessionDateIso: String? = null,
    val change5dPercent: JsonElement? = null,
    @SerialName("change_5d_percent") val change5dPercentSnake: JsonElement? = null,
    val change20dPercent: JsonElement? = null,
    @SerialName("change_20d_percent") val change20dPercentSnake: JsonElement? = null,
) {
    fun toDomain(): ThemeHeat? {
        val resolvedRank = VicuProtoJson.decodeProtoInt(rank) ?: return null
        if (resolvedRank <= 0) return null
        val resolvedScore = VicuProtoJson.decodeProtoBigDecimal(score) ?: BigDecimal.ZERO
        val resolved5d = VicuProtoJson.decodeProtoBigDecimal(change5dPercent ?: change5dPercentSnake)
            ?: BigDecimal.ZERO
        val resolved20d = VicuProtoJson.decodeProtoBigDecimal(change20dPercent ?: change20dPercentSnake)
            ?: BigDecimal.ZERO
        val dateStr = (sessionDateIso ?: sessionDate ?: sessionDateSnake)?.trim()?.takeIf { it.isNotEmpty() }
        return ThemeHeat(
            rank = resolvedRank,
            score = resolvedScore,
            sessionDateIso = dateStr,
            change5dPercent = resolved5d,
            change20dPercent = resolved20d,
        )
    }
}

@Serializable
data class ThemeQuoteSummaryDto(
    val changePercent: JsonElement? = null,
    @SerialName("change_percent") val changePercentSnake: JsonElement? = null,
    val advancers: JsonElement? = null,
    val decliners: JsonElement? = null,
    val flat: JsonElement? = null,
    val total: JsonElement? = null,
    val quotedCount: JsonElement? = null,
    @SerialName("quoted_count") val quotedCountSnake: JsonElement? = null,
    val session: String? = null,
    val asOf: String? = null,
    val asOfIso: String? = null,
    @SerialName("as_of") val asOfSnake: String? = null,
    val sessionDate: String? = null,
    @SerialName("session_date") val sessionDateSnake: String? = null,
    val sessionDateIso: String? = null,
) {
    fun toDomain(): ThemeQuoteSummary? {
        val chg = VicuProtoJson.decodeProtoBigDecimal(changePercent ?: changePercentSnake) ?: return null
        val adv = VicuProtoJson.decodeProtoInt(advancers) ?: 0
        val dec = VicuProtoJson.decodeProtoInt(decliners) ?: 0
        val fl = VicuProtoJson.decodeProtoInt(flat) ?: 0
        val tot = VicuProtoJson.decodeProtoInt(total) ?: (adv + dec + fl)
        val quoted = VicuProtoJson.decodeProtoInt(quotedCount ?: quotedCountSnake) ?: tot
        return ThemeQuoteSummary(
            changePercent = chg,
            advancers = adv,
            decliners = dec,
            flat = fl,
            total = tot,
            quotedCount = quoted,
            session = VicuStockQuoteDto.parseSession(session),
            asOfIso = asOfIso ?: asOf ?: asOfSnake,
            sessionDateIso = (sessionDateIso ?: sessionDate ?: sessionDateSnake)?.trim()?.takeIf { it.isNotEmpty() },
        )
    }
}

@Serializable
data class ThemeMemberQuoteDto(
    val symbol: String = "",
    val lastPrice: JsonElement? = null,
    @SerialName("last_price") val lastPriceSnake: JsonElement? = null,
    @SerialName("lastDone") val lastDone: JsonElement? = null,
    @SerialName("last_done") val lastDoneSnake: JsonElement? = null,
    val prevClose: JsonElement? = null,
    @SerialName("prev_close") val prevCloseSnake: JsonElement? = null,
    val change: JsonElement? = null,
    val changePercent: JsonElement? = null,
    @SerialName("change_percent") val changePercentSnake: JsonElement? = null,
    val session: String? = null,
    val asOf: String? = null,
    @SerialName("as_of") val asOfSnake: String? = null,
    val isFallbackSession: Boolean? = null,
    @SerialName("is_fallback_session") val isFallbackSessionSnake: Boolean? = null,
) {
    fun toDomain(fallbackSymbol: String = ""): ThemeMemberQuote = ThemeMemberQuote(
        symbol = symbol.ifBlank { fallbackSymbol }.trim().uppercase(),
        lastPrice = VicuProtoJson.decodeProtoBigDecimal(lastPrice ?: lastPriceSnake ?: lastDone ?: lastDoneSnake),
        prevClose = VicuProtoJson.decodeProtoBigDecimal(prevClose ?: prevCloseSnake),
        change = VicuProtoJson.decodeProtoBigDecimal(change),
        changePercent = VicuProtoJson.decodeProtoBigDecimal(changePercent ?: changePercentSnake),
        session = VicuStockQuoteDto.parseSession(session),
        asOfIso = asOf ?: asOfSnake,
        isFallbackSession = isFallbackSession ?: isFallbackSessionSnake ?: false,
    )
}

interface VicuThemeService {
    suspend fun listThemes(): Pair<List<InvestmentTheme>, Long>
    suspend fun getTheme(slug: String): Pair<InvestmentThemeDetail, Long>
}

class VicuThemeClient(
    private val serverClient: VicuServerClient,
) : VicuThemeService {

    @Serializable
    private class EmptyRequest

    @Serializable
    private data class InvestmentThemeDto(
        val id: String = "",
        val slug: String = "",
        val title: String = "",
        val subtitle: String = "",
        val icon: String = "",
        val memberCount: JsonElement? = null,
        val sampleTickers: List<String> = emptyList(),
        val quote: ThemeQuoteSummaryDto? = null,
        val heat: ThemeHeatDto? = null,
    ) {
        fun toDomain(): InvestmentTheme {
            val resolvedId = slug.ifBlank { id }.trim()
            return InvestmentTheme(
                id = resolvedId,
                title = title.trim(),
                subtitle = subtitle.trim(),
                icon = icon.trim(),
                memberCount = VicuProtoJson.decodeProtoInt(memberCount) ?: sampleTickers.size,
                sampleTickers = sampleTickers.map { it.trim().uppercase() }.filter { it.isNotEmpty() },
                quote = quote?.toDomain(),
                heat = heat?.toDomain(),
            )
        }
    }

    @Serializable
    private data class ListThemesResponse(
        val themes: List<InvestmentThemeDto> = emptyList(),
        val quotesVersion: JsonElement? = null,
    )

    @Serializable
    private data class GetThemeRequest(val slug: String)

    @Serializable
    private data class ThemeMemberDto(
        val symbol: String = "",
        val name: String = "",
        val sector: String = "",
        val exchange: String = "",
        val role: String = "",
        val quote: ThemeMemberQuoteDto? = null,
    ) {
        fun toDomain(): ThemeMember = ThemeMember(
            symbol = symbol.trim().uppercase(),
            name = name.trim(),
            sector = sector.trim(),
            exchange = exchange.trim(),
            role = role.trim(),
            quote = quote?.toDomain(symbol),
        )
    }

    @Serializable
    private data class InvestmentThemeDetailDto(
        val theme: InvestmentThemeDto? = null,
        val thesis: String = "",
        val catalysts: List<String> = emptyList(),
        val methodology: String = "",
        val members: List<ThemeMemberDto> = emptyList(),
    )

    @Serializable
    private data class GetThemeResponse(
        val theme: InvestmentThemeDetailDto? = null,
        val detail: InvestmentThemeDetailDto? = null,
        val quotesVersion: JsonElement? = null,
    )

    @Serializable
    private data class WsThemeQuotesPayloadDto(
        val version: JsonElement? = null,
        @SerialName("quotes_version") val quotesVersionSnake: JsonElement? = null,
        val session: String? = null,
        val quotes: Map<String, ThemeQuoteSummaryDto?> = emptyMap(),
    )

    @Serializable
    private data class WsThemeDetailPayloadDto(
        val slug: String = "",
        val version: JsonElement? = null,
        @SerialName("quotes_version") val quotesVersionSnake: JsonElement? = null,
        val summary: ThemeQuoteSummaryDto? = null,
        val quote: ThemeQuoteSummaryDto? = null,
        val members: Map<String, ThemeMemberQuoteDto> = emptyMap(),
    )

    override suspend fun listThemes(): Pair<List<InvestmentTheme>, Long> {
        val response: ListThemesResponse = serverClient.post(
            path = VicuApiPaths.Themes.LIST_THEMES,
            body = EmptyRequest(),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        val themes = response.themes.map { it.toDomain() }.filter { it.id.isNotEmpty() }
        val version = VicuProtoJson.decodeProtoLong(response.quotesVersion) ?: 0L
        return themes to version
    }

    override suspend fun getTheme(slug: String): Pair<InvestmentThemeDetail, Long> {
        val cleanSlug = slug.trim()
        val response: GetThemeResponse = serverClient.post(
            path = VicuApiPaths.Themes.GET_THEME,
            body = GetThemeRequest(cleanSlug),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        val payload = response.detail ?: response.theme ?: throw ApiClientError.InvalidResponse
        val theme = payload.theme?.toDomain() ?: throw ApiClientError.InvalidResponse
        val domain = InvestmentThemeDetail(
            theme = theme,
            thesis = payload.thesis.trim(),
            catalysts = payload.catalysts.filter { it.isNotBlank() },
            methodology = payload.methodology.trim(),
            members = payload.members.map { it.toDomain() }.filter { it.symbol.isNotEmpty() },
        )
        val version = VicuProtoJson.decodeProtoLong(response.quotesVersion) ?: 0L
        return domain to version
    }

    companion object {
        fun parseThemeQuotesFrame(data: JsonObject): ThemeQuotesFrame? {
            val payload = runCatching {
                VicuProtoJson.json.decodeFromJsonElement(WsThemeQuotesPayloadDto.serializer(), data)
            }.getOrNull() ?: return null
            val version = VicuProtoJson.decodeProtoLong(payload.version ?: payload.quotesVersionSnake) ?: return null
            val parsedQuotes = payload.quotes.entries.associate { (slug, dto) ->
                slug.trim() to dto?.toDomain()
            }
            return ThemeQuotesFrame(
                version = version,
                session = VicuStockQuoteDto.parseSession(payload.session),
                quotesBySlug = parsedQuotes,
            )
        }

        fun parseThemeDetailFrame(topicSlug: String, data: JsonObject): ThemeDetailFrame? {
            val payload = runCatching {
                VicuProtoJson.json.decodeFromJsonElement(WsThemeDetailPayloadDto.serializer(), data)
            }.getOrNull() ?: return null
            val version = VicuProtoJson.decodeProtoLong(payload.version ?: payload.quotesVersionSnake) ?: return null
            val resolvedSlug = payload.slug.ifBlank { topicSlug }.trim()
            if (resolvedSlug.isEmpty()) return null
            val memberQuotes = payload.members.entries.associate { (sym, dto) ->
                val clean = sym.trim().uppercase()
                clean to dto.toDomain(clean)
            }
            val summary = (payload.summary ?: payload.quote)?.toDomain()
            return ThemeDetailFrame(
                slug = resolvedSlug,
                version = version,
                summary = summary,
                membersBySymbol = memberQuotes,
            )
        }
    }
}
