package com.astra.autotrader.pine

import org.junit.Assert.*
import org.junit.Test

class PineStrategyAmbiguousBracketTest {
    @Test
    fun stopWinsWhenOneBarTouchesBothStopAndTarget() {
        val conversion = PineScriptConverter.convert(
            """
                //@version=5
                strategy("Ambiguous bracket")
                enter = close > open
                strategy.entry("Entry", strategy.long, when=enter)
                strategy.exit("Bracket", from_entry="Entry", stop=close - 2, limit=close + 2)
            """.trimIndent()
        )

        assertTrue(conversion.errors.joinToString("\n"), conversion.supported)

        val bars = listOf(
            PineOhlcBar(1_000, 100.0, 102.0, 99.0, 101.0),
            PineOhlcBar(2_000, 102.0, 105.0, 98.0, 103.0)
        )
        val report = PineStrategyReplayEngine.run(conversion, PineOhlcDataset(bars))

        assertTrue(report.errorArabic ?: "simulation failed", report.success)
        assertEquals(1, report.entrySignals)
        assertEquals(1, report.trades.size)
        val trade = report.trades.single()
        assertEquals(PineStrategyExitType.STOP, trade.exitType)
        assertEquals(100.0, trade.exitPrice, 1e-9)
        assertTrue(trade.ambiguousBar)
        assertEquals(1, report.ambiguousExitBars)
        assertEquals(-2.0, report.netProfitPoints, 1e-9)
        assertNull(report.openPosition)
    }
}
