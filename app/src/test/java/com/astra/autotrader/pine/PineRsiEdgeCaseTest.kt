package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PineRsiEdgeCaseTest {
    private fun evaluator(closes: List<Double>): PineScriptEvaluator {
        val bars = closes.mapIndexed { index, close ->
            PineOhlcBar(index.toLong() + 1, close, close, close, close)
        }
        return PineScriptEvaluator(bars, emptyMap())
    }

    @Test
    fun flatSeriesRemainsUnavailableWhenAverageGainAndLossAreBothZero() {
        val value = evaluator(listOf(10.0, 10.0, 10.0))
            .evaluate(PineExpressionParser.parse("ta.rsi(close, 2)"), 2)

        assertNull(value)
    }

    @Test
    fun oneSidedMovesKeepRsiAtTheirMathematicalBoundary() {
        val rising = evaluator(listOf(10.0, 11.0, 12.0))
            .evaluate(PineExpressionParser.parse("ta.rsi(close, 2)"), 2) as PineValue.Number
        val falling = evaluator(listOf(12.0, 11.0, 10.0))
            .evaluate(PineExpressionParser.parse("ta.rsi(close, 2)"), 2) as PineValue.Number

        assertEquals(100.0, rising.value, 1e-9)
        assertEquals(0.0, falling.value, 1e-9)
    }
}
