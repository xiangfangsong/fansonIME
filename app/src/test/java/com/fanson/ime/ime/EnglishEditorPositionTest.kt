package com.fanson.ime.ime

import org.junit.Assert.*
import org.junit.Test

class EnglishEditorPositionTest {
    @Test fun composingReplacementAndCandidateLengthTrackTheirActualAnchor() {
        val position = EnglishEditorPosition()
        position.reset(5, 5); position.compose(1); position.compose(3)
        assertTrue(position.matches(8, 8)); position.commit(5)
        assertTrue(position.matches(10, 10)); position.commit(1); position.compose(2)
        assertTrue(position.matches(13, 13)); assertFalse(position.matches(12, 12))
    }
    @Test fun selectionReplacementFinishAndDeleteDoNotReuseAnOldComposingAnchor() {
        val position = EnglishEditorPosition()
        position.reset(8, 2); position.compose(3); position.finishComposing(); position.commit(1)
        assertTrue(position.matches(6, 6)); position.deleteBefore(2); assertTrue(position.matches(4, 4))
        position.reset(1, 4); position.commit(0); assertTrue(position.matches(1, 1))
        position.reset(1, 1); position.compose(1); position.compose(0); position.commit(2)
        assertTrue(position.matches(3, 3))
    }
    @Test fun unknownEditorOffsetsRemainUnknownUntilReconciled() {
        val position = EnglishEditorPosition()
        position.reset(-1, -1); position.compose(5); position.commit(4); position.deleteBefore(1)
        assertFalse(position.matches(8, 8)); position.reset(8, 8); assertTrue(position.matches(8, 8))
    }
    @Test fun missingSurroundingOffsetCanAnchorTheFirstLetterAndReplaceTheWholeWord() {
        val position = EnglishEditorPosition()
        position.reset(-1, -1); position.compose(1)
        assertTrue(position.adoptUnknownComposing(6, 6, 5, 6, 1))
        position.compose(2); assertTrue(position.matches(7, 7))
        position.compose(5); assertTrue(position.matches(10, 10))
        position.commit(7); assertTrue(position.matches(12, 12))
    }
    @Test fun unknownPositionDoesNotAdoptNavigationSelectionOrStaleWordSpans() {
        val position = EnglishEditorPosition()
        position.reset(-1, -1)
        assertFalse(position.adoptUnknownComposing(5, 5, 5, 6, 1))
        assertFalse(position.adoptUnknownComposing(5, 6, 5, 6, 1))
        assertFalse(position.adoptUnknownComposing(6, 6, -1, -1, 1))
        assertFalse(position.adoptUnknownComposing(6, 6, 5, 6, 2))
        assertFalse(position.adoptUnknownComposing(6, 6, 6, 6, 0))
        assertFalse(position.matches(6, 6))
    }
    @Test fun composingSpanCannotOverrideAnAlreadyKnownCursorPrediction() {
        val position = EnglishEditorPosition()
        position.reset(5, 5); position.compose(2)
        assertFalse(position.adoptUnknownComposing(9, 9, 7, 9, 2))
        assertTrue(position.matches(7, 7))
    }
}
