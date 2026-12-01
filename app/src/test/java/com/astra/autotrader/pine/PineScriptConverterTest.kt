package com.astra.autotrader.pine

import org.junit.Assert.*
import org.junit.Test

class PineScriptConverterTest {
    @Test fun parsesIndicatorAndCompilesCallSignal() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("EMA Signals", overlay=true)
            fast = ta.ema(close, 9)
            slow = ta.ema(close, 21)
            alertcondition(ta.crossover(fast, slow), title="CALL", message="up")
        """.trimIndent())
        assertTrue(result.supported)
        assertEquals(PineScriptConverter.ScriptKind.INDICATOR, result.kind)
        assertEquals("EMA Signals", result.title)
        assertEquals(1, result.signals.size)
        assertEquals(PineSignalDirection.CALL, result.signals[0].direction)
        assertNotNull(result.signals[0].compiledExpression)
        assertEquals(2, result.compiledVariables.size)
    }

    @Test fun identifiesStrategyAndPlotShapeCondition() {
        val result = PineScriptConverter.convert("""
            //@version=5
            strategy("Simple", overlay=true)
            longCondition = ta.crossover(ta.ema(close, 9), ta.ema(close, 21))
            plotshape(longCondition, style=shape.triangleup)
        """.trimIndent())
        assertTrue(result.supported)
        assertEquals(PineScriptConverter.ScriptKind.STRATEGY, result.kind)
        assertEquals(1, result.signals.size)
        assertEquals(PineSignalDirection.UNKNOWN, result.signals.single().direction)
        assertTrue(result.warnings.any { it.contains("WAIT") || it.contains("CALL أو PUT") })
    }

    @Test fun rejectsStrategyExecutionPropertiesNotRepresentedByTheReplayEngine() {
        val unsupportedSettings = listOf(
            "pyramiding=2",
            "process_orders_on_close=true",
            "calc_on_order_fills=true",
            "calc_on_every_tick=true",
            "commission_value=0.1",
            "slippage=2",
            "default_qty_value=10",
            "initial_capital=5000"
        )

        unsupportedSettings.forEach { setting ->
            val result = PineScriptConverter.convert("""
                //@version=5
                strategy("Execution settings", $setting)
                enter = close > open
                strategy.entry("Long", strategy.long, when=enter)
            """.trimIndent())

            assertFalse("$setting must not be silently ignored", result.supported)
            assertTrue(
                "$setting should be named in the diagnostic: ${result.errors}",
                result.errors.any { it.contains(setting.substringBefore("=")) && it.contains("strategy()") }
            )
        }
    }

    @Test fun acceptsDisplayOnlyStrategyPropertiesButRejectsUnknownDeclarationArguments() {
        val displayOnly = PineScriptConverter.convert("""
            //@version=5
            strategy("Display", overlay=true, precision=2, max_labels_count=50)
            enter = close > open
            strategy.entry("Long", strategy.long, when=enter)
        """.trimIndent())
        assertTrue(displayOnly.errors.joinToString("\n"), displayOnly.supported)

        val unknown = PineScriptConverter.convert("""
            //@version=5
            strategy("Unknown", mystery_mode=true)
            enter = close > open
            strategy.entry("Long", strategy.long, when=enter)
        """.trimIndent())
        assertFalse(unknown.supported)
        assertTrue(unknown.errors.any { it.contains("mystery_mode") && it.contains("strategy()") })
    }

    @Test fun rejectsIndicatorTimeframeAndTimeframeGapsWithDeclarationLine() {
        val multiTimeframe = PineScriptConverter.convert("""
            //@version=5
            indicator(
                "MTF",
                timeframe="5"
            )
            alertcondition(close > open, title="CALL")
        """.trimIndent())
        assertFalse(multiTimeframe.supported)
        assertTrue(multiTimeframe.errors.any {
            it.contains("السطر 2") && it.contains("indicator(timeframe") && it.contains("الإطار الزمني")
        })

        val gaps = PineScriptConverter.convert("""
            //@version=5
            indicator("Gaps", timeframe_gaps=false)
            alertcondition(close > open, title="CALL")
        """.trimIndent())
        assertFalse(gaps.supported)
        assertTrue(gaps.errors.any { it.contains("timeframe_gaps") && it.contains("فجوات") })
    }

    @Test fun acceptsChartTimeframeWhenIndicatorTimeframeIsExplicitlyEmpty() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Chart timeframe", timeframe="")
            alertcondition(close > open, title="CALL")
        """.trimIndent())
        assertTrue(result.errors.joinToString("\n"), result.supported)
    }

    @Test fun rejectsUnsupportedCallsAndMissingDeclaration() {
        val result = PineScriptConverter.convert("""
            //@version=5
            x = request.security(syminfo.tickerid, "5", close)
        """.trimIndent())
        assertFalse(result.supported)
        assertTrue(result.errors.any { it.contains("indicator()") })
        assertTrue(result.errors.any { it.contains("request.security") })
    }

    @Test fun rejectsUnsupportedVersionAndOversizedInput() {
        assertFalse(PineScriptConverter.convert("//@version=4\nindicator(\"x\")").supported)
        assertFalse(PineScriptConverter.convert("x".repeat(100_001)).supported)
    }

    @Test fun emptySourceReturnsArabicError() {
        val result = PineScriptConverter.convert(" ")
        assertFalse(result.supported)
        assertTrue(result.errors.first().contains("أدخل"))
    }

    @Test fun inputDefaultsAndSmaAreEvaluated() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Inputs")
            period = input.int(2, "Period", minval=1)
            average = ta.sma(close, period)
            alertcondition(average > open, title="CALL")
        """.trimIndent())
        assertTrue(result.supported)
        val bars = listOf(
            PineOhlcBar(1, 9.0, 10.0, 8.0, 10.0),
            PineOhlcBar(2, 10.0, 12.0, 9.0, 12.0)
        )
        val signal = PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 1)
        assertEquals(PineSignalAction.CALL, signal.action)
    }

    @Test fun supportsTaAtrWithTrueRangeAndWilderRma() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("ATR")
            atr = ta.atr(length=2)
            alertcondition(atr >= 3.75, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        val bars = listOf(
            PineOhlcBar(1, 10.0, 12.0, 8.0, 10.0),
            PineOhlcBar(2, 13.0, 14.0, 9.0, 13.0),
            PineOhlcBar(3, 14.0, 15.0, 12.0, 14.0)
        )
        val evaluator = PineScriptEvaluator(bars, result.compiledVariables)
        val atrExpression = PineExpressionParser.parse("ta.atr(2)")

        assertNull(evaluator.evaluate(atrExpression, 0))
        assertEquals(4.5, (evaluator.evaluate(atrExpression, 1) as PineValue.Number).value, 1e-9)
        assertEquals(3.75, (evaluator.evaluate(atrExpression, 2) as PineValue.Number).value, 1e-9)
        assertEquals(PineSignalAction.WAIT, evaluator.signalAt(result, 1).action)
        assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 2).action)
        assertNull(evaluator.evaluate(PineExpressionParser.parse("ta.atr(2.5)"), 2))
    }

    @Test fun rejectsTaAtrWithUnsupportedSourceArgument() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Invalid ATR signature")
            atr = ta.atr(close, 14)
            alertcondition(atr > 0, title="CALL")
        """.trimIndent())

        assertFalse(result.supported)
        assertTrue(result.errors.any { it.contains("ta.atr") })
    }

    @Test fun supportsNamedArgumentsForMovingAveragesAndCrossovers() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Named arguments")
            fast = ta.ema(source=close, length=2)
            slow = ta.sma(source=close, length=3)
            alertcondition(ta.crossover(source1=fast, source2=slow), title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        val bars = listOf(10.0, 12.0, 9.0, 13.0).mapIndexed { index, close ->
            PineOhlcBar(index.toLong() + 1, close, close, close, close)
        }
        assertEquals(
            PineSignalAction.CALL,
            PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 3).action
        )
    }

    @Test fun supportsNamedArgumentsForMathFunctions() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Named math")
            distance = math.abs(number=close - open)
            lower = math.min(number0=distance, number1=2)
            bounded = math.max(number0=lower, number1=1)
            alertcondition(bounded == 2, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        val bars = listOf(PineOhlcBar(1, 1.0, 4.0, 1.0, 4.0))
        assertEquals(
            PineSignalAction.CALL,
            PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 0).action
        )
    }

    @Test fun supportsNamedArgumentsForMacdTuple() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Named MACD")
            [macdLine, signalLine, histLine] = ta.macd(source=close, fastlen=2, slowlen=3, siglen=2)
            alertcondition(macdLine > signalLine, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        val bars = (1L..5L).map { n ->
            val close = n.toDouble()
            PineOhlcBar(n, close, close, close, close)
        }
        assertEquals(
            PineSignalAction.CALL,
            PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 4).action
        )
    }

    @Test fun rejectsInvalidNamedTaArgumentsInsteadOfIgnoringThem() {
        val unknown = PineScriptConverter.convert("""
            //@version=5
            indicator("Unknown named argument")
            average = ta.ema(close, period=2)
            alertcondition(average > open, title="CALL")
        """.trimIndent())
        assertFalse(unknown.supported)
        assertTrue(unknown.errors.any { it.contains("وسائط مسمّاة غير مدعومة") })
        assertTrue(unknown.errors.any { it.contains("length") })

        val duplicate = PineScriptConverter.convert("""
            //@version=5
            indicator("Duplicate named argument")
            average = ta.ema(close, length=2, source=open)
            alertcondition(average > close, title="CALL")
        """.trimIndent())
        assertFalse(duplicate.supported)
        assertTrue(duplicate.errors.any { it.contains("مكرر موضعياً ومسمّى") })
    }

    @Test fun rejectsReassignmentAndStandaloneStatementsThatWouldBeIgnored() {
        val reassignment = PineScriptConverter.convert("""
            //@version=5
            indicator("Reassignment")
            fast = close
            fast := ta.ema(close, 2)
            alertcondition(fast > open, title="CALL")
        """.trimIndent())
        assertFalse(reassignment.supported)
        assertTrue(reassignment.errors.any { it.contains("صيغة عبارة Pine غير مدعومة") && it.contains(":=") })

        val standalone = PineScriptConverter.convert("""
            //@version=5
            indicator("Standalone")
            close > open
        """.trimIndent())
        assertFalse(standalone.supported)
        assertTrue(standalone.errors.any { it.contains("صيغة عبارة Pine غير مدعومة") })
    }

    @Test fun genericInputDefaultIsEvaluated() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Generic input")
            period = input(2, "Period")
            average = ta.sma(close, period)
            alertcondition(average > open, title="CALL")
        """.trimIndent())
        assertTrue(result.errors.joinToString("\n"), result.supported)
        val bars = listOf(
            PineOhlcBar(1, 9.0, 10.0, 8.0, 10.0),
            PineOhlcBar(2, 10.0, 12.0, 9.0, 12.0)
        )
        assertEquals(PineSignalAction.CALL, PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 1).action)
    }

    @Test fun parserHonorsArithmeticAndBooleanPrecedence() {
        val expression = PineExpressionParser.parse("close > open and (close - open) / open > 0.01")
        val bars = listOf(PineOhlcBar(1, 100.0, 103.0, 99.0, 102.0))
        val value = PineScriptEvaluator(bars, emptyMap()).evaluate(expression, 0)
        assertEquals(PineValue.Boolean(true), value)
    }

    @Test fun crossoverUsesPreviousAndCurrentBars() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Cross", overlay=true)
            fast = ta.ema(close, 1)
            slow = ta.sma(close, 2)
            alertcondition(ta.crossover(fast, slow), title="CALL")
        """.trimIndent())
        assertTrue(result.supported)
        val bars = listOf(
            PineOhlcBar(1, 10.0, 10.0, 10.0, 10.0),
            PineOhlcBar(2, 9.0, 9.0, 9.0, 9.0),
            PineOhlcBar(3, 12.0, 12.0, 12.0, 12.0)
        )
        val signal = PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 2)
        assertEquals(PineSignalAction.CALL, signal.action)
    }

    @Test fun unknownDirectionAndConflictingRulesNeverGuess() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Ambiguous", overlay=true)
            alertcondition(close > open, title="UP SETUP")
            alertcondition(close < open, title="PUT")
        """.trimIndent())
        assertTrue(result.supported)
        val bars = listOf(PineOhlcBar(1, 10.0, 12.0, 9.0, 11.0))
        val signal = PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 0)
        assertEquals(PineSignalAction.WAIT, signal.action)
    }

    @Test fun supportsMacdTupleAssignments() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("MACD", overlay=false)
            [macdLine, signalLine, histLine] = ta.macd(close, 12, 26, 9)
            alertcondition(ta.crossover(macdLine, signalLine), title="CALL")
        """.trimIndent())
        assertTrue(result.supported)
        assertEquals(3, result.compiledVariables.size)
        assertNotNull(result.signals.single().compiledExpression)
    }

    @Test fun crossunderProducesPutWhenTitleIsPut() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Crossunder")
            fast = ta.ema(close, 1)
            slow = ta.sma(close, 2)
            alertcondition(ta.crossunder(fast, slow), title="PUT")
        """.trimIndent())
        assertTrue(result.supported)
        val bars = listOf(
            PineOhlcBar(1, 12.0, 12.0, 12.0, 12.0),
            PineOhlcBar(2, 13.0, 13.0, 13.0, 13.0),
            PineOhlcBar(3, 10.0, 10.0, 10.0, 10.0)
        )
        assertEquals(PineSignalAction.PUT, PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 2).action)
    }

    @Test fun macdTupleIsEvaluatedAgainstTheSameOhlcBars() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("MACD")
            [macdLine, signalLine, histLine] = ta.macd(close, 2, 3, 2)
            alertcondition(macdLine > signalLine, title="CALL")
        """.trimIndent())
        assertTrue(result.supported)
        val bars = (1L..5L).map { n ->
            val close = n.toDouble()
            PineOhlcBar(n, close, close, close, close)
        }
        assertEquals(PineSignalAction.CALL, PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 4).action)
    }

    @Test fun plotshapeTitleCanDeclareDirection() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Shape")
            plotshape(ta.crossover(ta.ema(close, 2), ta.sma(close, 3)), title="CALL")
        """.trimIndent())
        assertTrue(result.supported)
        assertEquals(PineSignalDirection.CALL, result.signals.single().direction)
    }

    @Test fun strategyEntryIsCompiledAsAConditionNotExecuted() {
        val result = PineScriptConverter.convert("""
            //@version=5
            strategy("Order")
            enterLong = close > open
            strategy.entry("Long", strategy.long, when=enterLong)
        """.trimIndent())
        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertEquals(1, result.entries.size)
        assertEquals("enterLong", result.entries.single().conditionText)
    }

    @Test fun rsiEvaluatesOnlyAfterItsWarmupWindow() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("RSI")
            strength = ta.rsi(close, 2)
            alertcondition(strength > 70, title="CALL")
        """.trimIndent())
        assertTrue(result.supported)
        val bars = listOf(
            PineOhlcBar(1, 10.0, 10.0, 10.0, 10.0),
            PineOhlcBar(2, 11.0, 11.0, 11.0, 11.0),
            PineOhlcBar(3, 12.0, 12.0, 12.0, 12.0)
        )
        val evaluator = PineScriptEvaluator(bars, result.compiledVariables)
        assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 2).action)
    }

    @Test fun rsiUsesOneChangePerBarAndWilderSmoothing() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("RSI Wilder")
            strength = ta.rsi(close, 2)
            alertcondition(strength > 70, title="CALL")
        """.trimIndent())
        assertTrue(result.supported)
        val bars = listOf(
            PineOhlcBar(1, 10.0, 10.0, 10.0, 10.0),
            PineOhlcBar(2, 11.0, 11.0, 11.0, 11.0),
            PineOhlcBar(3, 10.0, 10.0, 10.0, 10.0),
            PineOhlcBar(4, 12.0, 12.0, 12.0, 12.0)
        )
        val evaluator = PineScriptEvaluator(bars, result.compiledVariables)
        assertNull(evaluator.evaluate(PineExpr.Identifier("strength"), 1))
        val seeded = evaluator.evaluate(PineExpr.Identifier("strength"), 2) as PineValue.Number
        assertEquals(50.0, seeded.value, 1e-6)
        val smoothed = evaluator.evaluate(PineExpr.Identifier("strength"), 3) as PineValue.Number
        assertEquals(83.3333333333, smoothed.value, 1e-6)
        assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 3).action)
    }

    @Test fun compilesStrategyEntryAndExitLevelsAsRulesOnly() {
        val result = PineScriptConverter.convert("""
            //@version=5
            strategy("Bracket", overlay=true)
            longCondition = close > open
            strategy.entry("Long", strategy.long, qty=2, when=longCondition)
            strategy.exit("Long Exit", from_entry="Long", stop=close - 2, limit=close + 3)
        """.trimIndent())

        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertEquals(PineScriptConverter.ScriptKind.STRATEGY, result.kind)
        assertEquals(1, result.entries.size)
        assertEquals(1, result.exits.size)
        assertEquals(PineScriptConverter.StrategyDirection.LONG, result.entries.single().direction)
        assertEquals("Long", result.entries.single().id)
        assertEquals("Long", result.exits.single().fromEntry)

        val bars = listOf(PineOhlcBar(1, 100.0, 104.0, 98.0, 101.0))
        val evaluator = PineScriptEvaluator(bars, result.compiledVariables)
        assertEquals(true, evaluator.entryConditionAt(result.entries.single(), 0))
        assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 0).action)
        assertEquals(2.0, evaluator.entryQuantityAt(result.entries.single(), 0)!!, 1e-9)

        val levels = evaluator.exitLevelsAt(result.exits.single(), 0)!!
        assertEquals(99.0, levels.stopPrice!!, 1e-9)
        assertEquals(104.0, levels.limitPrice!!, 1e-9)
        assertNull(levels.lossTicks)
        assertNull(levels.profitTicks)
    }

    @Test fun supportsShortEntryAndNamedExitFromEntry() {
        val result = PineScriptConverter.convert("""
            //@version=5
            strategy("Short")
            strategy.entry("Short", strategy.short, when=close < open)
            strategy.exit("Short Exit", from_entry="Short", stop=close + 1)
        """.trimIndent())
        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertEquals(PineScriptConverter.StrategyDirection.SHORT, result.entries.single().direction)
        assertEquals("Short", result.exits.single().fromEntry)
        val bars = listOf(PineOhlcBar(1, 10.0, 11.0, 8.0, 9.0))
        val evaluator = PineScriptEvaluator(bars, result.compiledVariables)
        assertEquals(true, evaluator.entryConditionAt(result.entries.single(), 0))
        assertEquals(PineSignalAction.PUT, evaluator.signalAt(result, 0).action)
    }

    @Test fun rejectsUnsupportedStrategyArgumentsAndTrailingExits() {
        val entry = PineScriptConverter.convert("""
            //@version=5
            strategy("Bad entry")
            strategy.entry("Long", strategy.long, limit=close)
        """.trimIndent())
        assertFalse(entry.supported)
        assertTrue(entry.errors.any { it.contains("وسائط strategy.entry غير المدعومة") })

        val exit = PineScriptConverter.convert("""
            //@version=5
            strategy("Trailing")
            strategy.exit("Exit", from_entry="Long", trail_points=10, trail_offset=5)
        """.trimIndent())
        assertFalse(exit.supported)
        assertTrue(exit.errors.any { it.contains("وسائط strategy.exit غير المدعومة") })
    }

    @Test fun rejectsStrategyOrdersInsideIndicatorsAndConvertsSupportedCloseOrders() {
        val indicator = PineScriptConverter.convert("""
            //@version=5
            indicator("Wrong kind")
            strategy.entry("Long", strategy.long, when=close > open)
        """.trimIndent())
        assertFalse(indicator.supported)
        assertTrue(indicator.errors.any { it.contains("داخل indicator") })

        val closeOrder = PineScriptConverter.convert("""
            //@version=5
            strategy("Close")
            enter = close > open
            strategy.entry("Long", strategy.long, when=enter)
            if close < open
                strategy.close("Long")
        """.trimIndent())
        assertTrue(closeOrder.errors.joinToString(), closeOrder.supported)
        assertEquals(1, closeOrder.closes.size)
        assertEquals("Long", closeOrder.closes.single().id)

        val unsupportedOrder = PineScriptConverter.convert("""
            //@version=5
            strategy("Order")
            strategy.order("Long", strategy.long)
        """.trimIndent())
        assertFalse(unsupportedOrder.supported)
        assertTrue(unsupportedOrder.errors.any { it.contains("strategy.order غير مدعوم") })
    }

    @Test fun evaluatesRelativeExitTicksWithoutConvertingThemToPrices() {
        val result = PineScriptConverter.convert("""
            //@version=5
            strategy("Ticks")
            strategy.exit("Tick Exit", from_entry="Long", loss=4, profit=8)
        """.trimIndent())
        assertTrue(result.errors.joinToString("\n"), result.supported)
        val bars = listOf(PineOhlcBar(1, 100.0, 101.0, 99.0, 100.0))
        val levels = PineScriptEvaluator(bars, result.compiledVariables).exitLevelsAt(result.exits.single(), 0)!!
        assertEquals(4.0, levels.lossTicks!!, 1e-9)
        assertEquals(8.0, levels.profitTicks!!, 1e-9)
        assertNull(levels.stopPrice)
        assertNull(levels.limitPrice)
    }

    @Test fun rejectsConflictingAbsoluteAndRelativeExitPairsAndDuplicateArguments() {
        val mixed = PineScriptConverter.convert("""
            //@version=5
            strategy("Mixed")
            strategy.exit("Exit", stop=close - 1, loss=5)
        """.trimIndent())
        assertFalse(mixed.supported)
        assertTrue(mixed.errors.any { it.contains("الجمع بين stop وloss") })

        val duplicate = PineScriptConverter.convert("""
            //@version=5
            strategy("Duplicate")
            strategy.entry("Long", strategy.long, qty=1, qty=2)
        """.trimIndent())
        assertFalse(duplicate.supported)
        assertTrue(duplicate.errors.any { it.contains("وسائط strategy.entry مكررة") })
    }

    @Test fun rejectsV6StrategyWhenAndWarnsForUnconditionalEntry() {
        val v6 = PineScriptConverter.convert("""
            //@version=6
            strategy("V6")
            strategy.entry("Long", strategy.long, when=close > open)
        """.trimIndent())
        assertFalse(v6.supported)
        assertTrue(v6.errors.any { it.contains("أزيل من strategy.entry في Pine v6") })

        val unconditional = PineScriptConverter.convert("""
            //@version=5
            strategy("Unconditional")
            strategy.entry("Long", strategy.long)
        """.trimIndent())
        assertTrue(unconditional.errors.joinToString("\n"), unconditional.supported)
        assertTrue(unconditional.warnings.any { it.contains("بلا شرط when") })
    }

    @Test fun rejectsUnknownSymbolsInsteadOfReturningNullAtRuntime() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Unknown symbol")
            tick = syminfo.mintick
            alertcondition(close > tick, title="CALL")
        """.trimIndent())
        assertFalse(result.supported)
        assertTrue(result.errors.any { it.contains("syminfo.mintick") })
    }

    @Test fun rejectsUnknownFunctionInsideExpression() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Unsupported")
            value = ta.supertrend(3, 10)
            alertcondition(value > close, title="CALL")
        """.trimIndent())
        assertFalse(result.supported)
        assertTrue(result.errors.any { it.contains("ta.supertrend") })
    }

    @Test fun supportsHistoryIndexingButRejectsLookahead() {
        val history = PineScriptConverter.convert("""
            //@version=5
            indicator("History")
            previous = close[1]
            alertcondition(close > previous, title="CALL")
        """.trimIndent())
        assertTrue(history.errors.joinToString("\n"), history.supported)
        assertTrue(history.warnings.any { it.contains("مرجع تاريخي موجب") })
        val lookahead = PineScriptConverter.convert("""
            //@version=5
            indicator("Future")
            value = barmerge.lookahead_on
        """.trimIndent())
        assertFalse(lookahead.supported)
        assertTrue(lookahead.errors.any { it.contains("lookahead") })
    }

    @Test fun supportsSingleStatementIfElseEntriesInPineV6() {
        val result = PineScriptConverter.convert("""
            //@version=6
            strategy("If Else")
            isBull = close > open
            if isBull
                strategy.entry("Long", strategy.long)
            else
                strategy.entry("Short", strategy.short)
        """.trimIndent())

        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertEquals(2, result.entries.size)
        assertEquals("isBull", result.entries[0].conditionText)
        assertEquals("not (isBull)", result.entries[1].conditionText)

        val bars = listOf(
            PineOhlcBar(1, 10.0, 12.0, 9.0, 11.0),
            PineOhlcBar(2, 11.0, 12.0, 9.0, 10.0)
        )
        val evaluator = PineScriptEvaluator(bars, result.compiledVariables)
        assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 0).action)
        assertEquals(PineSignalAction.PUT, evaluator.signalAt(result, 1).action)
    }

    @Test fun supportsGuardedPlotshapeWithoutElse() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Guarded shape")
            bullish = close > open
            if bullish
                plotshape(true, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertEquals(1, result.signals.size)
        assertTrue(result.signals.single().expression.contains("bullish"))
        val bars = listOf(PineOhlcBar(1, 10.0, 12.0, 9.0, 11.0))
        assertEquals(PineSignalAction.CALL, PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 0).action)
    }

    @Test fun rejectsMultipleStatementsAndNestedIfBlocks() {
        val multiple = PineScriptConverter.convert("""
            //@version=5
            strategy("Multiple")
            if close > open
                strategy.entry("Long", strategy.long)
                strategy.exit("Exit", stop=close - 1)
        """.trimIndent())
        assertFalse(multiple.supported)
        assertTrue(multiple.errors.any { it.contains("عبارة واحدة فقط") })

        val nested = PineScriptConverter.convert("""
            //@version=5
            strategy("Nested")
            if close > open
                if close > low
                    strategy.entry("Long", strategy.long)
        """.trimIndent())
        assertFalse(nested.supported)
        assertTrue(nested.errors.any { it.contains("عبارة واحدة فقط") })
    }

    @Test fun rejectsElseIfAndConditionalExitRatherThanDroppingTheirGuards() {
        val elseIf = PineScriptConverter.convert("""
            //@version=5
            strategy("Else if")
            if close > open
                strategy.entry("Long", strategy.long)
            else if close < open
                strategy.entry("Short", strategy.short)
        """.trimIndent())
        assertFalse(elseIf.supported)
        assertTrue(elseIf.errors.any { it.contains("else if غير مدعوم") })

        val conditionalExit = PineScriptConverter.convert("""
            //@version=5
            strategy("Conditional exit")
            if close < open
                strategy.exit("Exit", from_entry="Long", stop=close + 1)
        """.trimIndent())
        assertTrue(conditionalExit.errors.joinToString(), conditionalExit.supported)
        assertEquals(1, conditionalExit.exits.size)
        assertEquals("close < open", conditionalExit.exits.single().guardText)
        assertNotNull(conditionalExit.exits.single().compiledGuard)
    }

    @Test fun smaIgnoresNaAndUsesTheLatestLengthNonNaValues() {
        val expression = PineExpressionParser.parse("ta.sma(close / (close - open), 2)")
        val bars = listOf(
            PineOhlcBar(1, 1.0, 2.0, 0.5, 2.0), // 2.0
            PineOhlcBar(2, 3.0, 3.5, 2.5, 3.0), // division by zero -> na
            PineOhlcBar(3, 2.0, 4.0, 1.0, 4.0), // 2.0
            PineOhlcBar(4, 1.0, 3.0, 0.5, 3.0)  // 1.5
        )
        val evaluator = PineScriptEvaluator(bars, emptyMap())

        assertNull(evaluator.evaluate(expression, 1))
        assertEquals(2.0, (evaluator.evaluate(expression, 2) as PineValue.Number).value, 1e-9)
        assertEquals(1.75, (evaluator.evaluate(expression, 3) as PineValue.Number).value, 1e-9)
    }

    @Test fun smaWarmupCountsNonNaSamplesRatherThanCalendarBars() {
        val expression = PineExpressionParser.parse("ta.sma(close / (close - open), 3)")
        val bars = listOf(
            PineOhlcBar(1, 1.0, 2.0, 0.5, 2.0),
            PineOhlcBar(2, 3.0, 3.5, 2.5, 3.0),
            PineOhlcBar(3, 2.0, 4.0, 1.0, 4.0)
        )
        val evaluator = PineScriptEvaluator(bars, emptyMap())

        assertNull(evaluator.evaluate(expression, 2))
    }

    @Test fun emaKeepsItsRecursiveStateAcrossNaSourceSamples() {
        val expression = PineExpressionParser.parse("ta.ema(close / (close - open), 2)")
        val bars = listOf(
            PineOhlcBar(1, 1.0, 2.0, 0.5, 2.0), // 2.0
            PineOhlcBar(2, 3.0, 3.5, 2.5, 3.0), // na
            PineOhlcBar(3, 3.0, 5.0, 2.5, 5.0)  // 2.5
        )
        val value = PineScriptEvaluator(bars, emptyMap()).evaluate(expression, 2) as PineValue.Number

        assertEquals(7.0 / 3.0, value.value, 1e-9)
    }

    @Test fun rsiUsesWilderSeedAndSmoothingReferenceValues() {
        val expression = PineExpressionParser.parse("ta.rsi(close, 2)")
        val closes = listOf(10.0, 11.0, 10.0, 12.0)
        val bars = closes.mapIndexed { index, close ->
            PineOhlcBar(index + 1L, close, close + 1.0, close - 1.0, close)
        }
        val evaluator = PineScriptEvaluator(bars, emptyMap())

        assertNull(evaluator.evaluate(expression, 1))
        assertEquals(50.0, (evaluator.evaluate(expression, 2) as PineValue.Number).value, 1e-9)
        assertEquals(83.33333333333333, (evaluator.evaluate(expression, 3) as PineValue.Number).value, 1e-9)
    }

    @Test fun macdTupleComponentsMatchTheirReferenceRecurrence() {
        val conversion = PineScriptConverter.convert("""
            //@version=5
            indicator("MACD reference")
            [macdLine, signalLine, histogram] = ta.macd(close, 2, 3, 2)
            alertcondition(histogram > 0, title="CALL")
        """.trimIndent())
        assertTrue(conversion.errors.joinToString("\n"), conversion.supported)

        val closes = listOf(1.0, 2.0, 3.0, 2.0, 4.0, 5.0)
        val bars = closes.mapIndexed { index, close ->
            PineOhlcBar(index + 1L, close, close + 1.0, close - 1.0, close)
        }
        val evaluator = PineScriptEvaluator(bars, conversion.compiledVariables)
        fun number(name: String) =
            (evaluator.evaluate(PineExpr.Identifier(name), 5) as PineValue.Number).value

        assertEquals(0.43377057613168724, number("macdLine"), 1e-9)
        assertEquals(0.37645747599451296, number("signalLine"), 1e-9)
        assertEquals(0.05731310013717428, number("histogram"), 1e-9)
        assertEquals(number("macdLine") - number("signalLine"), number("histogram"), 1e-9)
    }


    @Test fun supportsPositiveHistoricalReferencesAndWarmupNa() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("History reference")
            previousClose = close[1]
            alertcondition(close > previousClose, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertTrue(result.warnings.any { it.contains("مرجع تاريخي موجب") })

        val bars = listOf(
            PineOhlcBar(1, 9.0, 10.0, 8.0, 10.0),
            PineOhlcBar(2, 10.0, 12.0, 9.0, 11.0),
            PineOhlcBar(3, 11.0, 13.0, 10.0, 12.0)
        )
        val evaluator = PineScriptEvaluator(bars, result.compiledVariables)
        assertNull(evaluator.evaluate(PineExpr.Identifier("previousClose"), 0))
        assertEquals(PineValue.Number(10.0), evaluator.evaluate(PineExpr.Identifier("previousClose"), 1))
        assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 1).action)
        assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 2).action)
    }

    @Test fun supportsHistoryOnComputedSeriesAndNestedFixedOffsets() {
        val expression = PineExpressionParser.parse("ta.ema(close, 2)[1]")
        val nested = PineExpressionParser.parse("close[1][1]")
        val bars = listOf(
            PineOhlcBar(1, 9.0, 10.0, 8.0, 10.0),
            PineOhlcBar(2, 10.0, 12.0, 9.0, 12.0),
            PineOhlcBar(3, 12.0, 13.0, 11.0, 13.0)
        )
        val evaluator = PineScriptEvaluator(bars, emptyMap())

        assertNull(evaluator.evaluate(expression, 0))
        assertEquals(10.0, (evaluator.evaluate(expression, 1) as PineValue.Number).value, 1e-9)
        assertEquals(10.0, (evaluator.evaluate(nested, 2) as PineValue.Number).value, 1e-9)
    }

    @Test fun rejectsDynamicFractionalNegativeAndOversizedHistoryOffsets() {
        val invalid = listOf(
            "close[period]" to "عدداً صحيحاً ثابتاً",
            "close[1.5]" to "دون كسور",
            "close[-1]" to "سالبة",
            "close[501]" to "الحد الآمن"
        )
        invalid.forEach { (source, expectedMessage) ->
            val error = runCatching { PineExpressionParser.parse(source) }.exceptionOrNull()
            assertTrue("$source should be rejected", error is PineParseException)
            assertTrue("$source: ${error?.message}", error?.message?.contains(expectedMessage) == true)
        }
    }


    @Test fun supportsMultilineIndicatorExpressionsAndCallsWithoutBreakingStringComments() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator(
                "Multiline EMA",
                overlay=true
            )
            fast = ta.ema(
                close, // source comment
                2
            )
            slow = ta.sma(
                close,
                2
            )
            alertcondition(
                ta.crossover(fast, slow),
                title="CALL",
                message="https://example.test/path//still-text"
            )
        """.trimIndent())

        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertEquals("Multiline EMA", result.title)
        assertEquals(2, result.compiledVariables.size)
        assertEquals(1, result.signals.size)
        assertEquals(PineSignalDirection.CALL, result.signals.single().direction)
        assertNotNull(result.signals.single().compiledExpression)
    }

    @Test fun supportsMultilineMacdTupleAndGuardedStrategyCalls() {
        val indicator = PineScriptConverter.convert("""
            //@version=5
            indicator("Multiline MACD")
            [macdLine, signalLine, histLine] = ta.macd(
                close,
                12,
                26,
                9
            )
            alertcondition(
                ta.crossover(macdLine, signalLine),
                title="CALL"
            )
        """.trimIndent())
        assertTrue(indicator.errors.joinToString("\n"), indicator.supported)
        assertEquals(3, indicator.compiledVariables.size)
        assertEquals(1, indicator.signals.size)

        val strategy = PineScriptConverter.convert("""
            //@version=5
            strategy("Multiline strategy")
            if close > open
                strategy.entry(
                    "Long",
                    strategy.long,
                    when=close > open
                )
            strategy.exit(
                "Long exit",
                from_entry="Long",
                stop=close - 1,
                limit=close + 2
            )
        """.trimIndent())
        assertTrue(strategy.errors.joinToString("\n"), strategy.supported)
        assertEquals(1, strategy.entries.size)
        assertEquals(1, strategy.exits.size)
        assertEquals("Long", strategy.entries.single().id)
        assertEquals("Long", strategy.exits.single().fromEntry)
    }

    @Test fun rejectsUnclosedMultilineCallWithOriginalStartLine() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Broken")
            alertcondition(
                close > open,
                title="CALL"
        """.trimIndent())

        assertFalse(result.supported)
        assertTrue(result.errors.any {
            it.contains("السطر 3") && it.contains("استدعاء متعدد الأسطر غير مكتمل")
        })
    }


    @Test fun exposesTypedPineInputDefinitionsAndValidationBounds() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Typed inputs")
            period = input.int(2, "Period", minval=1, maxval=10, step=1)
            threshold = input.float(1.5, "Threshold", minval=0.5, maxval=3.0, step=0.1)
            enabled = input.bool(true, "Enable")
            label = input.string("Alpha", "Label")
            alertcondition(enabled and close > threshold, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\n"), result.supported)
        assertEquals(4, result.inputs.size)
        val period = result.inputs.single { it.name == "period" }
        assertEquals(PineScriptConverter.InputType.INTEGER, period.type)
        assertEquals(PineValue.Number(2.0), period.defaultValue)
        assertEquals(1.0, period.minValue!!, 1e-9)
        assertEquals(10.0, period.maxValue!!, 1e-9)
        assertEquals(1.0, period.step!!, 1e-9)
        assertNull(period.validationError(PineValue.Number(5.0)))
        assertTrue(period.validationError(PineValue.Number(11.0))!!.contains("الأقصى"))
        assertTrue(period.validationError(PineValue.Number(2.5))!!.contains("صحيحاً"))
        assertEquals(PineScriptConverter.InputType.FLOAT, result.inputs.single { it.name == "threshold" }.type)
        assertEquals(PineScriptConverter.InputType.BOOLEAN, result.inputs.single { it.name == "enabled" }.type)
        assertEquals(PineScriptConverter.InputType.STRING, result.inputs.single { it.name == "label" }.type)
    }

    @Test fun inputOverridesChangeSignalsWithoutChangingPineDefaults() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Editable period")
            period = input.int(2, "Period", minval=1, maxval=5)
            average = ta.sma(close, period)
            alertcondition(average > open, title="CALL")
        """.trimIndent())
        assertTrue(result.errors.joinToString("\n"), result.supported)

        val bars = listOf(
            PineOhlcBar(1, 1.0, 1.5, 0.5, 1.0),
            PineOhlcBar(2, 2.0, 3.5, 1.5, 3.0),
            PineOhlcBar(3, 2.5, 3.5, 2.0, 3.0)
        )
        assertEquals(
            PineSignalAction.CALL,
            PineScriptEvaluator(bars, result.compiledVariables, result.inputs, result.inputValues)
                .signalAt(result, 2).action
        )

        val configured = result.copy(inputValues = mapOf("period" to PineValue.Number(3.0)))
        assertEquals(
            PineSignalAction.WAIT,
            PineScriptEvaluator(bars, configured.compiledVariables, configured.inputs, configured.inputValues)
                .signalAt(configured, 2).action
        )

        val invalidOverride = result.copy(inputValues = mapOf("period" to PineValue.Number(6.0)))
        assertEquals(
            PineSignalAction.CALL,
            PineScriptEvaluator(bars, invalidOverride.compiledVariables, invalidOverride.inputs, invalidOverride.inputValues)
                .signalAt(invalidOverride, 2).action
        )
    }

    @Test fun booleanInputOverrideCanDisableAnAlertCondition() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Boolean input")
            enabled = input.bool(true, "Enable signals")
            alertcondition(enabled and close > open, title="CALL")
        """.trimIndent())
        assertTrue(result.errors.joinToString("\n"), result.supported)
        val bars = listOf(PineOhlcBar(1, 10.0, 12.0, 9.0, 11.0))

        assertEquals(PineSignalAction.CALL, PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 0).action)
        val disabled = result.copy(inputValues = mapOf("enabled" to PineValue.Boolean(false)))
        assertEquals(
            PineSignalAction.WAIT,
            PineScriptEvaluator(bars, disabled.compiledVariables, disabled.inputs, disabled.inputValues)
                .signalAt(disabled, 0).action
        )
    }

    @Test fun sourceInputRemainsFixedAndUnsupportedDefaultRangesAreRejected() {
        val source = PineScriptConverter.convert("""
            //@version=5
            indicator("Source input")
            src = input.source(close, "Price source")
            average = ta.sma(src, 2)
            alertcondition(close > average, title="CALL")
        """.trimIndent())
        assertTrue(source.errors.joinToString("\n"), source.supported)
        assertEquals(PineScriptConverter.InputType.SOURCE, source.inputs.single().type)
        assertEquals("close", source.inputs.single().sourceExpression)
        assertTrue(source.warnings.any { it.contains("input.source") })

        val invalid = PineScriptConverter.convert("""
            //@version=5
            indicator("Invalid input")
            period = input.int(2, "Period", minval=3, maxval=10)
            alertcondition(close > open, title="CALL")
        """.trimIndent())
        assertFalse(invalid.supported)
        assertTrue(invalid.errors.any { it.contains("القيمة الافتراضية") && it.contains("أقل") })
    }


    @Test fun stringInputOverrideChangesStringComparisonCondition() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("String input")
            mode = input.string("CALL", "Mode")
            alertcondition(mode == "CALL", title="CALL")
        """.trimIndent())
        assertTrue(result.errors.joinToString("\\n"), result.supported)
        val bars = listOf(PineOhlcBar(1, 10.0, 11.0, 9.0, 10.5))
        assertEquals(PineSignalAction.CALL, PineScriptEvaluator(bars, result.compiledVariables).signalAt(result, 0).action)

        val putMode = result.copy(inputValues = mapOf("mode" to PineValue.Text("PUT")))
        assertEquals(
            PineSignalAction.WAIT,
            PineScriptEvaluator(bars, putMode.compiledVariables, putMode.inputs, putMode.inputValues)
                .signalAt(putMode, 0).action
        )
    }

    @Test fun genericInputCanRepresentOhlcSourceAndExposeSafeSelection() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Generic source input")
            source = input(close, "Source")
            alertcondition(source > open, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        val definition = result.inputs.single()
        assertEquals(PineScriptConverter.InputType.SOURCE, definition.type)
        assertEquals("close", definition.sourceExpression)
        assertNull(definition.validationError(PineValue.Text("hl2")))
        assertNotNull(definition.validationError(PineValue.Text("request.security")))
        assertTrue(PineScriptConverter.selectablePriceSources.contains("hl2"))
        assertTrue(result.warnings.any { it.contains("مصدر") })
    }

    @Test fun supportsDerivedOhlcPriceSourcesInInputSourceAndGenericInput() {
        val bar = PineOhlcBar(
            time = 1L,
            open = 10.0,
            high = 16.0,
            low = 8.0,
            close = 14.0,
            volume = 100.0
        )
        val expected = linkedMapOf(
            "hl2" to 12.0,
            "hlc3" to (16.0 + 8.0 + 14.0) / 3.0,
            "ohlc4" to 12.0,
            "hlcc4" to 13.0
        )

        expected.forEach { (sourceName, expectedValue) ->
            val result = PineScriptConverter.convert("""
                //@version=5
                indicator("Derived source")
                src = input.source($sourceName, "Price source")
                alertcondition(src > 0, title="CALL")
            """.trimIndent())

            assertTrue("$sourceName: ${result.errors}", result.supported)
            assertEquals(sourceName, result.inputs.single().sourceExpression)
            val evaluator = PineScriptEvaluator(listOf(bar), result.compiledVariables, result.inputs)
            val actual = evaluator.evaluate(PineExpr.Identifier(sourceName), 0) as PineValue.Number
            assertEquals(sourceName, expectedValue, actual.value, 1e-9)
            assertEquals(PineSignalAction.CALL, evaluator.signalAt(result, 0).action)
        }

        val generic = PineScriptConverter.convert("""
            //@version=5
            indicator("Generic derived source")
            src = input(hlc3, "Price source")
            alertcondition(src > 12, title="CALL")
        """.trimIndent())
        assertTrue(generic.errors.joinToString("\\n"), generic.supported)
        assertEquals(PineScriptConverter.InputType.SOURCE, generic.inputs.single().type)
        assertEquals("hlc3", generic.inputs.single().sourceExpression)
        val genericEvaluator = PineScriptEvaluator(listOf(bar), generic.compiledVariables, generic.inputs)
        val genericSource = genericEvaluator.evaluate(PineExpr.Identifier("src"), 0) as PineValue.Number
        assertEquals(expected.getValue("hlc3"), genericSource.value, 1e-9)
        assertEquals(PineSignalAction.CALL, genericEvaluator.signalAt(generic, 0).action)
    }

    @Test fun rejectsUnsupportedInputSourceSymbolsAndReservedDerivedSourceNames() {
        val unsupported = PineScriptConverter.convert("""
            //@version=5
            indicator("Unsupported source")
            src = input.source(syminfo.tickerid, "Source")
            alertcondition(close > open, title="CALL")
        """.trimIndent())
        assertFalse(unsupported.supported)
        assertTrue(unsupported.errors.any { it.contains("input.source") && it.contains("مصادر OHLC") })

        val reserved = PineScriptConverter.convert("""
            //@version=5
            indicator("Reserved source name")
            hl2 = input.source(close, "Source")
            alertcondition(close > open, title="CALL")
        """.trimIndent())
        assertFalse(reserved.supported)
        assertTrue(reserved.errors.any { it.contains("اسم input يتعارض") && it.contains("hl2") })
    }

    @Test fun inputSourceSelectionOverridesBuiltInAndDerivedOhlcSeriesSafely() {
        val converted = PineScriptConverter.convert("""
            //@version=5
            indicator("Selectable source")
            src = input.source(close, "Price source")
            alertcondition(src > 11, title="CALL")
        """.trimIndent())

        assertTrue(converted.errors.joinToString("\\n"), converted.supported)
        val sourceInput = converted.inputs.single()
        assertEquals("close", sourceInput.sourceExpression)
        assertNull(sourceInput.validationError(PineValue.Text("hl2")))
        assertNull(sourceInput.validationError(PineValue.Text("volume")))
        assertNotNull(sourceInput.validationError(PineValue.Text("syminfo.tickerid")))
        assertNotNull(sourceInput.validationError(PineValue.Number(12.0)))

        val bar = PineOhlcBar(
            time = 1L,
            open = 9.0,
            high = 14.0,
            low = 10.0,
            close = 10.0,
            volume = 100.0
        )
        val defaultSignal = PineScriptEvaluator(
            listOf(bar), converted.compiledVariables, converted.inputs, converted.inputValues
        ).signalAt(converted, 0)
        assertEquals(PineSignalAction.WAIT, defaultSignal.action)

        val selected = converted.copy(inputValues = mapOf("src" to PineValue.Text("hl2")))
        val selectedSignal = PineScriptEvaluator(
            listOf(bar), selected.compiledVariables, selected.inputs, selected.inputValues
        ).signalAt(selected, 0)
        assertEquals(PineSignalAction.CALL, selectedSignal.action)
    }

    @Test fun genericInputWithPriceSourceDefaultAlsoAcceptsSafeSourceOverride() {
        val converted = PineScriptConverter.convert("""
            //@version=5
            indicator("Generic source")
            src = input(hlc3, "Price source")
            alertcondition(src > 11, title="CALL")
        """.trimIndent())

        assertTrue(converted.errors.joinToString("\\n"), converted.supported)
        assertEquals(PineScriptConverter.InputType.SOURCE, converted.inputs.single().type)
        val bar = PineOhlcBar(
            time = 1L,
            open = 9.0,
            high = 14.0,
            low = 10.0,
            close = 10.0,
            volume = 100.0
        )
        val defaultSignal = PineScriptEvaluator(
            listOf(bar), converted.compiledVariables, converted.inputs, converted.inputValues
        ).signalAt(converted, 0)
        assertEquals(PineSignalAction.CALL, defaultSignal.action)

        val selected = converted.copy(inputValues = mapOf("src" to PineValue.Text("open")))
        val selectedSignal = PineScriptEvaluator(
            listOf(bar), selected.compiledVariables, selected.inputs, selected.inputValues
        ).signalAt(selected, 0)
        assertEquals(PineSignalAction.WAIT, selectedSignal.action)
    }

    @Test fun supportsNamedStringAndNumericInputOptionLists() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Input options")
            mode = input.string("CALL", "Mode", options=["CALL", "PUT"])
            period = input.int(10, "Period", options=[5, 10, 20])
            factor = input.float(1.5, "Factor", options=[1.0, 1.5, 2.0])
            alertcondition(mode == "CALL" and close > open and period >= 5 and factor > 0, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        assertEquals(listOf(PineValue.Text("CALL"), PineValue.Text("PUT")), result.inputs.single { it.name == "mode" }.options)
        assertEquals(listOf(PineValue.Number(5.0), PineValue.Number(10.0), PineValue.Number(20.0)), result.inputs.single { it.name == "period" }.options)
        assertEquals(listOf(PineValue.Number(1.0), PineValue.Number(1.5), PineValue.Number(2.0)), result.inputs.single { it.name == "factor" }.options)
        assertNull(result.inputs.single { it.name == "period" }.validationError(PineValue.Number(10.0)))
        assertNotNull(result.inputs.single { it.name == "period" }.validationError(PineValue.Number(7.0)))
    }

    @Test fun supportsPositionalInputIntAndFloatOptionsOverloads() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Positional options")
            period = input.int(10, "Period", [5, 10, 20], "Choose period")
            factor = input.float(1.5, "Factor", [1.0, 1.5, 2.0], "Choose factor")
            alertcondition(period > 0 and factor > 0, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        assertEquals(3, result.inputs.single { it.name == "period" }.options.size)
        assertEquals(3, result.inputs.single { it.name == "factor" }.options.size)
    }

    @Test fun rejectsInvalidPineInputOptionListsPrecisely() {
        val invalid = listOf(
            """period = input.int(10, "Period", options=[5, 10, 20], minval=1)""" to "لا يجوز الجمع",
            """period = input.int(7, "Period", options=[5, 10, 20])""" to "القيمة الافتراضية يجب",
            """period = input.int(10, "Period", options=[5, 5, 10])""" to "لا يجوز تكرار",
            """period = input.int(10, "Period", options=[5, "ten", 20])""" to "نوع عناصر",
            """mode = input.string("CALL", "Mode", options=["PUT"])""" to "القيمة الافتراضية يجب"
        )
        invalid.forEach { (declaration, expected) ->
            val result = PineScriptConverter.convert("""
                //@version=5
                indicator("Invalid options")
                $declaration
                alertcondition(close > open, title="CALL")
            """.trimIndent())
            assertFalse("$declaration should be rejected", result.supported)
            assertTrue("$declaration: ${result.errors}", result.errors.any { it.contains(expected) })
        }
    }


    @Test fun genericNumericInputsPreserveIntegerAndFloatLiteralTypes() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Generic numeric inputs")
            integerPeriod = input(2, "Integer period", "Tooltip")
            floatFactor = input(2.0, "Float factor", tooltip="Multiplier")
            alertcondition(close > open, title="CALL")
        """.trimIndent())

        assertTrue(result.errors.joinToString("\\n"), result.supported)
        assertEquals(PineScriptConverter.InputType.INTEGER, result.inputs.single { it.name == "integerPeriod" }.type)
        assertEquals(PineScriptConverter.InputType.FLOAT, result.inputs.single { it.name == "floatFactor" }.type)
    }


    @Test fun rejectsInputNamesThatShadowOhlcBuiltIns() {
        val result = PineScriptConverter.convert("""
            //@version=5
            indicator("Reserved input")
            close = input.int(2, "Close")
            alertcondition(close > open, title="CALL")
        """.trimIndent())

        assertFalse(result.supported)
        assertTrue(result.errors.any { it.contains("يتعارض") && it.contains("close") })
    }

}
