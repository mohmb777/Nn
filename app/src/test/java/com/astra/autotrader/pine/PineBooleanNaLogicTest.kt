package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PineBooleanNaLogicTest {
    private val evaluator = PineScriptEvaluator(
        bars = listOf(PineOhlcBar(1L, 1.0, 1.0, 1.0, 1.0)),
        variables = emptyMap()
    )

    private fun logical(operator: String, left: String, right: String): PineValue? =
        evaluator.evaluate(
            PineExpr.Binary(operator, PineExpr.Identifier(left), PineExpr.Identifier(right)),
            0
        )

    @Test fun falseAndNaIsFalse() {
        assertEquals(PineValue.Boolean(false), logical("and", "false", "na"))
        assertEquals(PineValue.Boolean(false), logical("and", "na", "false"))
    }

    @Test fun trueOrNaIsTrue() {
        assertEquals(PineValue.Boolean(true), logical("or", "true", "na"))
        assertEquals(PineValue.Boolean(true), logical("or", "na", "true"))
    }

    @Test fun unresolvedLogicalCombinationsRemainNa() {
        assertNull(logical("and", "true", "na"))
        assertNull(logical("and", "na", "true"))
        assertNull(logical("or", "false", "na"))
        assertNull(logical("or", "na", "false"))
    }

    @Test fun ordinaryBooleanLogicIsUnchanged() {
        assertEquals(PineValue.Boolean(true), logical("and", "true", "true"))
        assertEquals(PineValue.Boolean(false), logical("and", "true", "false"))
        assertEquals(PineValue.Boolean(true), logical("or", "false", "true"))
        assertEquals(PineValue.Boolean(false), logical("or", "false", "false"))
    }
}
