package com.yaman.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {
    @Test
    fun precedenceIsShownAsIntermediateSteps() {
        val result = CalculatorEngine.calculate("12 + 3 × 4")

        assertNotNull(result)
        assertEquals("24", result!!.result)
        assertEquals("12 + 3 × 4 = 12 + 12 = 24", result.insertionText)
    }

    @Test
    fun parenthesizedOperationIsReducedBeforeOuterOperation() {
        val result = CalculatorEngine.calculate("(2 + 3) × 4")

        assertNotNull(result)
        assertEquals("20", result!!.result)
        assertEquals("(2 + 3) × 4 = 5 × 4 = 20", result.insertionText)
    }

    @Test
    fun nestedParenthesesProduceOuterExpressionSteps() {
        val result = CalculatorEngine.calculate("2 × (3 + (4 − 1))")

        assertNotNull(result)
        assertEquals("12", result!!.result)
        assertEquals("2 × (3 + (4 − 1)) = 2 × (3 + 3) = 2 × 6 = 12", result.insertionText)
    }

    @Test
    fun unaryMinusBeforeParenthesesIsEvaluated() {
        val result = CalculatorEngine.calculate("−(2 + 3)")

        assertNotNull(result)
        assertEquals("-5", result!!.result)
        assertEquals("−1 × (2 + 3) = −1 × 5 = −5", result.insertionText)
    }

    @Test
    fun decimalArithmeticAvoidsFloatingPointNoise() {
        val result = CalculatorEngine.calculate("0.1 + 0.2")

        assertNotNull(result)
        assertEquals("0.3", result!!.result)
        assertEquals("0.1 + 0.2 = 0.3", result.insertionText)
    }

    @Test
    fun supportsNegativeValuesAndArabicDigits() {
        val result = CalculatorEngine.calculate("−٢ + ٥")

        assertNotNull(result)
        assertEquals("3", result!!.result)
        assertEquals("−2 + 5 = 3", result.insertionText)
    }

    @Test
    fun percentageAndDivisionAreReduced() {
        val result = CalculatorEngine.calculate("200 × 10% ÷ 2")

        assertNotNull(result)
        assertEquals("10", result!!.result)
        assertEquals("200 × 10% ÷ 2 = 200 × 0.1 ÷ 2 = 20 ÷ 2 = 10", result.insertionText)
    }

    @Test
    fun trailingPercentageIsEvaluatedAsACompletePostfixExpression() {
        val result = CalculatorEngine.calculate("50%")

        assertNotNull(result)
        assertEquals("0.5", result!!.result)
        assertEquals("50% = 0.5", result.insertionText)
    }

    @Test
    fun arabicKeyboardOutputIsRtlAndKeepsTheFinalAnswerOnOneLine() {
        val result = CalculatorEngine.calculate("12 + 3 × 4")!!
        val output = result.directionalInsertionText(CalculatorTextDirection.fromKeyboardLanguage(Lang.AR))

        assertEquals(CalculatorTextDirection.RTL, CalculatorTextDirection.fromKeyboardLanguage(Lang.AR))
        assertEquals('\u200F', output.first())
        assertEquals('\u200F', output.last())
        val line = output.removeSurrounding("\u200F")
        assertFalse(line.contains('\n'))
        assertFalse(line.contains('\r'))
        assertEquals("12 + 3 × 4 = 12 + 12 = 24", line)
        assertEquals("24", line.substringAfterLast(" = "))
    }

    @Test
    fun englishKeyboardOutputIsLtrAndKeepsTheFinalAnswerOnOneLine() {
        val result = CalculatorEngine.calculate("12 + 3 × 4")!!
        val output = result.directionalInsertionText(CalculatorTextDirection.fromKeyboardLanguage(Lang.EN))

        assertEquals(CalculatorTextDirection.LTR, CalculatorTextDirection.fromKeyboardLanguage(Lang.EN))
        assertEquals('\u200E', output.first())
        assertEquals('\u200E', output.last())
        val line = output.removeSurrounding("\u200E")
        assertFalse(line.contains('\n'))
        assertFalse(line.contains('\r'))
        assertEquals("12 + 3 × 4 = 12 + 12 = 24", line)
        assertEquals("24", line.substringAfterLast(" = "))
    }

    @Test
    fun rejectsInvalidExpressionsAndDivisionByZero() {
        assertNull(CalculatorEngine.calculate("2 +"))
        assertNull(CalculatorEngine.calculate("(2 + 3"))
        assertNull(CalculatorEngine.calculate("4 ÷ 0"))
        assertNull(CalculatorEngine.calculate("hello"))
    }
}
