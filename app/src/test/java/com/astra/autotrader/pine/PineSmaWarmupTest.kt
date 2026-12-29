package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PineSmaWarmupTest {
    private fun evaluator(): PineScriptEvaluator {
        val closes = listOf(10.0, 20.0, 30.0, 40.0)
        val bars = closes.mapIndexed { index, close ->
            PineOhlcBar(index.toLong(), close, close, close, close)
        }
        return PineScriptEvaluator(bars, emptyMap())
    }

    @Test
    fun smaIgnoresUnavailableHistorySamplesAndWaitsForTwoValidValues() {
        val expression = PineExpressionParser.parse("ta.sma(close[1], 2)")
        val evaluator = evaluator()

        assertNull(evaluator.evaluate(expression, 0))
        assertNull(evaluator.evaluate(expression, 1))
        assertEquals(15.0, (evaluator.evaluate(expression, 2) as PineValue.Number).value, 1e-9)
        assertEquals(25.0, (evaluator.evaluate(expression, 3) as PineValue.Number).value, 1e-9)
    }
}
