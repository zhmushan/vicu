package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.AppFormatting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.math.BigDecimal
import javax.xml.parsers.DocumentBuilderFactory

class AndroidPhase1AppTest {

    @Test
    fun `android_strings xml keys are symmetric between default and zh-rCN`() {
        fun resolveFile(rel: String): File = listOf(
            File("src/main/res/$rel"),
            File("app/src/main/res/$rel"),
        ).first { it.isFile }

        fun readKeys(file: File): Set<String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.documentElement.getElementsByTagName("string")
            return buildSet {
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as Element
                    add(el.getAttribute("name"))
                }
            }
        }

        val enKeys = readKeys(resolveFile("values/android_strings.xml"))
        val zhKeys = readKeys(resolveFile("values-zh-rCN/android_strings.xml"))
        assertTrue(enKeys.isNotEmpty())
        assertEquals(enKeys, zhKeys)
    }

    @Test
    fun `demo portfolio fixture sums match exact BigDecimal account metrics`() {
        val acc = DemoPortfolioFixture.account
        assertEquals("$128,450.25", AppFormatting.money(acc.equityDecimal))
        assertEquals("+$1,842.60", AppFormatting.signedMoney(acc.dayChangeDecimal))
        assertEquals("+1.46%", AppFormatting.signedPercent(acc.dayChangePercentDecimal))

        val sumPositions = DemoPortfolioFixture.positions.fold(BigDecimal.ZERO) { sum, pos ->
            sum.add(pos.marketValueDecimal ?: BigDecimal.ZERO)
        }
        assertEquals(0, acc.longMarketValueDecimal!!.compareTo(sumPositions))
    }

    @Test
    fun `demo market and order fixtures populate valid Phase 2A datasets`() {
        assertTrue(DemoPortfolioFixture.recentOrders.isNotEmpty())
        assertTrue(DemoPortfolioFixture.accountActivities.isNotEmpty())
        assertEquals(8, DemoMarketFixture.themes.size)
        assertEquals((1..8).toList(), DemoMarketFixture.themes.mapNotNull { it.heat?.rank })
        assertEquals(3, DemoMarketFixture.indexQuotes.size)
        assertEquals(10, DemoMarketFixture.marketTemperature.validHistory.size)
        assertEquals(2, DemoMarketFixture.defaultWatchlists.size)
    }
}
