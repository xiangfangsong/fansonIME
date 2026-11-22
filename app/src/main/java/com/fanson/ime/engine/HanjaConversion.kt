package com.fanson.ime.engine

/** Immutable editor anchor. All offsets are UTF-16, as required by InputConnection. */
data class HanjaTarget(val text: String, val start: Int, val end: Int, val selected: Boolean) {
    fun suffix(reading: String) = copy(text = reading, start = end - reading.length)
}

data class HanjaMatch(val reading: String, val candidates: List<Candidate>)

fun interface HanjaLexicon {
    fun lookup(reading: String): List<Candidate>
}

/** No Android dependencies and no Korean composing state. */
object HanjaConversion {
    const val MAX_SYLLABLES = 16
    fun hangul(text: String) = text.isNotEmpty() && text.all { it in '\uAC00'..'\uD7A3' }

    fun target(before: String, selection: String, start: Int, end: Int): HanjaTarget? {
        if (start < 0 || end < start) return null
        if (start != end) return selection.takeIf {
            it.length == end - start && it.length <= MAX_SYLLABLES && hangul(it)
        }?.let { HanjaTarget(it, start, end, true) }
        val text = before.takeLast(MAX_SYLLABLES).takeLastWhile { it in '\uAC00'..'\uD7A3' }
        return text.takeIf { it.isNotEmpty() && start >= it.length }?.let { HanjaTarget(it, start - it.length, end, false) }
    }

    fun query(target: HanjaTarget, lexicon: HanjaLexicon): HanjaMatch? {
        val readings = if (target.selected) listOf(target.text) else target.text.indices.map { target.text.substring(it) }
        for (reading in readings) {
            val candidates = lexicon.lookup(reading)
            if (candidates.isNotEmpty()) return HanjaMatch(reading, candidates)
        }
        return null
    }
}
