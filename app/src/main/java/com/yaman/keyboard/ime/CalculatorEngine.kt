package com.yaman.keyboard.ime

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

internal enum class CalculatorTextDirection(val boundaryMark: Char) {
    RTL('\u200F'),
    LTR('\u200E');

    companion object {
        fun fromKeyboardLanguage(lang: Lang) = if (lang.isRtl) RTL else LTR
    }
}

/** Evaluates calculator expressions locally and retains the reduction steps for insertion. */
internal object CalculatorEngine {
    data class Calculation(
        val expression: String,
        val result: String,
        val steps: List<String>,
    ) {
        val insertionText: String
            get() = (listOf(expression) + steps + result.replace('-', '\u2212'))
                .fold(mutableListOf<String>()) { acc, item ->
                    if (acc.lastOrNull() != item) acc.add(item)
                    acc
                }
                .joinToString(" = ")

        fun directionalInsertionText(direction: CalculatorTextDirection): String {
            val oneLine = insertionText.replace("\r", " ").replace("\n", " ")
            return "${direction.boundaryMark}$oneLine${direction.boundaryMark}"
        }
    }

    private val divisionContext = MathContext(16, RoundingMode.HALF_UP)

    fun calculate(expression: String): Calculation? {
        val tokens = tokenize(expression) ?: return null
        if (tokens.isEmpty() || tokens.last() in OPERATORS || tokens.last() == "(" || tokens.last() == "%") return null

        val initialExpression = formatTokens(tokens)
        val steps = mutableListOf<String>()

        while ("(" in tokens || ")" in tokens) {
            val close = tokens.indexOfFirst { it == ")" }
            if (close < 0) return null
            val open = tokens.subList(0, close).indexOfLast { it == "(" }
            if (open < 0 || close == open + 1) return null

            // Work through the innermost group using normal precedence before substituting it.
            while (true) {
                val currentClose = tokens.indexOfFirst { it == ")" }
                if (currentClose < 0 || currentClose - open <= 2) break
                val opIndex = nextReductionIndex(tokens, open + 1, currentClose)
                if (opIndex < 0) return null
                if (!reduceAt(tokens, opIndex)) return null
            }
            val currentClose = tokens.indexOfFirst { it == ")" }
            if (currentClose < 0) return null
            val value = tokens.getOrNull(open + 1)?.takeIf(::isNumber) ?: return null
            tokens.subList(open, currentClose + 1).clear()
            tokens.add(open, value)
            addStep(steps, formatTokens(tokens))
        }

        while (tokens.size > 1) {
            val opIndex = nextReductionIndex(tokens, 0, tokens.size)
            if (opIndex < 0 || !reduceAt(tokens, opIndex)) return null
            addStep(steps, formatTokens(tokens))
        }

        val result = tokens.singleOrNull()?.takeIf(::isNumber)?.let(::canonicalNumber) ?: return null
        return Calculation(initialExpression, result, steps)
    }

    private fun tokenize(input: String): MutableList<String>? {
        val source = input.trim()
        if (source.isEmpty()) return null
        val tokens = mutableListOf<String>()
        var index = 0
        var expectOperand = true

        while (index < source.length) {
            val char = source[index]
            if (char.isWhitespace()) {
                index++
                continue
            }
            if (char.isDigit() || char == '.' || char == ',') {
                if (!expectOperand) return null
                val parsed = readNumber(source, index, null) ?: return null
                tokens.add(parsed.first)
                index = parsed.second
                expectOperand = false
                continue
            }
            if (char == '+' || char == '-' || char == '\u2212') {
                val sign = if (char == '+') "+" else "-"
                if (expectOperand) {
                    var next = index + 1
                    while (next < source.length && source[next].isWhitespace()) next++
                    if (next < source.length && source[next] == '(') {
                        if (sign == "-") {
                            tokens.add("-1")
                            tokens.add("×")
                            tokens.add("(")
                        }
                        index = next + 1
                        expectOperand = true
                        continue
                    }
                    if (sign == "+") {
                        index++
                        continue
                    }
                    val parsed = readNumber(source, index + 1, sign) ?: return null
                    tokens.add(parsed.first)
                    index = parsed.second
                    expectOperand = false
                } else {
                    tokens.add(sign)
                    index++
                    expectOperand = true
                }
                continue
            }
            if (char == '(') {
                if (!expectOperand) {
                    // Support implicit multiplication such as 2(3+4).
                    tokens.add("×")
                }
                tokens.add("(")
                index++
                expectOperand = true
                continue
            }
            if (char == ')') {
                if (expectOperand || tokens.none { it == "(" }) return null
                tokens.add(")")
                index++
                expectOperand = false
                continue
            }
            if (char == '%' && !expectOperand) {
                tokens.add("%")
                index++
                continue
            }

            val operator = when (char) {
                '*', '\u00d7' -> "×"
                '/', '\u00f7' -> "÷"
                else -> null
            }
            if (operator != null) {
                if (expectOperand) return null
                tokens.add(operator)
                index++
                expectOperand = true
                continue
            }
            return null
        }

        if (expectOperand) return null
        var depth = 0
        for (token in tokens) {
            when (token) {
                "(" -> depth++
                ")" -> {
                    depth--
                    if (depth < 0) return null
                }
            }
        }
        return tokens.takeIf { depth == 0 }
    }

