package com.zhmushan.vicu.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal

enum class MarketSearchScope {
    ALL,
    SAVED,
    ETF,
    FRACTIONAL,
}

enum class CompanySearchScope(val protoValue: String) {
    ALL("all"),
    EQUITY("equity"),
    ETF("etf"),
}

@Serializable
data class SearchableAssetRecord(
    val symbol: String,
    val name: String = "",
    val exchange: String = "",
    val assetClass: String = "us_equity",
    val tradable: Boolean = true,
    val marginable: Boolean = false,
    val shortable: Boolean = false,
    val fractionable: Boolean = false,
    val easyToBorrow: Boolean = false,
    val attributes: List<String> = emptyList(),
) {
    val category: PositionAssetCategory
        get() = PositionAssetCategory.resolve(symbol = symbol, assetClass = assetClass)

    val isEtf: Boolean
        get() = category == PositionAssetCategory.ETF ||
            name.contains("ETF", ignoreCase = true) ||
            attributes.any { it.equals("etf", ignoreCase = true) }

    val isOtc: Boolean
        get() = exchange.uppercase() in setOf("OTC", "OTCBB", "PINK", "GREY")

    fun matchesScope(
        scope: MarketSearchScope,
        ownedSymbols: Set<String>,
        favoriteSymbols: Set<String>,
    ): Boolean {
        val sym = symbol.uppercase()
        return when (scope) {
            MarketSearchScope.ALL -> true
            MarketSearchScope.SAVED -> sym in ownedSymbols || sym in favoriteSymbols
            MarketSearchScope.ETF -> isEtf
            MarketSearchScope.FRACTIONAL -> fractionable
        }
    }
}

@Serializable
data class CompanySearchHit(
    val symbol: String,
    val name: String = "",
    val exchange: String = "",
    val sector: String = "",
    val industry: String = "",
    val isEtf: Boolean = false,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val lastPrice: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val changePercent: BigDecimal? = null,
    val logoUrl: String? = null,
    val relevanceScore: Int = 0,
    val matchedField: String? = null,
) {
    fun toSearchableRecord(): SearchableAssetRecord = SearchableAssetRecord(
        symbol = symbol,
        name = name,
        exchange = exchange,
        assetClass = if (isEtf) "etf" else "us_equity",
        tradable = true,
        fractionable = true,
    )
}

@Serializable
data class CompanyBrief(
    val symbol: String,
    val name: String = "",
    val exchange: String = "",
    val sector: String = "",
    val industry: String = "",
    val description: String = "",
    val website: String? = null,
    val country: String? = null,
    val isEtf: Boolean = false,
    val nameEn: String? = null,
    val nameZh: String? = null,
    val tagline: String? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val marketCap: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val peRatio: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val pbRatio: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val dividendYieldPercent: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val week52High: BigDecimal? = null,
    @Serializable(with = NullableBigDecimalSerializer::class)
    val week52Low: BigDecimal? = null,
    val employees: Long? = null,
    val headquarters: String? = null,
) {
    fun resolvedDisplayName(isChineseLocale: Boolean): String =
        if (isChineseLocale) {
            nameZh?.takeIf { it.isNotBlank() }
                ?: nameEn?.takeIf { it.isNotBlank() }
                ?: name
        } else {
            nameEn?.takeIf { it.isNotBlank() }
                ?: nameZh?.takeIf { it.isNotBlank() }
                ?: name
        }
}

/**
 * Local constant-time symbol & prefix/word search index mirroring iOS `MarketSearchEngine`.
 */
class MarketSearchIndex(records: List<SearchableAssetRecord>) {
    private val orderedRecords: List<IndexedEntry>
    private val byNormalizedSymbol: Map<String, IndexedEntry>
    private val firstCharBuckets: Map<Char, List<IndexedEntry>>

    private data class IndexedEntry(
        val record: SearchableAssetRecord,
        val symbolUpper: String,
        val symbolCompact: String,
        val nameUpper: String,
        val nameWords: List<String>,
        val exchangePenalty: Int,
        val stableOrder: Int,
    )

