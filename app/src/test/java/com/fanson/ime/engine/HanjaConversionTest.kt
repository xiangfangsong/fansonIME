package com.fanson.ime.engine

import org.junit.Assert.*
import org.junit.Test

class HanjaConversionTest {
    @Test fun longestSuffixStopsAtPunctuationAndPreservesPrefix() {
        val target = HanjaConversion.target("😀 한국한자", "", 9, 9)!!
        assertEquals("한국한자", target.text)
        val match = HanjaConversion.query(target, HanjaLexicon {
            if (it == "한자") listOf(Candidate("漢字", it)) else emptyList()
        })!!
        assertEquals("한자", match.reading)
        assertEquals(HanjaTarget("한자", 7, 9, false), target.suffix(match.reading))
    }
    @Test fun selectedTextIsExactAndCannotSilentlyConvertSuffix() {
        val target = HanjaConversion.target("", "한국한자", 2, 6)!!
        assertNull(HanjaConversion.query(target, HanjaLexicon {
            if (it == "한자") listOf(Candidate("漢字", it)) else emptyList()
        }))
        assertTrue(target.selected)
    }
    @Test fun singleSyllableFallbackKeepsDictionaryOrder() {
        val target = HanjaConversion.target("한가", "", 2, 2)!!
        val values = listOf(Candidate("可", "가"), Candidate("家", "가"))
        assertEquals(values, HanjaConversion.query(target, HanjaLexicon { if (it == "가") values else emptyList() })!!.candidates)
    }
    @Test fun invalidAndUnknownTargetsAreRejected() {
        assertNull(HanjaConversion.target("한국", "", -1, -1))
        assertNull(HanjaConversion.target("한국 ", "", 3, 3))
        assertNull(HanjaConversion.target("", "한 글", 0, 3))
        assertNull(HanjaConversion.target("", "ㄱ", 0, 1))
        assertNull(HanjaConversion.target("", "한".repeat(17), 0, 17))
        assertEquals(16, HanjaConversion.target("한".repeat(20), "", 20, 20)!!.text.length)
    }
}
