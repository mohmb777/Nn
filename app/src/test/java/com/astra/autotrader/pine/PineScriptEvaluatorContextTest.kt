package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PineScriptEvaluatorContextTest {
    @Test
    fun signalAtRebuildsEvaluatorWhenInputOverridesDiffer() {
        val conversion = PineScriptConverter.convert(
            """
                //@version=5
                indicator("Input context")
                threshold = input.float(10.0, "Threshold", minval=0.0)
                alertcondition(close > threshold, title="CALL")
            """.trimIndent()
        )
        assertTrue(conversion.errors.joinToString("\n"), conversion.supported)
        assertEquals(1, conversion.inputs.size)

        val bars = listOf(
            PineOhlcBar(
                time = 1L,
                open = 11.0,
                high = 13.0,
                low = 10.0,
                close = 12.0
            )
        )
        val staleValues = mapOf("threshold" to PineValue.Number(20.0))
        val evaluator = PineScriptEvaluator(
            bars = bars,
            variables = conversion.compiledVariables,
            inputDefinitions = conversion.inputs,
            inputValues = staleValues
        )
        val configuredConversion = conversion.copy(
            inputValues = mapOf("threshold" to PineValue.Number(11.0))
        )

        // close (12) is above the selected threshold (11), but not the stale value (20).
        assertEquals(
            PineSignalAction.CALL,
            evaluator.signalAt(configuredConversion, 0).action
        )
    }
}
