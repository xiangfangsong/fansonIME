package com.fanson.ime.handwriting

import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.EngineResult
import com.fanson.ime.engine.InputEngine

/** Literal host editing for shared panels and keys. Ink candidates are selected separately. */
object HandwritingEditorKeys : InputEngine {
    override val code = ""
    override val candidates = emptyList<Candidate>()
    override fun reset() = Unit
    override fun letter(char: Char) = punctuation(char.toString())
    override fun select(index: Int) = EngineResult()
    override fun space() = punctuation(" ")
    override fun resolve() = EngineResult()
    override fun enter() = EngineResult()
    override fun backspace() = false
    override fun punctuation(text: String) = EngineResult(commits = listOf(text))
}
