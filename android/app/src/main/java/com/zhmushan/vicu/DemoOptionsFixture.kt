package com.zhmushan.vicu

import com.zhmushan.vicu.core.model.AlpacaMarketBar
import com.zhmushan.vicu.core.model.AlpacaOptionChainPage
import com.zhmushan.vicu.core.model.AlpacaOptionContractType
import com.zhmushan.vicu.core.model.AlpacaOptionGreeks
import com.zhmushan.vicu.core.model.AlpacaOptionQuote
import com.zhmushan.vicu.core.model.AlpacaOptionSnapshot
import com.zhmushan.vicu.core.model.AlpacaOptionTrade
import com.zhmushan.vicu.core.model.AssetChartRange
import com.zhmushan.vicu.core.model.OptionContractDescriptor
import com.zhmushan.vicu.core.model.OptionExpiration
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.exp
import kotlin.math.max

/**
 * Deterministic Demo options generator providing realistic multi-expiration Call & Put chains,
 * OCC contracts, indicative quotes, Greeks, bars, and delayed trades without network calls.
 */
object DemoOptionsFixture {

    private val NY_ZONE: ZoneId = ZoneId.of("America/New_York")

    private val UNDERLYING_SPOT_FALLBACKS: Map<String, BigDecimal> = mapOf(
        "NVDA" to BigDecimal("142.50"),
        "AAPL" to BigDecimal("243.00"),
        "TSLA" to BigDecimal("258.40"),
        "SPY" to BigDecimal("579.80"),
        "QQQ" to BigDecimal("496.20"),
        "MSFT" to BigDecimal("428.60"),
        "AMZN" to BigDecimal("212.10"),
        "META" to BigDecimal("591.30"),
        "GOOGL" to BigDecimal("184.70"),
        "AMD" to BigDecimal("146.90"),
        "PLTR" to BigDecimal("82.40"),
    )

    fun expirationsFor(symbol: String, today: LocalDate = LocalDate.now(NY_ZONE)): List<OptionExpiration> {
        val nextFriday = today.with(TemporalAdjusters.next(DayOfWeek.FRIDAY))
        val dates = listOf(
            nextFriday,
            nextFriday.plusWeeks(1),
            nextFriday.plusWeeks(2),
            thirdFridayOfMonth(today.plusMonths(1)),
            thirdFridayOfMonth(today.plusMonths(3)),
            thirdFridayOfMonth(today.plusMonths(9)),
        )
        return dates
            .map { OptionExpiration(it.year, it.monthValue, it.dayOfMonth) }
            .distinct()
            .sorted()
    }

    fun chainFor(
        symbol: String,
        spotPrice: BigDecimal? = null,
        type: AlpacaOptionContractType? = null,
        expirationDate: String? = null,
        today: LocalDate = LocalDate.now(NY_ZONE),
    ): AlpacaOptionChainPage {
        val cleanSymbol = symbol.trim().uppercase().ifEmpty { "NVDA" }
        val spot = spotPrice?.takeIf { it > BigDecimal.ZERO }
            ?: UNDERLYING_SPOT_FALLBACKS[cleanSymbol]
            ?: BigDecimal("150.00")

        val allExpiries = expirationsFor(cleanSymbol, today)
        val targetExpiries = if (!expirationDate.isNullOrBlank()) {
            allExpiries.filter { it.id == expirationDate }
                .ifEmpty { listOfNotNull(OptionExpiration.parseIso(expirationDate)) }
        } else {
            allExpiries.take(4)
        }

        val strikes = strikesAround(spot)
        val types = when (type) {
            null -> listOf(AlpacaOptionContractType.CALL, AlpacaOptionContractType.PUT)
            else -> listOf(type)
        }

        val snapshots = ArrayList<AlpacaOptionSnapshot>()
        for (exp in targetExpiries) {
            val expLocal = exp.toLocalDate() ?: today.plusWeeks(2)
            val dte = max(1, (expLocal.toEpochDay() - today.toEpochDay()).toInt())
            for (strike in strikes) {
                for (optType in types) {
                    val occ = buildOccSymbol(cleanSymbol, exp, optType, strike)
                    snapshots += buildSnapshot(
                        occSymbol = occ,
                        spot = spot,
                        strike = strike,
                        type = optType,
                        dte = dte,
                    )
                }
            }
        }
        return AlpacaOptionChainPage(snapshots = snapshots, nextPageToken = null)
    }

