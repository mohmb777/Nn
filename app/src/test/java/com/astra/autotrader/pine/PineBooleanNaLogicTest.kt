package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PineBooleanNaLogicTest {
    private fun evaluate(source: String): PineValue? {
        val bar = PineOhlcBar(1L, 1.0, 1.0, 1.0, 1.0)
        return PineScriptEvaluator(listOf(bar), emptyMap())
            .evaluate(PineExpressionParser.parse(source), 0)
    }

    @Test
    fun falseAndNaIsFalse() {
        assertEquals(PineValue.Boolean(false), evaluate("false and na"))
    }

    @Test
    fun trueOrNaIsTrue() {
        assertEquals(PineValue.Boolean(true), evaluate("true or na"))
    }

    @Test
    fun unresolvedCombinationsRemainNa() {
        assertNull(evaluate("true and na"))
        assertNull(evaluate("false or na"))
    }

    @Test
    fun ordinaryBooleanLogicIsUnchanged() {
        assertEquals(PineValue.Boolean(false), evaluate("true and false"))
        assertEquals(PineValue.Boolean(true), evaluate("false or true"))
    }
}
