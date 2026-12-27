package com.fanson.ime.ime

import org.junit.Assert.*
import org.junit.Test

class StartupKeysTest {
    @Test fun orderedAndDrainedOnce() {
        val keys = StartupKeys()
        for (c in "tmwy z") assertTrue(keys.offer(c, 100))
        assertArrayEquals("tmwy z".toCharArray(), keys.take())
        assertTrue(keys.take().isEmpty())
    }

    @Test fun timeoutIsMeasuredFromFirstActionAndResetCancels() {
        val keys = StartupKeys()
        assertTrue(keys.offer('a', 100))
        assertTrue(keys.offer('b', 599))
        assertTrue(keys.expired(600))
        assertFalse(keys.offer('c', 600))
        assertTrue(keys.clear())
        assertTrue(keys.take().isEmpty())
        assertTrue(keys.offer('d', 700))
        assertFalse(keys.expired(701))
    }

    @Test fun neverAcceptsEditorActionsOrOverflow() {
        val keys = StartupKeys()
        assertFalse(keys.offer('\n', 0))
        repeat(8) { assertTrue(keys.offer('t', 0)) }
        assertFalse(keys.offer('t', 0))
        keys.clear()
        assertTrue(keys.take().isEmpty())
    }
}