    private fun readNumber(source: String, start: Int, sign: String?): Pair<String, Int>? {
        var index = start
        var decimalSeen = false
        var digitSeen = false
        val number = StringBuilder().apply { if (sign != null) append(sign) }
        while (index < source.length) {
            val char = source[index]
            when {
                char.isDigit() -> {
                    number.append(normalizeDigit(char))
                    digitSeen = true
                    index++
                }
                char == '.' || char == ',' -> {
                    if (decimalSeen) return null
                    number.append('.')
                    decimalSeen = true
                    index++
                }
                else -> break
            }
        }
        if (!digitSeen) return null
        val value = number.toString()
        if (value == "." || value == "-." || runCatching { BigDecimal(value) }.isFailure) return null
        return value to index
    }

    private fun normalizeDigit(char: Char): Char = when (char) {
        in '\u0660'..'\u0669' -> '0' + (char - '\u0660')
        in '\u06f0'..'\u06f9' -> '0' + (char - '\u06f0')
        else -> char
    }

    private fun nextReductionIndex(tokens: List<String>, start: Int, endExclusive: Int): Int {
        for (index in start until endExclusive) if (tokens[index] == "%") return index
        for (index in start until endExclusive) if (tokens[index] == "×" || tokens[index] == "÷") return index
        for (index in start until endExclusive) if (tokens[index] == "+" || tokens[index] == "-") return index
        return -1
    }

    /** Reduces one binary operation or postfix percent in place. */
    private fun reduceAt(tokens: MutableList<String>, index: Int): Boolean {
        val operator = tokens.getOrNull(index) ?: return false
        if (operator == "%") {
            val operandIndex = index - 1
            val operand = tokens.getOrNull(operandIndex)?.toBigDecimalOrNull() ?: return false
            val result = operand.movePointLeft(2)
            tokens[operandIndex] = canonicalNumber(result)
            tokens.removeAt(index)
            return true
        }

        val left = tokens.getOrNull(index - 1)?.toBigDecimalOrNull() ?: return false
        val right = tokens.getOrNull(index + 1)?.toBigDecimalOrNull() ?: return false
        val value = try {
            when (operator) {
                "+" -> left.add(right)
                "-" -> left.subtract(right)
                "×" -> left.multiply(right)
                "÷" -> if (right.compareTo(BigDecimal.ZERO) == 0) return false else left.divide(right, divisionContext)
                else -> return false
            }
        } catch (_: ArithmeticException) {
            return false
        }
        tokens.subList(index - 1, index + 2).clear()
        tokens.add(index - 1, canonicalNumber(value))
        return true
    }

    private fun isNumber(token: String): Boolean = token.toBigDecimalOrNull() != null

    private fun canonicalNumber(token: String): String =
        token.toBigDecimalOrNull()?.let(::canonicalNumber) ?: token

    private fun canonicalNumber(value: BigDecimal): String {
        if (value.compareTo(BigDecimal.ZERO) == 0) return "0"
        return value.stripTrailingZeros().toPlainString()
    }

    private fun formatTokens(tokens: List<String>): String {
        val output = StringBuilder()
        tokens.forEach { token ->
            when (token) {
                "(" -> output.append('(')
                ")" -> output.append(')')
                "+", "-", "×", "÷" -> output.append(' ').append(if (token == "-") "−" else token).append(' ')
                "%" -> output.append('%')
                else -> output.append(if (token.startsWith('-')) "−${token.drop(1)}" else token)
            }
        }
        return output.toString().trim().replace(Regex("\\s+"), " ")
    }

    private fun addStep(steps: MutableList<String>, step: String) {
        if (steps.lastOrNull() != step) steps.add(step)
    }

    private val OPERATORS = setOf("+", "-", "×", "÷", "%")
}
