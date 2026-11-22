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
        assertEquals("한자", match.source)
        assertEquals(HanjaTarget("한자", 7, 9, false), target.suffix(match.source))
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

    @Test fun directionFollowsTargetAndStopsAtMixedScriptBoundary() {
        assertEquals(HanjaDirection.HANJA_TO_HANGUL, HanjaConversion.target("한漢字", "", 3, 3)!!.direction)
        assertEquals("漢字", HanjaConversion.target("한漢字", "", 3, 3)!!.text)
        assertEquals(HanjaDirection.HANGUL_TO_HANJA, HanjaConversion.target("漢字한자", "", 4, 4)!!.direction)
        assertNull(HanjaConversion.target("", "한漢", 0, 2))
        assertTrue(HanjaConversion.hanja("樂"))
    }

    @Test fun reverseUsesOriginalSourceAndLongestWordWithoutCallingForward() {
        val target = HanjaConversion.target("앞 银行", "", 5, 5)!!
        val lexicon = object : HanjaLexicon {
            override fun lookup(reading: String): List<Candidate> = error("Reverse must not use the forward lookup")
            override fun reverse(text: String) = if (text == "银行") listOf(Candidate("은행", text)) else emptyList()
        }
        val result = HanjaConversion.query(target, lexicon)!!
        assertEquals("银行", result.source)
        assertEquals("은행", result.candidates.single().text)
        assertEquals(HanjaTarget("银行", 3, 5, false, HanjaDirection.HANJA_TO_HANGUL), target.suffix(result.source))
    }

    @Test fun reverseSelectedWholeTextDoesNotSilentlyReplaceItsSuffix() {
        val selected = HanjaConversion.target("", "甲漢字", 0, 3)!!
        val lexicon = object : HanjaLexicon {
            override fun lookup(reading: String) = emptyList<Candidate>()
            override fun reverse(text: String) = if (text == "漢字") listOf(Candidate("한자", text)) else emptyList()
        }
        assertNull(HanjaConversion.query(selected, lexicon))
        val unselected = HanjaConversion.target("甲漢字", "", 3, 3)!!
        assertEquals("漢字", HanjaConversion.query(unselected, lexicon)!!.source)
    }

    @Test fun supplementaryHanLimitsUseCodePointsAndUtf16Offsets() {
        val astral = "\uD840\uDC00"
        val target = HanjaConversion.target(astral.repeat(17), "", 34, 34)!!
        assertEquals(astral.repeat(16), target.text)
        assertEquals(2, target.start)
        assertNotNull(HanjaConversion.target("", astral.repeat(16), 2, 34))
        assertNull(HanjaConversion.target("", astral.repeat(17), 0, 34))
        assertNull(HanjaConversion.target("\uD840", "", 1, 1))
        assertNull(HanjaConversion.target("\uDC00", "", 1, 1))
        assertNull(HanjaConversion.target("", "漢\uFE00", 0, 2))
    }

    @Test fun reverseSuffixLookupNeverStartsInsideSurrogatePair() {
        val astral = "\uD840\uDC00"
        val target = HanjaConversion.target(astral + "漢", "", 3, 3)!!
        val queries = mutableListOf<String>()
        val lexicon = object : HanjaLexicon {
            override fun lookup(reading: String) = emptyList<Candidate>()
            override fun reverse(text: String): List<Candidate> { queries += text; return emptyList() }
        }
        assertNull(HanjaConversion.query(target, lexicon))
        assertEquals(listOf(astral + "漢", "漢"), queries)
    }
}
