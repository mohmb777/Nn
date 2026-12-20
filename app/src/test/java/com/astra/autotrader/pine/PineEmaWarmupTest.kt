package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PineEmaWarmupTest {
    @Test
    fun emaSeedsFromFirstAvailableHistoricalSampleWithoutInventingZero() {
        val closes = listOf(10.0, 20.0, 30.0, 40.0)
        val bars = closes.mapIndexed { index, close ->
            PineOhlcBar(index.toLong(), close, close, close, close)
        }
        val evaluator = PineScriptEvaluator(bars, emptyMap())
        val expression = PineExpressionParser.parse("ta.ema(close[1], 2)")

        assertNull(evaluator.evaluate(expression, 0))
        assertEquals(10.0, (evaluator.evaluate(expression, 1) as PineValue.Number).value, 1e-9)
        assertEquals(16.6666666667, (evaluator.evaluate(expression, 2) as PineValue.Number).value, 1e-8)
        assertEquals(25.5555555556, (evaluator.evaluate(expression, 3) as PineValue.Number).value, 1e-8)
    }
}
