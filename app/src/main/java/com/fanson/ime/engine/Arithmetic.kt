package com.fanson.ime.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/** Evaluates a bounded arithmetic suffix of the editor's actual text. */
internal object Arithmetic {
    const val MAX_EXPRESSION = 64
    const val LOOK_BEHIND = MAX_EXPRESSION + 1
    private const val MAX_DEPTH = 12
    private const val MAX_BITS = 256
    private val displayPrecision = MathContext(12, RoundingMode.HALF_UP)
    private val date = Regex("(?:[0-9]{4}-[0-9]{1,2}-[0-9]{1,2}|[0-9]{4}/[0-9]{1,2}/[0-9]{1,2}|[0-9]{1,2}/[0-9]{1,2}/[0-9]{4})")
    private val phone = Regex("[0-9]{3,4}-[0-9]{7,8}")

    data class Result(val expression: String, val addition: String) {
        val label get() = expression + addition
    }

    private fun normalize(char: Char): Char = when (char) {
        in '０'..'９' -> '0' + (char - '０')
        '＋' -> '+'
        '－', '−' -> '-'
        '＊', '×' -> '*'
        '／', '÷' -> '/'
        '（' -> '('
        '）' -> ')'
        '．' -> '.'
        '　' -> ' '
        else -> char
    }

    fun couldEndExpression(char: Char): Boolean = normalize(char).let { it in '0'..'9' || it == ')' }

    fun atEnd(before: CharSequence, startsAtDocument: Boolean): Result? {
        if (before.length !in 3..LOOK_BEHIND || !couldEndExpression(before.last())) return null
        val normalized = buildString(before.length) { before.forEach { append(normalize(it)) } }
        var boundary = normalized.length
        while (boundary > 0 && normalized[boundary - 1] in "0123456789+-*/(). ") boundary--
        // A cropped run could belong to a longer expression or an identifier.
        if (boundary == 0 && !startsAtDocument) return null
        var start = boundary
        while (start < normalized.length && normalized[start] == ' ') start++
        if (normalized.length - start > MAX_EXPRESSION) return null
        if (boundary > 0 && !separated(before, boundary, start, normalized[start])) return null
        val expression = normalized.substring(start)
        if (date.matches(expression) || phone.matches(expression)) return null
        return try {
            Result(before.subSequence(start, before.length).toString(), Parser(expression).parse().display())
        } catch (_: InvalidExpression) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun separated(text: CharSequence, boundary: Int, start: Int, first: Char): Boolean {
        val previous = Character.codePointBefore(text, boundary)
        if (previous <= Char.MAX_VALUE.code && previous.toChar() in "，。；：！？、…;,:!?\n\r\t") return true
        if (Character.isLetter(previous)) {
            // Latin identifiers need a separator. An opening parenthesis can
            // still be a function argument when separated by spaces.
            return when (Character.UnicodeScript.of(previous)) {
                Character.UnicodeScript.HAN, Character.UnicodeScript.HANGUL,
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA ->
                    !text.subSequence(0, boundary).endsWith("根号") && !text.subSequence(0, boundary).endsWith("平方")
                else -> start > boundary && first != '('
            }
        }
        return false
    }

    private class InvalidExpression : RuntimeException(null, null, false, false)

    private class Parser(private val text: String) {
        private var index = 0
        private var hasBinaryOperator = false

        fun parse(): Fraction {
            val value = sum(0)
            if (index != text.length || !hasBinaryOperator) throw InvalidExpression()
            return value
        }

        private fun token(): Char? {
            while (index < text.length && text[index] == ' ') index++
            return text.getOrNull(index)
        }

        private fun sum(depth: Int): Fraction {
            var value = product(depth)
            while (true) {
                val operator = token()
                if (operator != '+' && operator != '-') return value
                index++
                hasBinaryOperator = true
                val right = product(depth)
                value = value.add(if (operator == '+') right else right.negate())
            }
        }

        private fun product(depth: Int): Fraction {
            var value = factor(depth)
            while (true) {
                val operator = token()
                if (operator != '*' && operator != '/') return value
                index++
                hasBinaryOperator = true
                val right = factor(depth)
                value = if (operator == '*') value.multiply(right) else value.divide(right)
            }
        }

        private fun factor(depth: Int): Fraction {
            val sign = token()
            if (sign == '+' || sign == '-') index++
            val value = if (token() == '(') {
                if (depth >= MAX_DEPTH) throw InvalidExpression()
                index++
                val grouped = sum(depth + 1)
                if (token() != ')') throw InvalidExpression()
                index++
                grouped
            } else number()
            return if (sign == '-') value.negate() else value
        }

        private fun number(): Fraction {
            val start = index
            while (index < text.length && text[index] in '0'..'9') index++
            if (text.getOrNull(index) == '.') {
                val point = index++
                while (index < text.length && text[index] in '0'..'9') index++
                if (index == point + 1) throw InvalidExpression()
            }
            if (index == start) throw InvalidExpression()
            val decimal = BigDecimal(text.substring(start, index))
            return Fraction.of(decimal.unscaledValue(), BigInteger.TEN.pow(decimal.scale()))
        }
    }

    private class Fraction private constructor(private val numerator: BigInteger, private val denominator: BigInteger) {
        fun negate() = Fraction(numerator.negate(), denominator)
        fun add(other: Fraction) = of(numerator * other.denominator + other.numerator * denominator, denominator * other.denominator)
        fun multiply(other: Fraction) = of(numerator * other.numerator, denominator * other.denominator)
        fun divide(other: Fraction) = of(numerator * other.denominator, denominator * other.numerator)

        fun display(): String {
            val left = BigDecimal(numerator)
            val right = BigDecimal(denominator)
            val exact = try { left.divide(right).stripTrailingZeros() } catch (_: ArithmeticException) { null }
            val plain = exact?.toPlainString()
            if (plain != null && plain.length <= MAX_EXPRESSION) return "=$plain"
            val rounded = left.divide(right, displayPrecision).stripTrailingZeros()
            val printable = rounded.toPlainString().takeIf { it.length <= MAX_EXPRESSION } ?: rounded.toString()
            val sign = if (exact != null && rounded.compareTo(exact) == 0) "=" else "≈"
            return sign + printable
        }

        companion object {
            fun of(numerator: BigInteger, denominator: BigInteger): Fraction {
                if (denominator.signum() == 0) throw InvalidExpression()
                val divisor = numerator.gcd(denominator).let { if (denominator.signum() < 0) it.negate() else it }
                val reducedNumerator = numerator / divisor
                val reducedDenominator = denominator / divisor
                if (reducedNumerator.bitLength() > MAX_BITS || reducedDenominator.bitLength() > MAX_BITS) throw InvalidExpression()
                return Fraction(reducedNumerator, reducedDenominator)
            }
        }
    }
}
