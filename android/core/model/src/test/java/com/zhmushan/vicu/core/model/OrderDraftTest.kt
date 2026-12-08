package com.zhmushan.vicu.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal

class OrderDraftTest {

    @Test
    fun `valid market buy with quantity`() {
        val draft = OrderDraft(
            symbol = "AAPL",
            side = OrderSide.BUY,
            orderType = OrderType.MARKET,
            timeInForce = TimeInForce.DAY,
            quantityText = "10",
        )
        val payload = draft.requestPayload()
        assertEquals("AAPL", payload.symbol)
        assertEquals("10", payload.qty)
        assertNull(payload.notional)
        assertEquals("buy", payload.side)
        assertEquals("market", payload.type)
        assertEquals("day", payload.timeInForce)
        assertNull(payload.limitPrice)
        assertNull(payload.extendedHours)
    }

    @Test
    fun `valid market sell with notional day only`() {
        val draft = OrderDraft(
            symbol = "MSFT",
            side = OrderSide.SELL,
            orderType = OrderType.MARKET,
            timeInForce = TimeInForce.DAY,
            notionalText = "500.00",
        )
        val payload = draft.requestPayload()
        assertEquals("MSFT", payload.symbol)
        assertNull(payload.qty)
        assertEquals("500", payload.notional)
        assertEquals("sell", payload.side)
    }

    @Test
    fun `valid limit order with quantity and limit price`() {
        val draft = OrderDraft(
            symbol = "GOOG",
            orderType = OrderType.LIMIT,
            timeInForce = TimeInForce.GTC,
            quantityText = "5",
            limitPriceText = "150.50",
        )
        val payload = draft.requestPayload()
        assertEquals("limit", payload.type)
        assertEquals("5", payload.qty)
        assertEquals("150.5", payload.limitPrice)
        assertEquals("gtc", payload.timeInForce)
        assertNull(payload.orderClass)
        assertNull(payload.takeProfit)
        assertNull(payload.stopLoss)
    }

    @Test
    fun `valid limit buy bracket and OTO payloads`() {
        val bracket = OrderDraft(
            symbol = "AAPL",
            side = OrderSide.BUY,
            orderType = OrderType.LIMIT,
            timeInForce = TimeInForce.GTC,
            quantityText = "10",
            limitPriceText = "200.00",
            takeProfitStopLossEnabled = true,
            takeProfitPriceText = "220.00",
            stopLossPriceText = "190.00",
        ).requestPayload()
        assertEquals("bracket", bracket.orderClass)
        assertEquals(AlpacaTakeProfitRequest("220"), bracket.takeProfit)
        assertEquals(AlpacaStopLossRequest("190", null), bracket.stopLoss)

        val tpOnly = OrderDraft(
            symbol = "AAPL",
            side = OrderSide.BUY,
            orderType = OrderType.LIMIT,
            timeInForce = TimeInForce.DAY,
            quantityText = "5",
            limitPriceText = "200",
            takeProfitStopLossEnabled = true,
            takeProfitPriceText = "215.50",
        ).requestPayload()
        assertEquals("oto", tpOnly.orderClass)
        assertEquals(AlpacaTakeProfitRequest("215.5"), tpOnly.takeProfit)
        assertNull(tpOnly.stopLoss)

        val shortBracket = OrderDraft(
            symbol = "NVDA",
            side = OrderSide.SELL,
            orderType = OrderType.LIMIT,
            timeInForce = TimeInForce.DAY,
            quantityText = "10",
            limitPriceText = "120",
            takeProfitStopLossEnabled = true,
            takeProfitPriceText = "108",
            stopLossPriceText = "126",
        ).requestPayload()
        assertEquals("bracket", shortBracket.orderClass)
        assertEquals(AlpacaTakeProfitRequest("108"), shortBracket.takeProfit)
        assertEquals(AlpacaStopLossRequest("126", null), shortBracket.stopLoss)
    }