    init {
        val entries = ArrayList<IndexedEntry>(records.size)
        val symMap = HashMap<String, IndexedEntry>(records.size * 2)
        val buckets = HashMap<Char, MutableList<IndexedEntry>>(32)

        records.forEachIndexed { idx, record ->
            val symUpper = record.symbol.trim().uppercase()
            if (symUpper.isEmpty() || PositionAssetCategory.resolve(symUpper, record.assetClass) == PositionAssetCategory.OPTION) {
                return@forEachIndexed
            }
            val entry = IndexedEntry(
                record = record,
                symbolUpper = symUpper,
                symbolCompact = symUpper.replace(".", "").replace("-", ""),
                nameUpper = record.name.trim().uppercase(),
                nameWords = record.name.trim().uppercase().split(' ', '-', '/', '&', ',', '.').filter { it.isNotEmpty() },
                exchangePenalty = if (record.isOtc) 35 else 0,
                stableOrder = idx,
            )
            entries.add(entry)
            symMap[symUpper] = entry
            val bucketChars = HashSet<Char>(8)
            val first = symUpper.firstOrNull()
            if (first != null && first.code < 128) {
                bucketChars.add(first)
            }
            for (word in entry.nameWords) {
                val wf = word.firstOrNull()
                if (wf != null && wf.code < 128) {
                    bucketChars.add(wf)
                }
            }
            for (ch in bucketChars) {
                buckets.getOrPut(ch) { ArrayList() }.add(entry)
            }
        }
        orderedRecords = entries
        byNormalizedSymbol = symMap
        firstCharBuckets = buckets
    }

    val size: Int get() = orderedRecords.size

    fun containsSymbol(symbol: String): Boolean =
        byNormalizedSymbol.containsKey(normalizeSymbol(symbol))

    fun findExact(symbol: String): SearchableAssetRecord? =
        byNormalizedSymbol[normalizeSymbol(symbol)]?.record

    fun search(
        query: String,
        scope: MarketSearchScope = MarketSearchScope.ALL,
        ownedSymbols: Set<String> = emptySet(),
        favoriteSymbols: Set<String> = emptySet(),
        limit: Int = 60,
    ): List<SearchableAssetRecord> {
        val trimmed = query.trim().uppercase()
        val ownedNorm = ownedSymbols.mapTo(HashSet()) { it.uppercase() }
        val favNorm = favoriteSymbols.mapTo(HashSet()) { it.uppercase() }

        if (trimmed.isEmpty()) {
            return if (scope == MarketSearchScope.SAVED) {
                (ownedNorm + favNorm)
                    .mapNotNull { byNormalizedSymbol[it] }
                    .sortedWith(compareBy<IndexedEntry> { if (it.symbolUpper in ownedNorm) 0 else 1 }.thenBy { it.symbolUpper })
                    .take(limit)
                    .map { it.record }
            } else {
                orderedRecords
                    .asSequence()
                    .filter { it.record.matchesScope(scope, ownedNorm, favNorm) }
                    .take(limit)
                    .map { it.record }
                    .toList()
            }
        }

        // Fast path when searching Saved scope: operate directly on held U favorites instead of full catalog.
        val candidateSource: List<IndexedEntry> = when {
            scope == MarketSearchScope.SAVED -> {
                (ownedNorm + favNorm).mapNotNull { byNormalizedSymbol[it] }
            }
            trimmed.length == 1 -> {
                val c = trimmed[0]
                if (c.code < 128) {
                    firstCharBuckets[c].orEmpty()
                } else {
                    orderedRecords
                }
            }
            else -> orderedRecords
        }

        val queryCompact = trimmed.replace(".", "").replace("-", "")
        val isShortQuery = trimmed.length <= 2

        val scored = ArrayList<Pair<IndexedEntry, Int>>()
        for (entry in candidateSource) {
            if (!entry.record.matchesScope(scope, ownedNorm, favNorm)) continue

            val baseScore = scoreMatch(
                entry = entry,
                queryUpper = trimmed,
                queryCompact = queryCompact,
                isShortQuery = isShortQuery,
            ) ?: continue

            val boost = when {
                baseScore == 0 -> 0 // Exact symbol match always keeps rank 0.
                entry.symbolUpper in ownedNorm -> -40
                entry.symbolUpper in favNorm -> -22
                else -> 0
            }

            scored.add(entry to (baseScore + entry.exchangePenalty + boost))
        }

        scored.sortWith(
            Comparator { a, b ->
                val scoreCmp = a.second.compareTo(b.second)
                if (scoreCmp != 0) return@Comparator scoreCmp
                val lenCmp = a.first.symbolUpper.length.compareTo(b.first.symbolUpper.length)
                if (lenCmp != 0) return@Comparator lenCmp
                a.first.symbolUpper.compareTo(b.first.symbolUpper)
            },
        )

        return scored.take(limit).map { it.first.record }
    }

