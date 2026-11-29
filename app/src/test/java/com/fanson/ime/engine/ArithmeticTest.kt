package com.fanson.ime.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArithmeticTest {
    @Test fun evaluatesPrecedenceSignsParenthesesAndDecimalAliases() {
        for ((source, result) in mapOf(
            "1+2*3" to "=7", "(1+2)*3" to "=9", "-2 * -3" to "=6", "12/3/2" to "=2",
            "0.1+0.2" to "=0.3", "1/0.5" to "=2", ".5-.25" to "=0.25", "1-(+2)" to "=-1",
            "（１２．５×４）÷２" to "=25", "2＊3／4" to "=1.5", "1−2" to "=-1"
        )) assertEquals(source + result, Arithmetic.atEnd(source, true)?.label)
    }

    @Test fun intermediateFractionsStayExactAndOnlyRoundedResultsUseApproximation() {
        for ((source, result) in mapOf("1/8" to "=0.125", "1/3*3" to "=1", "1/3+1/6" to "=0.5",
            "1/3" to "≈0.333333333333", "2/3" to "≈0.666666666667", "-1/3" to "≈-0.333333333333")) {
            assertEquals(result, Arithmetic.atEnd(source, true)?.addition)
        }
    }

    @Test fun invalidNonArithmeticAndAlreadyCompletedTextHasNoCandidate() {
        for (source in listOf("1/0", "1/0.0", "1/(2-2)", "1+", "1+1aaa", "42", "(-42)", "1+.", "1+1 ",
            "1++", "1//2", "1..2+3", "1+2)", "1+1=2", "1/3≈0.333", "1+1=", "2(3+4)",
            "2026-11-29", "2026/11/29", "11/29/2026", "010-12345678", "2^3+1", "2 ^ 3+1", "2²+1",
            "√9+1", "√ 9+1", "平方9+1", "sin(30)+1", "sin (30)+1", "1e-3+4", "sku1+1")) {
            assertNull(source, Arithmetic.atEnd(source, true))
        }
    }

    @Test fun recognizesACompleteSuffixAndRejectsTruncatedOrOversizedRuns() {
        assertEquals("12.5×4=50", Arithmetic.atEnd("𠀀算一下12.5×4", false)?.label)
        assertEquals("1 + 1=2", Arithmetic.atEnd("total 1 + 1", false)?.label)
        assertEquals("1+1=2", Arithmetic.atEnd("\n1+1", false)?.label)
        assertEquals("1+1=2", Arithmetic.atEnd(" 1+1", true)?.label)
        assertNull(Arithmetic.atEnd(" 1+1", false))
        val limit = "10+" + "1+".repeat(30) + "1"
        assertEquals(Arithmetic.MAX_EXPRESSION, limit.length)
        assertEquals("=41", Arithmetic.atEnd("：$limit", false)?.addition)
        assertNull(Arithmetic.atEnd(limit, false))
        assertNull(Arithmetic.atEnd("1$limit", true))
        assertNull(Arithmetic.atEnd("(".repeat(13) + "1+1" + ")".repeat(13), true))
    }
}