    fun snapshotForContract(
        contractSymbol: String,
        spotPrice: BigDecimal? = null,
        today: LocalDate = LocalDate.now(NY_ZONE),
    ): AlpacaOptionSnapshot {
        val desc = OptionContractDescriptor.parse(contractSymbol)
        val underlying = desc.underlyingSymbol.ifEmpty { "NVDA" }
        val spot = spotPrice?.takeIf { it > BigDecimal.ZERO }
            ?: UNDERLYING_SPOT_FALLBACKS[underlying]
            ?: BigDecimal("150.00")
        val strike = desc.strike ?: spot
        val type = desc.type ?: AlpacaOptionContractType.CALL
        val dte = desc.dte(today.atStartOfDay(NY_ZONE).toInstant())?.coerceAtLeast(1) ?: 21
        return buildSnapshot(
            occSymbol = desc.symbol,
            spot = spot,
            strike = strike,
            type = type,
            dte = dte,
        )
    }

    fun barsForContract(
        contractSymbol: String,
        range: AssetChartRange,
        spotPrice: BigDecimal? = null,
    ): List<AlpacaMarketBar> {
        val snap = snapshotForContract(contractSymbol, spotPrice)
        val endPrice = snap.displayPrice?.toDouble() ?: 4.20
        val count = when (range) {
            AssetChartRange.ONE_DAY -> 32
            AssetChartRange.ONE_WEEK -> 42
            AssetChartRange.ONE_MONTH -> 24
            AssetChartRange.THREE_MONTHS, AssetChartRange.ONE_YEAR, AssetChartRange.ALL -> 48
        }
        val stepSeconds = when (range) {
            AssetChartRange.ONE_DAY -> 15L * 60L
            AssetChartRange.ONE_WEEK -> 60L * 60L
            else -> 24L * 3600L
        }
        val anchorEpoch = Instant.now().epochSecond - 15L * 60L
        val hashSeed = (contractSymbol.hashCode().toLong() and 0xFFL).toDouble() / 255.0

        return (0 until count).map { idx ->
            val t = anchorEpoch - (count - 1 - idx).toLong() * stepSeconds
            val phase = idx.toDouble() / max(1, count - 1)
            val drift = 0.88 + 0.12 * phase + 0.05 * kotlin.math.sin((idx + hashSeed * 5.0) * 0.55)
            val close = max(0.05, endPrice * drift)
            val open = max(0.05, close * 0.985)
            val high = max(open, close) * 1.03
            val low = max(0.04, minOf(open, close) * 0.97)
            AlpacaMarketBar(
                timestamp = Instant.ofEpochSecond(t).toString(),
                open = BigDecimal.valueOf(open).setScale(2, RoundingMode.HALF_UP),
                high = BigDecimal.valueOf(high).setScale(2, RoundingMode.HALF_UP),
                low = BigDecimal.valueOf(low).setScale(2, RoundingMode.HALF_UP),
                close = BigDecimal.valueOf(close).setScale(2, RoundingMode.HALF_UP),
                volume = BigDecimal(120 + (idx * 17 % 380)),
            )
        }
    }

    fun tradesForContract(
        contractSymbol: String,
        spotPrice: BigDecimal? = null,
    ): List<AlpacaOptionTrade> {
        val snap = snapshotForContract(contractSymbol, spotPrice)
        val basePrice = snap.displayPrice ?: BigDecimal("4.20")
        val nowSec = Instant.now().epochSecond - 15L * 60L
        return (0 until 8).map { idx ->
            val offset = BigDecimal.valueOf(((idx % 3) - 1) * 0.05)
            val tradePrice = basePrice.add(offset).max(BigDecimal("0.05")).setScale(2, RoundingMode.HALF_UP)
            AlpacaOptionTrade(
                tradeId = "demo-opt-tr-$idx",
                exchange = if (idx % 2 == 0) "CBOE" else "OPRA",
                price = tradePrice,
                size = BigDecimal(2 + (idx * 3) % 18),
                timestamp = Instant.ofEpochSecond(nowSec - idx * 95L).toString(),
            )
        }
    }

