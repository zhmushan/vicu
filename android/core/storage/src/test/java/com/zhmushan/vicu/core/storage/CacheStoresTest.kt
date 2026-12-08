package com.zhmushan.vicu.core.storage

import com.zhmushan.vicu.core.model.AlpacaWatchlist
import com.zhmushan.vicu.core.model.AlpacaWatchlistAsset
import com.zhmushan.vicu.core.model.CloudMarketTemperature
import com.zhmushan.vicu.core.model.InvestmentTheme
import com.zhmushan.vicu.core.model.MarketOverview
import com.zhmushan.vicu.core.model.ThemeHeat
import com.zhmushan.vicu.core.storage.cache.InMemoryMarketCacheStore
import com.zhmushan.vicu.core.storage.cache.InMemoryWatchlistCacheStore
import com.zhmushan.vicu.core.storage.cache.VicuCacheDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CacheStoresTest {
    @Test
    fun `in-memory market cache stores snapshots and themes with heat`() = runTest {
        val store = InMemoryMarketCacheStore()
        val overview = MarketOverview(fetchedAtEpochMillis = 12345L, lastUpdatedLabel = "10:00 ET")
        val temperature = CloudMarketTemperature(score = BigDecimal("68.5"), asOfIso = "2026-04-02T14:00:00Z")
        store.saveMarketSnapshot("scope-1", overview = overview, temperature = temperature)

        val snap = store.loadMarketSnapshot("scope-1")
        assertNotNull(snap)
        assertEquals(0, BigDecimal("68.5").compareTo(snap!!.temperature!!.score))
        assertEquals(12345L, snap.overview!!.fetchedAtEpochMillis)

        val themes = listOf(
            InvestmentTheme(
                id = "ai",
                title = "AI Infrastructure",
                heat = ThemeHeat(rank = 1, score = BigDecimal("93.1"), sessionDateIso = "2026-04-02"),
            ),
            InvestmentTheme(
                id = "legacy",
                title = "Legacy Theme Without Heat",
                heat = null,
            ),
        )
        store.saveThemeCatalog("scope-1", themes, quotesVersion = 7L)
        val loadedCatalog = store.loadThemeCatalog("scope-1")
        assertNotNull(loadedCatalog)
        assertEquals(7L, loadedCatalog!!.quotesVersion)
        assertEquals(1, loadedCatalog.themes[0].heat?.rank)
        assertNull(loadedCatalog.themes[1].heat)
    }

    @Test
    fun `pre-heat legacy theme JSON decodes cleanly with null heat`() {
        val legacyJson = """[{"id":"ai","title":"AI","subtitle":"Chips","icon":"cpu","memberCount":12,"sampleTickers":["NVDA"]}]"""
        val decoded = DefaultStorageJson.decodeFromString<List<InvestmentTheme>>(legacyJson)
        assertEquals(1, decoded.size)
        assertNull(decoded[0].heat)
    }

    @Test
    fun `in-memory watchlist cache isolates remote vs local fallback entries`() = runTest {
        val store = InMemoryWatchlistCacheStore()
        val remote = listOf(
            AlpacaWatchlist(id = "w1", name = "Favorites", assets = listOf(AlpacaWatchlistAsset(symbol = "NVDA"))),
        )
        val fallback = listOf(
            AlpacaWatchlist(id = "local-1", name = "Local Favorites", assets = listOf(AlpacaWatchlistAsset(symbol = "AAPL"))),
        )
        store.saveWatchlists("scope-a", remote, isLocalFallback = false)
        store.saveWatchlists("scope-a", fallback, isLocalFallback = true)

        assertEquals(listOf("NVDA"), store.loadWatchlists("scope-a", isLocalFallback = false)!!.watchlists.first().symbols)
        assertEquals(listOf("AAPL"), store.loadWatchlists("scope-a", isLocalFallback = true)!!.watchlists.first().symbols)

        store.clearScope("scope-a")
        assertNull(store.loadWatchlists("scope-a", isLocalFallback = false))
        assertNull(store.loadWatchlists("scope-a", isLocalFallback = true))
    }

    @Test
    fun `room v1 to v2 migration declares expected schema versions`() {
        assertEquals(1, VicuCacheDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, VicuCacheDatabase.MIGRATION_1_2.endVersion)
        assertTrue(DefaultStorageJson.configuration.ignoreUnknownKeys)
    }
}
