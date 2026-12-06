package com.astra.autotrader.pine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PineStrategyOcaRejectionTest {
    @Test
    fun rejectsOcaArgumentsInsteadOfSilentlyIgnoringOrderLinkage() {
        val converted = PineScriptConverter.convert(
            """
                //@version=5
                strategy("OCA must not be guessed")
                enter = close > open
                strategy.entry("Entry", strategy.long, when=enter)
                strategy.exit(
                    "Exit",
                    from_entry="Entry",
                    stop=close - 1,
                    limit=close + 2,
                    oca_name="Bracket",
                    oca_type=strategy.oca.cancel
                )
            """.trimIndent()
        )

        assertFalse("OCA order linkage is not implemented", converted.supported)
        assertTrue(
            "Expected an explicit diagnostic for both unsupported OCA arguments: ${converted.errors}",
            converted.errors.any {
                it.contains("وسائط strategy.exit غير المدعومة") &&
                    it.contains("oca_name") && it.contains("oca_type")
            }
        )
    }

    @Test
    fun rejectsTrailingStopArgumentsWithTheirExactNames() {
        val converted = PineScriptConverter.convert(
            """
                //@version=5
                strategy("Trailing stop must not be approximated")
                enter = close > open
                strategy.entry("Entry", strategy.long, when=enter)
                strategy.exit(
                    "Exit",
                    from_entry="Entry",
                    trail_points=10,
                    trail_offset=5
                )
            """.trimIndent()
        )

        assertFalse("Trailing stop semantics are not implemented", converted.supported)
        assertTrue(
            "Expected exact trailing argument names in the diagnostic: ${converted.errors}",
            converted.errors.any {
                it.contains("وسائط strategy.exit غير المدعومة") &&
                    it.contains("trail_offset") && it.contains("trail_points")
            }
        )
    }
}
