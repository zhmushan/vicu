package com.zhmushan.vicu.core.network.vicuserver

import com.zhmushan.vicu.core.model.CompanyBrief
import com.zhmushan.vicu.core.model.CompanySearchHit
import com.zhmushan.vicu.core.model.CompanySearchScope
import com.zhmushan.vicu.core.network.signing.VicuSigningAuthMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

interface VicuCompanyService {
    suspend fun searchCompanies(
        query: String,
        scope: CompanySearchScope = CompanySearchScope.ALL,
        limit: Int = 25,
    ): List<CompanySearchHit>

    suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief>
}

class VicuCompanyClient(
    private val serverClient: VicuServerClient,
) : VicuCompanyService {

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
        val lastPrice: JsonElement? = null,
        val changePercent: JsonElement? = null,
        val logoUrl: String? = null,
        val relevanceScore: Int = 0,
        val matchedField: String? = null,
    ) {
        fun toDomain(): CompanySearchHit = CompanySearchHit(
            symbol = symbol.trim().uppercase(),
            name = name.trim(),
            exchange = exchange.trim(),
            sector = sector.trim(),
            industry = industry.trim(),
            isEtf = isEtf,
            lastPrice = VicuProtoJson.decodeProtoBigDecimal(lastPrice),
            changePercent = VicuProtoJson.decodeProtoBigDecimal(changePercent),
            logoUrl = logoUrl?.takeIf { it.isNotBlank() },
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
    )

    @Serializable
    private data class CompanyBriefDto(
        val symbol: String = "",
        val name: String = "",
        val exchange: String = "",
        val sector: String = "",
        val industry: String = "",
        val description: String = "",
        val website: String? = null,
        val country: String? = null,
        val isEtf: Boolean = false,
    ) {
        fun toDomain(): CompanyBrief = CompanyBrief(
            symbol = symbol.trim().uppercase(),
            name = name.trim(),
            exchange = exchange.trim(),
            sector = sector.trim(),
            industry = industry.trim(),
            description = description.trim(),
            website = website?.takeIf { it.isNotBlank() },
            country = country?.takeIf { it.isNotBlank() },
            isEtf = isEtf,
        )
    }

    @Serializable
    private data class BatchGetCompanyBriefsResponse(
        val briefs: Map<String, CompanyBriefDto> = emptyMap(),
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

    override suspend fun batchGetCompanyBriefs(symbols: List<String>): Map<String, CompanyBrief> {
        val sanitized = symbols
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (sanitized.isEmpty()) return emptyMap()

        val merged = linkedMapOf<String, CompanyBrief>()
        for (chunk in sanitized.chunked(BATCH_CHUNK_SIZE)) {
            val response: BatchGetCompanyBriefsResponse = serverClient.post(
                path = VicuApiPaths.Companies.BATCH_GET_COMPANY_BRIEFS,
                body = BatchGetCompanyBriefsRequest(chunk),
                auth = VicuSigningAuthMode.REQUIRED_APP_SESSION,
            )
            response.briefs.forEach { (sym, dto) ->
                val brief = dto.toDomain().let {
                    if (it.symbol.isEmpty()) it.copy(symbol = sym.trim().uppercase()) else it
                }
                if (brief.symbol.isNotEmpty()) merged[brief.symbol] = brief
            }
            response.items.forEach { dto ->
                val brief = dto.toDomain()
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
