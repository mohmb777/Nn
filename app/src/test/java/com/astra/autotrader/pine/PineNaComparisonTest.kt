package com.astra.autotrader.pine

import org.junit.Assert.assertEquals
import org.junit.Test

class PineNaComparisonTest {
    private fun evaluate(source: String): PineValue? {
        val bar = PineOhlcBar(1L, 1.0, 1.0, 1.0, 1.0)
        return PineScriptEvaluator(listOf(bar), emptyMap())
            .evaluate(PineExpressionParser.parse(source), 0)
    }

    @Test fun equalityWithNaIsFalseInBothOperandOrders() {
        assertEquals(PineValue.Boolean(false), evaluate("na == na"))
        assertEquals(PineValue.Boolean(false), evaluate("na == 1"))
        assertEquals(PineValue.Boolean(false), evaluate("1 == na"))
    }

    @Test fun inequalityWithNaIsAlsoFalse() {
        assertEquals(PineValue.Boolean(false), evaluate("na != na"))
        assertEquals(PineValue.Boolean(false), evaluate("na != 1"))
        assertEquals(PineValue.Boolean(false), evaluate("1 != na"))
    }

    @Test fun orderedComparisonsWithNaAreFalse() {
        listOf("na > 1", "na >= 1", "na < 1", "na <= 1",
            "1 > na", "1 >= na", "1 < na", "1 <= na").forEach {
            assertEquals(it, PineValue.Boolean(false), evaluate(it))
        }
    }

    @Test fun definedStringEqualityRemainsSupported() {
        assertEquals(PineValue.Boolean(true), evaluate("\"CALL\" == \"CALL\""))
        assertEquals(PineValue.Boolean(false), evaluate("\"CALL\" != \"CALL\""))
    }
}
