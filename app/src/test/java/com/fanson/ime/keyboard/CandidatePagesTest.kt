package com.fanson.ime.keyboard

import org.junit.Assert.*
import org.junit.Test

class CandidatePagesTest {
    @Test fun emptyAndShortResultsHaveNoSecondPage() {
        val empty = CandidatePages(0, 3)
        assertEquals(0, empty.rows); assertFalse(empty.append()); assertNull(empty.index(0, 0))
        val short = CandidatePages(17, 3)
        assertEquals(17, short.loaded); assertEquals(6, short.rows)
        assertEquals(16, short.index(5, 1)); assertNull(short.index(5, 2)); assertFalse(short.append())
    }
    @Test fun incompleteLastRowIsFilledWhenTheNextFortyBecomeAvailable() {
        val pages = CandidatePages(604, 3)
        assertEquals(40, pages.loaded); assertEquals(14, pages.rows)
        assertEquals(39, pages.index(13, 0)); assertNull(pages.index(13, 1))
        assertTrue(pages.append())
        assertEquals(80, pages.loaded); assertEquals(27, pages.rows)
        assertEquals(40, pages.index(13, 1)); assertEquals(41, pages.index(13, 2))
        assertEquals(79, pages.index(26, 1)); assertNull(pages.index(26, 2))
    }
    @Test fun everyCandidateIncludingTheFinalRareCharacterIsReachableExactlyInOrder() {
        val pages = CandidatePages(604, 3)
        while (pages.hasMore) assertTrue(pages.append())
        val indices = (0 until pages.rows).flatMap { row -> (0 until 3).mapNotNull { pages.index(row, it) } }
        assertEquals((0 until 604).toList(), indices)
        assertFalse(pages.append()); assertEquals(604, pages.loaded)
        assertNull(pages.index(-1, 0)); assertNull(pages.index(0, -1)); assertNull(pages.index(0, 3))
    }
    @Test fun readingModeKeepsTwoColumnsAndPartialFinalPage() {
        val pages = CandidatePages(81, 2)
        assertEquals(20, pages.rows); pages.append(); assertEquals(40, pages.rows)
        pages.append(); assertEquals(41, pages.rows)
        assertEquals(80, pages.index(40, 0)); assertNull(pages.index(40, 1))
    }
}
