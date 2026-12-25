package com.runner.app

import com.runner.app.data.InlineChartType
import com.runner.app.data.InlineUiBlock
import com.runner.app.data.InlineUiParser
import com.runner.app.data.InlineUiTone
import com.runner.app.data.SafeMathEvaluator
import com.runner.app.data.WebAppRuntimePolicy
import com.runner.app.data.WebAppThemePalette
import com.runner.app.ui.components.computeInlineWebViewKey
import com.runner.app.ui.components.findFirstFencedWebMiniAppKey
import com.runner.app.ui.components.hasFencedWebMiniApp
import com.runner.app.ui.components.isWebMiniAppBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineUiSpecTest {

    @Test
    fun parsesCompareCardsWithTonesAndTrailingComma() {
        val json = """
            {
              "type": "compare",
              "title": "Сиэтл vs Портленд",
              "subtitle": "Погода на воскресенье",
              "items": [
                {"label": "Сиэтл", "value": "+12°C", "badge": "Туман", "tone": "warning", "detail": "Прояснится к 13:00"},
                {"label": "Портленд", "value": "+14°C", "badge": "Победитель", "tone": "positive", "detail": "Солнечно с 9:00"},
              ],
              "actions": [
                {"label": "План прогулки", "action": "send", "payload": "Составь маршрут прогулки по Портленду", "primary": true}
              ]
            }
        """.trimIndent()

        val doc = InlineUiParser.parse(json)
        assertNotNull(doc)
        assertEquals(1, doc!!.blocks.size)
        val cards = doc.blocks.first() as InlineUiBlock.Cards
        assertEquals("Сиэтл vs Портленд", cards.title)
        assertEquals(2, cards.columns)
        assertEquals(2, cards.items.size)
        assertEquals(InlineUiTone.WARNING, cards.items[0].tone)
        assertEquals(InlineUiTone.POSITIVE, cards.items[1].tone)
        assertEquals(1, doc.footerActions.size)
        assertTrue(doc.footerActions.first().primary)
    }

    @Test
    fun parsesChartChecklistCalculatorAndCompositeDocument() {
        val json = """
            {
              "title": "Пробежки и рецепт",
              "blocks": [
                {
                  "type": "chart",
                  "title": "Последние 5К",
                  "chartType": "line",
                  "unit": "мин",
                  "points": [
                    {"label": "1", "value": 28.2},
                    {"label": "2", "value": 26.5},
                    {"label": "3", "value": 25.4}
                  ]
                },
                {
                  "type": "checklist",
                  "title": "Сборы",
                  "items": [
                    "Кроссовки",
                    {"label": "Вода", "checked": true, "detail": "0.5 л"}
                  ]
                },
                {
                  "type": "calculator",
                  "title": "Рецепт бейглов",
                  "inputs": [
                    {"id": "count", "label": "Количество", "min": 1, "max": 20, "step": 1, "default": 7, "unit": "шт"}
                  ],
                  "outputs": [
                    {"label": "Мука", "formula": "count * 75", "unit": "г", "decimals": 0, "highlight": true},
                    {"label": "Вода", "formula": "round(count * 45)", "unit": "мл", "decimals": 0}
                  ]
                }
              ]
            }
        """.trimIndent()

        val doc = InlineUiParser.parse(json)
        assertNotNull(doc)
        assertEquals("Пробежки и рецепт", doc!!.title)
        assertEquals(3, doc.blocks.size)

        val chart = doc.blocks[0] as InlineUiBlock.Chart
        assertEquals(InlineChartType.LINE, chart.chartType)
        assertEquals(3, chart.points.size)
        assertEquals("мин", chart.unit)

        val checklist = doc.blocks[1] as InlineUiBlock.Checklist
        assertEquals(2, checklist.items.size)
        assertFalse(checklist.items[0].checked)
        assertTrue(checklist.items[1].checked)

        val calc = doc.blocks[2] as InlineUiBlock.Calculator
        assertEquals(1, calc.inputs.size)
        assertEquals(2, calc.outputs.size)
        assertEquals(525.0, SafeMathEvaluator.evaluate(calc.outputs[0].formula, mapOf("count" to 7.0))!!, 1e-6)
        assertEquals(315.0, SafeMathEvaluator.evaluate(calc.outputs[1].formula, mapOf("count" to 7.0))!!, 1e-6)
    }

    @Test
    fun rejectsMalformedOrInvalidSpecsGracefully() {
        assertNull(InlineUiParser.parse(""))
        assertNull(InlineUiParser.parse("not json"))
        assertNull(InlineUiParser.parse("""{"type":"unknown","items":[]}"""))
        assertNull(InlineUiParser.parse("""{"type":"cards","items":[]}"""))
        assertNull(InlineUiParser.parse("""{"type":"calculator","inputs":[{"id":"a","min":10,"max":5,"step":1,"default":7}],"outputs":[{"label":"X","formula":"a"}]}"""))
        assertNull(InlineUiParser.parse("{" + " ".repeat(InlineUiParser.MAX_JSON_CHARS + 10) + "}"))
    }

    @Test
    fun safeMathEvaluatorHandlesPrecedenceFunctionsAndSafetyGuards() {
        assertEquals(14.0, SafeMathEvaluator.evaluate("2 + 3 * 4", emptyMap())!!, 1e-9)
        assertEquals(20.0, SafeMathEvaluator.evaluate("(2 + 3) * 4", emptyMap())!!, 1e-9)
        assertEquals(512.0, SafeMathEvaluator.evaluate("2 ^ 3 ^ 2", emptyMap())!!, 1e-9)
        assertEquals(5.0, SafeMathEvaluator.evaluate("sqrt(a^2 + b^2)", mapOf("a" to 3.0, "b" to 4.0))!!, 1e-9)
        assertEquals(10.0, SafeMathEvaluator.evaluate("clamp(x * 2, 0, 10)", mapOf("x" to 8.0))!!, 1e-9)
        assertEquals(-6.0, SafeMathEvaluator.evaluate("-x * 2", mapOf("x" to 3.0))!!, 1e-9)

        // Безопасные отказы на деление на ноль, неизвестные переменные/функции и глубокую рекурсию
        assertNull(SafeMathEvaluator.evaluate("10 / 0", emptyMap()))
        assertNull(SafeMathEvaluator.evaluate("eval(1)", emptyMap()))
        assertNull(SafeMathEvaluator.evaluate("unknownVar + 1", emptyMap()))
        assertNull(SafeMathEvaluator.evaluate("(".repeat(40) + "1" + ")".repeat(40), emptyMap()))
    }

    @Test
    fun webAppRuntimePolicyInjectsThemeVarsAndBridgeCleanly() {
        val lightPalette = WebAppThemePalette(
            bg = "#FFFFFF",
            surface = "#F5F7FA",
            surfaceAlt = "#E9EDF5",
            text = "#111318",
            muted = "#5A6270",
            accent = "#2563EB",
            onAccent = "#FFFFFF",
            border = "#D0D7E2",
            isDark = false
        )

        val fullHtml = "<!DOCTYPE html><html><head><title>Калькулятор ипотеки</title></head><body><h1>Hi</h1></body></html>"
        assertEquals("Калькулятор ипотеки", WebAppRuntimePolicy.extractTitle(fullHtml, isSvg = false))
        assertEquals("SVG", WebAppRuntimePolicy.extractTitle("<svg></svg>", isSvg = true))

        val built = WebAppRuntimePolicy.buildThemedHtml(fullHtml, isSvg = false, palette = lightPalette)
        assertTrue(built.contains("color-scheme: light"))
        assertTrue(built.contains("--runner-accent: #2563EB"))
        assertTrue(built.contains("window.RunnerBridge"))
        assertTrue(built.contains("name=\"viewport\""))

        val fragmentBuilt = WebAppRuntimePolicy.buildThemedHtml("<div>Widget</div>", isSvg = false, palette = lightPalette)
        assertTrue(fragmentBuilt.startsWith("<!DOCTYPE html>"))
        assertTrue(fragmentBuilt.contains("<div>Widget</div>"))

        assertEquals(160, WebAppRuntimePolicy.clampInlineHeightDp(40))
        assertEquals(300, WebAppRuntimePolicy.clampInlineHeightDp(300))
        assertEquals(440, WebAppRuntimePolicy.clampInlineHeightDp(999))

        val sanitized = WebAppRuntimePolicy.sanitizeBridgeText("  hello\u0000world  ", maxChars = 8)
        assertEquals("hellowor", sanitized)
    }

    @Test
    fun webMiniAppDetectionAndKeyHelpersWorkForHtmlSvgAndIgnoreRegularCode() {
        assertTrue(InlineUiParser.isInlineUiLanguage("runner-ui"))
        assertTrue(InlineUiParser.isInlineUiLanguage("WIDGET"))
        assertFalse(InlineUiParser.isInlineUiLanguage("kotlin"))

        assertTrue(isWebMiniAppBlock("html", "<div>hi</div>"))
        assertTrue(isWebMiniAppBlock("svg", "<svg viewBox='0 0 10 10'></svg>"))
        assertTrue(isWebMiniAppBlock("", "<!DOCTYPE html><html><body>x</body></html>"))
        assertFalse(isWebMiniAppBlock("kotlin", "fun main() = println(1)"))

        val markdownWithHtml = "Вот мини-приложение:\n```html\n<!DOCTYPE html><html><body>Test</body></html>\n```"
        assertTrue(hasFencedWebMiniApp(markdownWithHtml))
        val key = findFirstFencedWebMiniAppKey(markdownWithHtml)
        assertEquals(
            computeInlineWebViewKey("html", "<!DOCTYPE html><html><body>Test</body></html>"),
            key
        )

        val markdownWithKotlin = "Код:\n```kotlin\nval x = 1\n```"
        assertFalse(hasFencedWebMiniApp(markdownWithKotlin))
        assertNull(findFirstFencedWebMiniAppKey(markdownWithKotlin))
    }
}
