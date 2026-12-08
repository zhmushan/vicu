package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.CompanySearchHit
import com.zhmushan.vicu.core.model.CompanySearchScope
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

interface VicuCompanyService {
    suspend fun searchCompanies(
        query: String,
        scope: CompanySearchScope = CompanySearchScope.ALL,
        limit: Int = 25,
    ): List<CompanySearchHit>

    suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief>

    suspend fun getCompanyBrief(symbol: String, locale: String = "en-US"): CompanyBrief? {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return null
        return batchGetCompanyBriefs(listOf(normalized))[normalized]
    }
}

class VicuCompanyClient(
    private val serverClient: VicuServerClient,
) : VicuCompanyService {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Serializable
    private data class SearchCompaniesRequest(
        val query: String,
        val scope: String,
        val limit: Int,
    )

    @Serializable
    private data class CompanySearchHitDto(
        val symbol: String = "",
        val name: String = "",
        val exchange: String = "",
        val sector: String = "",
        val industry: String = "",
        val isEtf: Boolean = false,
        @SerialName("is_etf") val isEtfSnake: Boolean = false,
        val lastPrice: JsonElement? = null,
        @SerialName("last_price") val lastPriceSnake: JsonElement? = null,
        val changePercent: JsonElement? = null,
        @SerialName("change_percent") val changePercentSnake: JsonElement? = null,
        val logoUrl: String? = null,
        @SerialName("logo_url") val logoUrlSnake: String? = null,
        val relevanceScore: Int = 0,
        val matchedField: String? = null,
    ) {
        fun toDomain(): CompanySearchHit = CompanySearchHit(
            symbol = symbol.trim().uppercase(),
            name = name.trim(),
            exchange = exchange.trim(),
            sector = sector.trim(),
            industry = industry.trim(),
            isEtf = isEtf || isEtfSnake,
            lastPrice = VicuProtoJson.decodeProtoBigDecimal(lastPrice ?: lastPriceSnake),
            changePercent = VicuProtoJson.decodeProtoBigDecimal(changePercent ?: changePercentSnake),
            logoUrl = (logoUrl ?: logoUrlSnake)?.takeIf { it.isNotBlank() },
            relevanceScore = relevanceScore,
            matchedField = matchedField?.takeIf { it.isNotBlank() },
        )
    }

    @Serializable
    private data class SearchCompaniesResponse(
        val hits: List<CompanySearchHitDto> = emptyList(),
        val results: List<CompanySearchHitDto> = emptyList(),
    )

    @Serializable
    private data class BatchGetCompanyBriefsRequest(
        val symbols: List<String>,
        val locale: String? = null,
    )

    @Serializable
    private data class CompanyBriefDto(
        val symbol: String = "",
        val name: String = "",
        @SerialName("nameEn") val nameEn: String? = null,
        @SerialName("name_en") val nameEnSnake: String? = null,
        @SerialName("nameZh") val nameZh: String? = null,
        @SerialName("name_zh") val nameZhSnake: String? = null,
        val exchange: String = "",
        val sector: String = "",
        val industry: String = "",
        val description: String = "",
        @SerialName("descriptionZh") val descriptionZh: String? = null,
        @SerialName("description_zh") val descriptionZhSnake: String? = null,
        val tagline: String? = null,
        val website: String? = null,
        val country: String? = null,
        val isEtf: Boolean = false,
        @SerialName("is_etf") val isEtfSnake: Boolean = false,
        val marketCap: JsonElement? = null,
        @SerialName("market_cap") val marketCapSnake: JsonElement? = null,
        val peRatio: JsonElement? = null,
        @SerialName("pe_ratio") val peRatioSnake: JsonElement? = null,
        val pbRatio: JsonElement? = null,
        @SerialName("pb_ratio") val pbRatioSnake: JsonElement? = null,
        val dividendYield: JsonElement? = null,
        @SerialName("dividend_yield") val dividendYieldSnake: JsonElement? = null,
        val dividendYieldPercent: JsonElement? = null,
        @SerialName("dividend_yield_percent") val dividendYieldPercentSnake: JsonElement? = null,
        val week52High: JsonElement? = null,
        @SerialName("week_52_high") val week52HighSnake: JsonElement? = null,
        val week52Low: JsonElement? = null,
        @SerialName("week_52_low") val week52LowSnake: JsonElement? = null,
        val employees: JsonElement? = null,
        val headquarters: String? = null,
    ) {
        fun toDomain(isChineseLocale: Boolean = false): CompanyBrief {
            val resolvedNameEn = (nameEn ?: nameEnSnake)?.takeIf { it.isNotBlank() }
            val resolvedNameZh = (nameZh ?: nameZhSnake)?.takeIf { it.isNotBlank() }
            val resolvedDesc = if (isChineseLocale) {
                (descriptionZh ?: descriptionZhSnake)?.takeIf { it.isNotBlank() } ?: description
            } else {
                description.ifBlank { (descriptionZh ?: descriptionZhSnake).orEmpty() }
            }
            val parsedEmployees = (employees as? JsonPrimitive)?.let { prim ->
                prim.longOrNull ?: prim.doubleOrNull?.toLong()
            }
            return CompanyBrief(
                symbol = symbol.trim().uppercase(),
                name = name.trim().ifEmpty { resolvedNameEn ?: resolvedNameZh.orEmpty() },
                exchange = exchange.trim(),
                sector = sector.trim(),
                industry = industry.trim(),
                description = resolvedDesc.trim(),
                website = website?.takeIf { it.isNotBlank() },
                country = country?.takeIf { it.isNotBlank() },
                isEtf = isEtf || isEtfSnake,
                nameEn = resolvedNameEn,
                nameZh = resolvedNameZh,
                tagline = tagline?.takeIf { it.isNotBlank() },
                marketCap = VicuProtoJson.decodeProtoBigDecimal(marketCap ?: marketCapSnake),
                peRatio = VicuProtoJson.decodeProtoBigDecimal(peRatio ?: peRatioSnake),
                pbRatio = VicuProtoJson.decodeProtoBigDecimal(pbRatio ?: pbRatioSnake),
                dividendYieldPercent = VicuProtoJson.decodeProtoBigDecimal(
                    dividendYieldPercent ?: dividendYieldPercentSnake ?: dividendYield ?: dividendYieldSnake,
                ),
                week52High = VicuProtoJson.decodeProtoBigDecimal(week52High ?: week52HighSnake),
                week52Low = VicuProtoJson.decodeProtoBigDecimal(week52Low ?: week52LowSnake),
                employees = parsedEmployees,
                headquarters = headquarters?.takeIf { it.isNotBlank() },
            )
        }
    }

    @Serializable
    private data class BatchGetCompanyBriefsResponse(
        val briefs: JsonElement? = null,
        val items: List<CompanyBriefDto> = emptyList(),
    )

    override suspend fun searchCompanies(
        query: String,
        scope: CompanySearchScope,
        limit: Int,
    ): List<CompanySearchHit> {
        val cleaned = query.trim().take(MAX_QUERY_LENGTH)
        if (cleaned.isEmpty()) return emptyList()

        val response: SearchCompaniesResponse = serverClient.post(
            path = VicuApiPaths.Companies.SEARCH_COMPANIES,
            body = SearchCompaniesRequest(
                query = cleaned,
                scope = scope.protoValue,
                limit = limit.coerceIn(1, 50),
            ),
            auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
        )
        val rawHits = response.hits.ifEmpty { response.results }
        return rawHits.map { it.toDomain() }.filter { it.symbol.isNotEmpty() }
    }

    override suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief> =
        batchGetCompanyBriefsWithLocale(symbols = symbols, locale = null)

    override suspend fun getCompanyBrief(symbol: String, locale: String): CompanyBrief? {
        val normalized = symbol.trim().uppercase()
        if (normalized.isEmpty()) return null
        return batchGetCompanyBriefsWithLocale(listOf(normalized), locale)[normalized]
    }

    private suspend fun batchGetCompanyBriefsWithLocale(
        symbols: List<String>,
        locale: String?,
    ): Map<String, CompanyBrief> {
        val sanitized = symbols
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (sanitized.isEmpty()) return emptyMap()

        val isChinese = locale?.startsWith("zh", ignoreCase = true) == true
        val merged = linkedMapOf<String, CompanyBrief>()
        for (chunk in sanitized.chunked(BATCH_CHUNK_SIZE)) {
            val response: BatchGetCompanyBriefsResponse = serverClient.post(
                path = VicuApiPaths.Companies.BATCH_GET_COMPANY_BRIEFS,
                body = BatchGetCompanyBriefsRequest(symbols = chunk, locale = locale),
                auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
            )

            // Upstream proto3 JSON serializes repeated fields as JSON array; support both Array & Map
            when (val briefsEl = response.briefs) {
                is JsonArray -> {
                    briefsEl.forEach { el ->
                        val dto = runCatching { json.decodeFromJsonElement<CompanyBriefDto>(el) }.getOrNull()
                            ?: return@forEach
                        val brief = dto.toDomain(isChinese)
                        if (brief.symbol.isNotEmpty()) merged[brief.symbol] = brief
                    }
                }
                is JsonObject -> {
                    briefsEl.entries.forEach { (sym, el) ->
                        val dto = runCatching { json.decodeFromJsonElement<CompanyBriefDto>(el) }.getOrNull()
                            ?: return@forEach
                        val brief = dto.toDomain(isChinese).let {
                            if (it.symbol.isEmpty()) it.copy(symbol = sym.trim().uppercase()) else it
                        }
                        if (brief.symbol.isNotEmpty()) merged[brief.symbol] = brief
                    }
                }
                else -> Unit
            }

            response.items.forEach { dto ->
                val brief = dto.toDomain(isChinese)
                if (brief.symbol.isNotEmpty()) merged[brief.symbol] = brief
            }
        }
        return merged
    }

    companion object {
        const val MAX_QUERY_LENGTH: Int = 64
        const val BATCH_CHUNK_SIZE: Int = 100
    }
}
