package com.astra.autotrader.pine

import org.junit.Assert.*
import org.junit.Test

class PineStrategyCloseAggregationTest {
    @Test
    fun simultaneousCloseConditionsScheduleOnlyOneMarketExit() {
        val conversion = PineScriptConverter.convert(
            """
                //@version=5
                strategy("Simultaneous close conditions")
                enter = close > open
                firstExit = close < open and close < 100
                secondExit = close < open
                strategy.entry("Entry", strategy.long, when=enter)
                if firstExit
                    strategy.close("Entry", comment="First")
                if secondExit
                    strategy.close("Entry", comment="Second")
            """.trimIndent()
        )

        assertTrue(conversion.errors.joinToString("\n"), conversion.supported)
        assertEquals(2, conversion.closes.size)

        val bars = listOf(
            PineOhlcBar(1_000, 100.0, 102.0, 99.5, 101.0),
            PineOhlcBar(2_000, 102.0, 103.0, 98.0, 99.0),
            PineOhlcBar(3_000, 98.0, 99.0, 97.0, 98.5)
        )
        val report = PineStrategyReplayEngine.run(conversion, PineOhlcDataset(bars))

        assertTrue(report.errorArabic ?: "simulation failed", report.success)
        assertEquals(1, report.entrySignals)
        assertEquals(1, report.trades.size)
        assertEquals(PineStrategyExitType.MARKET_CLOSE, report.trades.single().exitType)
        assertEquals(102.0, report.trades.single().entryPrice, 1e-9)
        assertEquals(98.0, report.trades.single().exitPrice, 1e-9)
        assertEquals(-4.0, report.netProfitPoints, 1e-9)
        assertNull(report.openPosition)
        assertNull(report.pendingCloseSignalIndex)
    }
}
