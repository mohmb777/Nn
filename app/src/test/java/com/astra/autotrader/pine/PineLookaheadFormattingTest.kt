package com.astra.autotrader.pine

import org.junit.Assert.*
import org.junit.Test

class PineLookaheadFormattingTest {
    @Test
    fun detectsLookaheadOnAcrossWhitespaceAndReportsExactLine() {
        val source = """
            //@version=5
            indicator("Whitespace variants")
            value = request
                . security("EURUSD", "5", close)
            mode = barmerge
                . lookahead_on
        """.trimIndent()

        val findings = PineRiskAnalyzer.analyze(source)
        val security = findings.single { it.code == "MTF_SECURITY_UNSUPPORTED" }
        val lookahead = findings.single { it.code == "LOOKAHEAD_ON" }

        assertEquals(3, security.line)
        assertEquals(PineRiskSeverity.ERROR, security.severity)
        assertEquals(5, lookahead.line)
        assertEquals(PineRiskSeverity.ERROR, lookahead.severity)
        assertTrue(security.message.contains("المحاذاة"))
        assertTrue(lookahead.message.contains("بيانات مستقبلية"))
    }

    @Test
    fun converterRejectsFormattedFutureLeakInsteadOfTreatingItAsSupported() {
        val source = """
            //@version=5
            indicator("Formatted future leak")
            future = barmerge
                . lookahead_on
            alertcondition(close > open, title="CALL")
        """.trimIndent()

        val conversion = PineScriptConverter.convert(source)

        assertFalse(conversion.supported)
        assertTrue(conversion.errors.any {
            it.contains("السطر 3") && it.contains("بيانات مستقبلية")
        })
    }

    @Test
    fun lookaheadOffRemainsAWarningAndDoesNotHideMtfRejection() {
        val source = """
            //@version=5
            indicator("MTF context")
            mode = barmerge.lookahead_off
            value = request.security("EURUSD", "5", close)
        """.trimIndent()

        val findings = PineRiskAnalyzer.analyze(source)

        assertTrue(findings.any {
            it.code == "LOOKAHEAD_OFF_CONTEXT" &&
                it.line == 3 &&
                it.severity == PineRiskSeverity.WARNING
        })
        assertTrue(findings.any {
            it.code == "MTF_SECURITY_UNSUPPORTED" &&
                it.line == 4 &&
                it.severity == PineRiskSeverity.ERROR
        })
    }
}