    private fun buildSnapshot(
        occSymbol: String,
        spot: BigDecimal,
        strike: BigDecimal,
        type: AlpacaOptionContractType,
        dte: Int,
    ): AlpacaOptionSnapshot {
        val s = spot.toDouble()
        val k = strike.toDouble()
        val timeYears = max(dte, 1) / 365.0
        val ivVal = 0.34 + (kotlin.math.abs(s - k) / max(s, 1.0)) * 0.28
        val intrinsic = when (type) {
            AlpacaOptionContractType.CALL -> max(0.0, s - k)
            AlpacaOptionContractType.PUT -> max(0.0, k - s)
        }
        val atmBell = exp(-((s - k) / max(s * 0.11, 1.0)).let { it * it })
        val timeValue = max(0.12, s * 0.018 * kotlin.math.sqrt(timeYears * 12.0) * (0.35 + 0.65 * atmBell))
        val mark = max(0.05, intrinsic + timeValue)
        val spread = max(0.02, mark * 0.028)
        val bid = BigDecimal.valueOf(max(0.01, mark - spread / 2.0)).setScale(2, RoundingMode.HALF_UP)
        val ask = BigDecimal.valueOf(mark + spread / 2.0).setScale(2, RoundingMode.HALF_UP)
        val last = BigDecimal.valueOf(mark).setScale(2, RoundingMode.HALF_UP)

        val moneyness = (s - k) / max(s * 0.14, 1.0)
        val callDelta = 1.0 / (1.0 + exp(-moneyness * 2.4))
        val delta = when (type) {
            AlpacaOptionContractType.CALL -> callDelta.coerceIn(0.03, 0.97)
            AlpacaOptionContractType.PUT -> (callDelta - 1.0).coerceIn(-0.97, -0.03)
        }
        val gamma = (0.042 * atmBell / max(kotlin.math.sqrt(timeYears * 12.0), 0.45)).coerceIn(0.002, 0.12)
        val theta = (-timeValue / max(dte.toDouble(), 1.0) * 0.65).coerceAtMost(-0.01)
        val vega = (s * 0.0014 * atmBell * kotlin.math.sqrt(timeYears * 12.0)).coerceIn(0.01, 0.65)
        val rho = (if (type == AlpacaOptionContractType.CALL) 0.035 else -0.035) * atmBell
        val ts = Instant.now().minusSeconds(900).toString()

        return AlpacaOptionSnapshot(
            contractSymbol = occSymbol,
            latestTrade = AlpacaOptionTrade(
                tradeId = "demo-${occSymbol.takeLast(6)}",
                exchange = "CBOE",
                price = last,
                size = BigDecimal("12"),
                timestamp = ts,
            ),
            latestQuote = AlpacaOptionQuote(
                askExchange = "CBOE",
                askPrice = ask,
                askSize = BigDecimal("24"),
                bidExchange = "CBOE",
                bidPrice = bid,
                bidSize = BigDecimal("18"),
                timestamp = ts,
            ),
            greeks = AlpacaOptionGreeks(
                delta = BigDecimal.valueOf(delta).setScale(4, RoundingMode.HALF_UP),
                gamma = BigDecimal.valueOf(gamma).setScale(4, RoundingMode.HALF_UP),
                theta = BigDecimal.valueOf(theta).setScale(4, RoundingMode.HALF_UP),
                vega = BigDecimal.valueOf(vega).setScale(4, RoundingMode.HALF_UP),
                rho = BigDecimal.valueOf(rho).setScale(4, RoundingMode.HALF_UP),
            ),
            impliedVolatility = BigDecimal.valueOf(ivVal).setScale(4, RoundingMode.HALF_UP),
            openInterest = (850L + (atmBell * 4800).toLong()),
            volume = BigDecimal(240 + (atmBell * 1950).toInt()),
        )
    }

    private fun strikesAround(spot: BigDecimal): List<BigDecimal> {
        val rawSpot = spot.toDouble()
        val step = when {
            rawSpot >= 400 -> 10.0
            rawSpot >= 100 -> 5.0
            rawSpot >= 40 -> 2.5
            else -> 1.0
        }
        val center = (kotlin.math.round(rawSpot / step) * step).coerceAtLeast(step)
        return (-4..4).mapNotNull { idx ->
            val k = center + idx * step
            if (k <= 0) null else BigDecimal.valueOf(k).setScale(if (step % 1.0 == 0.0) 0 else 1, RoundingMode.HALF_UP)
        }
    }

    fun buildOccSymbol(
        underlying: String,
        expiration: OptionExpiration,
        type: AlpacaOptionContractType,
        strike: BigDecimal,
    ): String {
        val root = underlying.trim().uppercase()
        val yy = expiration.year % 100
        val cp = if (type == AlpacaOptionContractType.CALL) 'C' else 'P'
        val scaledStrike = strike.multiply(BigDecimal("1000"))
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()
            .coerceIn(1L, 99_999_999L)
        return String.format(
            Locale.US,
            "%s%02d%02d%02d%c%08d",
            root,
            yy,
            expiration.month,
            expiration.day,
            cp,
            scaledStrike,
        )
    }

    private fun thirdFridayOfMonth(date: LocalDate): LocalDate =
        date.withDayOfMonth(1).with(TemporalAdjusters.dayOfWeekInMonth(3, DayOfWeek.FRIDAY))
}
