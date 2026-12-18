package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PineMacdLengthOrderTest {
    @Test
    fun macdAcceptsFastLengthGreaterThanSlowLength() {
        val source = """
            //@version=5
            indicator("MACD reversed lengths")
            [macdLine, signalLine, histogram] = ta.macd(close, 8, 5, 3)
        """.trimIndent()
        val conversion = PineScriptConverter.convert(source)

        assertTrue(conversion.errors.joinToString("\n"), conversion.supported)
        assertTrue(conversion.compiledVariables.containsKey("macdLine"))
        assertTrue(conversion.compiledVariables.containsKey("signalLine"))
        assertTrue(conversion.compiledVariables.containsKey("histogram"))

        val bars = (0..39).map { index ->
            val close = 100.0 + index * 0.7 + (index % 4) * 0.2
            PineOhlcBar(index.toLong(), close, close + 1.0, close - 1.0, close)
        }
        val evaluator = PineScriptEvaluator(bars, conversion.compiledVariables)
        val line = evaluator.evaluate(conversion.compiledVariables.getValue("macdLine"), 39)
        val signal = evaluator.evaluate(conversion.compiledVariables.getValue("signalLine"), 39)
        val histogram = evaluator.evaluate(conversion.compiledVariables.getValue("histogram"), 39)

        assertTrue(line is PineValue.Number)
        assertTrue(signal is PineValue.Number)
        assertTrue(histogram is PineValue.Number)
        assertEquals(
            (line as PineValue.Number).value - (signal as PineValue.Number).value,
            (histogram as PineValue.Number).value,
            1e-9
        )
    }
}