    @Test
    fun `bracket validation errors match upstream OrderDraft`() {
        val base = OrderDraft(
            symbol = "AAPL",
            side = OrderSide.BUY,
            orderType = OrderType.LIMIT,
            timeInForce = TimeInForce.DAY,
            quantityText = "10",
            limitPriceText = "200",
            takeProfitStopLossEnabled = true,
        )

        assertThrowsDraftError<OrderDraftError.MissingTakeProfitOrStopLoss> { base.requestPayload() }
        assertThrowsDraftError<OrderDraftError.TakeProfitMustBeAboveLimitPrice> {
            base.copy(takeProfitPriceText = "200").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.StopLossMustBeBelowLimitPrice> {
            base.copy(stopLossPriceText = "205").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.TakeProfitStopLossIncompatibleWithExtendedHours> {
            base.copy(extendedHours = true, takeProfitPriceText = "210").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.TakeProfitStopLossRequiresWholeShares> {
            base.copy(quantityText = "2.5", takeProfitPriceText = "210").requestPayload()
        }
    }

    @Test
    fun `tick increment, quantity scale, extended hours, and size errors`() {
        assertThrowsDraftError<OrderDraftError.ExtendedHoursRequiresLimitDayOrGtc> {
            OrderDraft(symbol = "TSLA", orderType = OrderType.MARKET, quantityText = "3", extendedHours = true).requestPayload()
        }
        assertEquals(
            true,
            OrderDraft(symbol = "TSLA", orderType = OrderType.LIMIT, quantityText = "3", limitPriceText = "200", extendedHours = true)
                .requestPayload().extendedHours,
        )
        assertThrowsDraftError<OrderDraftError.MissingSymbol> {
            OrderDraft(symbol = "   ", quantityText = "10").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.MissingSize> {
            OrderDraft(symbol = "AAPL", quantityText = "0").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.ConflictingSize> {
            OrderDraft(symbol = "AAPL", quantityText = "10", notionalText = "500").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.InvalidQuantity> {
            OrderDraft(symbol = "AAPL", quantityText = "-5").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.InvalidQuantityFormat> {
            OrderDraft(symbol = "AAPL", quantityText = "1.1234567").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.NotionalRequiresDay> {
            OrderDraft(symbol = "AAPL", timeInForce = TimeInForce.GTC, notionalText = "1000").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.InvalidLimitPriceIncrement> {
            OrderDraft(symbol = "AAPL", orderType = OrderType.LIMIT, quantityText = "10", limitPriceText = "150.123").requestPayload()
        }
        assertEquals(
            "0.1234",
            OrderDraft(symbol = "AAPL", orderType = OrderType.LIMIT, quantityText = "10", limitPriceText = "0.1234")
                .requestPayload().limitPrice,
        )
        assertThrowsDraftError<OrderDraftError.InvalidLimitPriceIncrement> {
            OrderDraft(symbol = "AAPL", orderType = OrderType.LIMIT, quantityText = "10", limitPriceText = "0.12345").requestPayload()
        }
        assertEquals("AAPL", OrderDraft(symbol = "  aapl  ", quantityText = "10").requestPayload().symbol)
        assertEquals("10", OrderDraft(symbol = "AAPL", quantityText = "10.0000").requestPayload().qty)
        assertEquals("cid-1", OrderDraft(symbol = "AAPL", quantityText = "10").requestPayload("cid-1").clientOrderId)
    }

    @Test
    fun `cash-first buying power floor excludes margin unless opted in`() {
        val account = AlpacaAccount(
            id = "acct-1",
            cash = "1000.00",
            nonMarginableBuyingPower = "950.00",
            buyingPower = "2000.00",
            multiplier = "2",
            shortingEnabled = true,
        )
        val asset = AlpacaAsset(id = "aapl", symbol = "AAPL", marginable = true, shortable = true, fractionable = true)

        assertEquals(0, BigDecimal("950.00").compareTo(OrderSizingValidator.cashBuyingPower(account)))
        assertEquals(0, BigDecimal("2000.00").compareTo(OrderSizingValidator.accountBuyingPower(account, asset)))
        assertEquals(
            0,
            BigDecimal("950.00").compareTo(
                OrderSizingValidator.effectiveBuyingPower(account, asset, isMarginEnabled = false),
            ),
        )
        assertEquals(
            0,
            BigDecimal("2000.00").compareTo(
                OrderSizingValidator.effectiveBuyingPower(account, asset, isMarginEnabled = true),
            ),
        )

        // Buying $1,200 fails under cash-first default, succeeds with margin enabled.
        val draft = OrderDraft(symbol = "AAPL", side = OrderSide.BUY, orderType = OrderType.LIMIT, quantityText = "12", limitPriceText = "100")
        val cashValidation = OrderSizingValidator.validate(draft, account, asset, position = null, executionPrice = BigDecimal("100"), isMarginEnabled = false)
        assertFalse(cashValidation.canSubmit)
        assertTrue(cashValidation.issues.any { it.kind == OrderValidationIssueKind.BUY_EXCEEDS_BUYING_POWER })

        val marginValidation = OrderSizingValidator.validate(draft, account, asset, position = null, executionPrice = BigDecimal("100"), isMarginEnabled = true)
        assertTrue(marginValidation.canSubmit)
    }

    @Test
    fun `quick fill floors down and extended hours routes via protective 3 percent limit`() {
        val account = AlpacaAccount(
            id = "acct-1",
            cash = "100.00",
            nonMarginableBuyingPower = "100.00",
            buyingPower = "100.00",
        )
        val asset = AlpacaAsset(id = "aapl", symbol = "AAPL", fractionable = true, marginable = true)

        // Exact 100 / 1.50 = 66.6666666... -> floored down to 66.666666 so qty * price <= 100
        val maxLimitQty = OrderSizingValidator.calculateMaxBuyQuantity(
            buyingPower = BigDecimal("100.00"),
            executionPrice = BigDecimal("1.50"),
            fractionable = true,
            isMarketRegularShares = false,
        )
        assertNotNull(maxLimitQty)
        assertEquals("66.666666", maxLimitQty!!.toPlainString())
        assertTrue(maxLimitQty.multiply(BigDecimal("1.50")) <= BigDecimal("100.00"))

        // Market buy extended hours: 1.50 * 1.03 = 1.545 -> rounded UP to 1.55
        val buyProtective = OrderSizingValidator.protectiveMarketLimitPrice(BigDecimal("1.50"), OrderSide.BUY)
        assertEquals(0, BigDecimal("1.55").compareTo(buyProtective))

        val marketNotionalDraft = OrderDraft(
            symbol = "AAPL",
            side = OrderSide.BUY,
            orderType = OrderType.MARKET,
            extendedHours = true,
            notionalText = "500",
        )
        val buyWire = OrderSizingValidator.resolveSubmissionDraft(
            draft = marketNotionalDraft,
            referencePrice = BigDecimal("100.00"),
            allowsFractionalShares = true,
        ).requestPayload()
        assertEquals("limit", buyWire.type)
        assertEquals("103", buyWire.limitPrice)
        assertEquals(true, buyWire.extendedHours)
        assertEquals("day", buyWire.timeInForce)
        assertNull(buyWire.notional)
        assertEquals("4.854368", buyWire.qty)

        // Market sell extended hours: 100 * 0.97 = 97.00
        val sellWire = OrderSizingValidator.resolveSubmissionDraft(
            draft = OrderDraft(
                symbol = "AAPL",
                side = OrderSide.SELL,
                orderType = OrderType.MARKET,
                extendedHours = true,
                quantityText = "10",
            ),
            referencePrice = BigDecimal("100.00"),
        ).requestPayload()
        assertEquals("limit", sellWire.type)
        assertEquals("97", sellWire.limitPrice)
        assertEquals("10", sellWire.qty)
    }

    @Test
    fun `sell exceeding position fails under spot mode and fractional short is rejected`() {
        val account = AlpacaAccount(id = "acct", cash = "10000", buyingPower = "20000", shortingEnabled = true)
        val asset = AlpacaAsset(id = "aapl", symbol = "AAPL", fractionable = true, shortable = true)
        val position = AlpacaPosition(symbol = "AAPL", quantity = "5", quantityAvailable = "5")

        val sellTooMuch = OrderDraft(symbol = "AAPL", side = OrderSide.SELL, quantityText = "6")
        val res = OrderSizingValidator.validate(sellTooMuch, account, asset, position, BigDecimal("100"), isMarginEnabled = true)
        assertFalse(res.canSubmit)
        assertTrue(res.issues.any { it.kind == OrderValidationIssueKind.SELL_EXCEEDS_POSITION })

        val fractionalShort = OrderDraft(symbol = "AAPL", side = OrderSide.SELL, quantityText = "1.5")
        val shortRes = OrderSizingValidator.validate(fractionalShort, account, asset, position = null, BigDecimal("100"), isMarginEnabled = true)
        assertFalse(shortRes.canSubmit)
        assertTrue(shortRes.issues.any { it.kind == OrderValidationIssueKind.FRACTIONAL_SHORT_UNSUPPORTED })
    }

    @Test
    fun `stop and stop limit drafts validate price increments and build exact payloads`() {
        val stopDraft = OrderDraft(
            symbol = "TSLA",
            side = OrderSide.SELL,
            orderType = OrderType.STOP,
            timeInForce = TimeInForce.GTC,
            quantityText = "5",
            stopPriceText = "335.00",
        )
        val stopPayload = stopDraft.requestPayload()
        assertEquals("stop", stopPayload.type)
        assertEquals("335", stopPayload.stopPrice)
        assertNull(stopPayload.limitPrice)

        val stopLimitDraft = OrderDraft(
            symbol = "TSLA",
            side = OrderSide.SELL,
            orderType = OrderType.STOP_LIMIT,
            timeInForce = TimeInForce.DAY,
            quantityText = "5",
            stopPriceText = "335,00",
            limitPriceText = "334,25",
        )
        val stopLimitPayload = stopLimitDraft.requestPayload("cid-123")
        assertEquals("stop_limit", stopLimitPayload.type)
        assertEquals("335", stopLimitPayload.stopPrice)
        assertEquals("334.25", stopLimitPayload.limitPrice)
        assertEquals("cid-123", stopLimitPayload.clientOrderId)

        assertThrowsDraftError<OrderDraftError.MissingStopPrice> {
            OrderDraft(symbol = "TSLA", orderType = OrderType.STOP, quantityText = "1").requestPayload()
        }
        assertThrowsDraftError<OrderDraftError.InvalidStopPriceIncrement> {
            OrderDraft(symbol = "TSLA", orderType = OrderType.STOP, quantityText = "1", stopPriceText = "10.123").requestPayload()
        }
        assertTrue(OrderDraft.isValidPriceIncrement("0.9999"))
        assertFalse(OrderDraft.isValidPriceIncrement("1.005"))
    }

    @Test
    fun `stepPrice handles $1 tick threshold and AlpacaOrder editability rules`() {
        assertEquals(BigDecimal("10.01"), OrderSizingValidator.stepPrice(BigDecimal("10.00"), 1))
        assertEquals(BigDecimal("0.9999"), OrderSizingValidator.stepPrice(BigDecimal("0.9998"), 1))
        assertEquals(BigDecimal("0.0001"), OrderSizingValidator.stepPrice(BigDecimal("0.0001"), -5))

        val partialLimit = AlpacaOrder(
            id = "o1",
            symbol = "MSFT",
            type = "limit",
            status = "partially_filled",
            quantity = "10",
            filledQuantity = "4",
            limitPrice = "440.00",
        )
        assertTrue(partialLimit.isOpenOrder)
        assertTrue(partialLimit.supportsPriceReplacement)
        assertTrue(partialLimit.supportsLimitPriceEditing)
        assertFalse(partialLimit.supportsStopPriceEditing)
        assertEquals(0.4f, partialLimit.fillProgressFraction, 0.001f)

        val replacedOrder = partialLimit.copy(status = "replaced", replacedBy = "o2")
        assertTrue(replacedOrder.isReplaced)
        assertFalse(replacedOrder.supportsPriceReplacement)
        assertFalse(replacedOrder.supportsCancellation)
    }

    private inline fun <reified T : OrderDraftError> assertThrowsDraftError(block: () -> Unit) {
        try {
            block()
            fail("Expected ${T::class.simpleName}, but succeeded")
        } catch (err: Throwable) {
            if (err !is T) {
                fail("Expected ${T::class.simpleName}, got ${err::class.simpleName}: ${err.message}")
            }
        }
    }
}
