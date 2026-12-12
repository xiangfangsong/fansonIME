package com.fanson.ime.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationTest {
    @Test fun pausesPreserveEarlierClausesAndReplaceHypotheses() {
        val text = Dictation(mandarin)
        assertEquals("今天下", text.update("今天 下", false))
        assertEquals("今天天气好", text.update("今天 天气 好", true))
        assertEquals("今天天气好我们", text.update("我们", false))
        assertEquals("今天天气好我们去公园", text.update("我们 去 公园", true))
        assertEquals("今天天气好我们去公园", text.update("", true))
    }

    @Test fun silenceAndDeliberateRepetition() {
        val text = Dictation(mandarin)
        assertEquals("", text.update(" ", true))
        text.update("走", true)
        assertEquals("走走", text.update("走", true))
    }

    @Test fun languageControlsWordSpacing() {
        val text = Dictation(SpeechLanguage("fixture", 16000, " ") { it.trim() })
        text.update("see you", true)
        assertEquals("see you tomorrow", text.update("tomorrow", true))
    }
}