    private fun scoreMatch(
        entry: IndexedEntry,
        queryUpper: String,
        queryCompact: String,
        isShortQuery: Boolean,
    ): Int? {
        if (entry.symbolUpper == queryUpper || entry.symbolCompact == queryCompact) {
            return 0
        }
        if (entry.symbolUpper.startsWith(queryUpper) || entry.symbolCompact.startsWith(queryCompact)) {
            return 100 + entry.symbolUpper.length
        }
        if (!isShortQuery && (entry.symbolUpper.contains(queryUpper) || entry.symbolCompact.contains(queryCompact))) {
            return 220 + entry.symbolUpper.indexOf(queryUpper).coerceAtLeast(0)
        }
        if (entry.nameUpper.startsWith(queryUpper)) {
            return 300
        }
        if (entry.nameWords.any { it.startsWith(queryUpper) }) {
            return 360
        }
        if (!isShortQuery && entry.nameUpper.contains(queryUpper)) {
            return 450
        }
        return null
    }

    companion object {
        private val tickerRegex = Regex("""^[A-Z][A-Z0-9.-]{0,9}$""")

        fun normalizeSymbol(raw: String): String = raw.trim().uppercase()

        fun looksLikeTicker(query: String): Boolean {
            val upper = query.trim().uppercase()
            if (upper.isEmpty() || upper.contains(' ')) return false
            return tickerRegex.matches(upper)
        }
    }
}

object MarketSearchThemeMatcher {
    fun matchThemes(
        query: String,
        themes: List<InvestmentTheme>,
        limit: Int = 3,
    ): List<InvestmentTheme> {
        val q = query.trim().lowercase()
        if (q.isEmpty() || themes.isEmpty()) return emptyList()

        val ranked = themes.mapNotNull { theme ->
            val title = theme.title.lowercase()
            val subtitle = theme.subtitle.lowercase()
            val tickerMatch = theme.sampleTickers.any { it.lowercase() == q || it.lowercase().startsWith(q) }
            val score = when {
                title == q -> 0
                title.startsWith(q) -> 10
                theme.sampleTickers.any { it.lowercase() == q } -> 15
                title.contains(q) -> 25
                tickerMatch -> 35
                subtitle.contains(q) -> 45
                else -> return@mapNotNull null
            }
            theme to score
        }.sortedWith(compareBy<Pair<InvestmentTheme, Int>> { it.second }.thenBy { it.first.heat?.rank ?: Int.MAX_VALUE })

        return ranked.take(limit).map { it.first }
    }
}

object WatchlistSymbolParser {
    private val splitRegex = Regex("""[,;\s]+""")
    private val validSymbolRegex = Regex("""^[A-Z0-9][A-Z0-9.-]{0,14}$""")

    fun parse(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(splitRegex)
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() && validSymbolRegex.matches(it) }
            .distinct()
    }
}

enum class WatchlistSortOrder {
    CUSTOM,
    SYMBOL_ASC,
    CHANGE_DESC,
    CHANGE_ASC,
}

enum class WatchlistChangeDisplay {
    PERCENT,
    AMOUNT,
    ;

    fun toggled(): WatchlistChangeDisplay = if (this == PERCENT) AMOUNT else PERCENT
}
