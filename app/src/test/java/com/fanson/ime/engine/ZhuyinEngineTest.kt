package com.fanson.ime.engine

import org.junit.Assert.*
import org.junit.Test

class ZhuyinEngineTest {
    private val engine = ZhuyinEngine({ q ->
        if (q.symbols == "ㄇㄚ") listOf(Candidate("妈", q.marks)) else emptyList()
    }, TraditionalConverter(mapOf("妈" to listOf("媽"))), TraditionalConverter(emptyMap()))

    @Test fun spaceMarksFirstToneAndOnlySelectionCommits() {
        assertEquals(listOf(" "), engine.space().commits)
        "ㄇㄚ".forEach { engine.letter(it) }
        assertTrue(engine.space().commits.isEmpty())
        engine.space()
        assertEquals("ㄇㄚˉ", engine.code)
        assertEquals("?1", engine.candidates.single().code)
        assertTrue(engine.resolve().commits.isEmpty())
        assertTrue(engine.punctuation("，").commits.isEmpty())
        assertEquals(listOf("媽"), engine.select(0).commits)
        assertEquals("", engine.code)
    }

    @Test fun replaceToneAndRecomputeScriptWithoutLosingCode() {
        "ㄇㄚˇˋ".forEach { engine.letter(it) }
        assertEquals("ㄇㄚˋ", engine.code)
        engine.traditionalMode = false
        assertEquals("妈", engine.candidates.single().text)
        assertTrue(engine.backspace())
        assertEquals("ㄇㄚ", engine.code)
        engine.letter('ㄅ')
        assertTrue(engine.candidates.isEmpty())
        assertTrue(engine.select(0).commits.isEmpty())
        assertEquals("ㄇㄚㄅ", engine.code)
        assertTrue(engine.enter().commits.isEmpty())
        assertFalse(engine.backspace())
    }

    @Test fun mixedTonesAreBoundToTheirOwnSyllable() {
        assertEquals(ZhuyinQuery("ㄓㄨㄥㄍㄨㄛ", "??1???"), ZhuyinQuery.parse("ㄓㄨㄥˉㄍㄨㄛ"))
        assertEquals("ㄋㄧˇ ㄏㄠˇ", ZhuyinQuery.reading("ㄋㄧㄏㄠ", "0303"))
        assertEquals("ㄇㄚ ˙ㄇㄚ", ZhuyinQuery.reading("ㄇㄚㄇㄚ", "0105"))
        engine.letter('ˇ')
        assertEquals("", engine.code)
    }
}
