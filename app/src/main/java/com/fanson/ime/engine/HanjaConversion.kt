package com.fanson.ime.engine

/** Immutable editor anchor. All offsets are UTF-16, as required by InputConnection. */
enum class HanjaDirection(val outputLabel: String) {
    HANGUL_TO_HANJA("汉字"), HANJA_TO_HANGUL("韩文")
}

data class HanjaTarget(val text: String, val start: Int, val end: Int, val selected: Boolean,
                       val direction: HanjaDirection = HanjaDirection.HANGUL_TO_HANJA) {
    fun suffix(source: String) = copy(text = source, start = end - source.length)
}

data class HanjaMatch(val source: String, val candidates: List<Candidate>)

fun interface HanjaLexicon {
    fun lookup(reading: String): List<Candidate>
    fun reverse(text: String): List<Candidate> = emptyList()
}

/** No Android dependencies and no Korean composing state. */
object HanjaConversion {
    const val MAX_SYLLABLES = 16
    const val MAX_UTF16 = MAX_SYLLABLES * 2
    fun hangul(text: String) = text.isNotEmpty() && text.all { it in '\uAC00'..'\uD7A3' }
    private fun direction(cp: Int): HanjaDirection? = when {
        cp in 0xAC00..0xD7A3 -> HanjaDirection.HANGUL_TO_HANJA
        cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF || cp in 0xF900..0xFAFF || cp in 0x20000..0x323AF -> HanjaDirection.HANJA_TO_HANGUL
        else -> null
    }
    fun hanja(text: String) = text.isNotEmpty() && kind(text) == HanjaDirection.HANJA_TO_HANGUL
    fun kind(text: String): HanjaDirection? {
        if (text.isEmpty()) return null
        val expected = direction(text.codePointAt(0)) ?: return null
        var offset = 0
        while (offset < text.length) {
            val cp = text.codePointAt(offset)
            if (direction(cp) != expected) return null
            offset += Character.charCount(cp)
        }
        return expected
    }

    fun target(before: String, selection: String, start: Int, end: Int): HanjaTarget? {
        if (start < 0 || end < start) return null
        if (start != end) {
            val kind = kind(selection) ?: return null
            return selection.takeIf {
                it.length == end - start && it.codePointCount(0, it.length) <= MAX_SYLLABLES
            }?.let { HanjaTarget(it, start, end, true, kind) }
        }
        if (before.isEmpty()) return null
        val kind = direction(before.codePointBefore(before.length)) ?: return null
        var offset = before.length
        var count = 0
        while (offset > 0 && count < MAX_SYLLABLES) {
            val cp = before.codePointBefore(offset)
            if (direction(cp) != kind) break
            offset -= Character.charCount(cp); count++
        }
        val text = before.substring(offset)
        return text.takeIf { start >= it.length }?.let { HanjaTarget(it, start - it.length, end, false, kind) }
    }

    fun query(target: HanjaTarget, lexicon: HanjaLexicon): HanjaMatch? {
        var offset = 0
        while (offset < target.text.length) {
            val source = target.text.substring(offset)
            val candidates = if (target.direction == HanjaDirection.HANGUL_TO_HANJA) lexicon.lookup(source) else lexicon.reverse(source)
            if (candidates.isNotEmpty()) return HanjaMatch(source, candidates)
            if (target.selected) break
            offset += Character.charCount(target.text.codePointAt(offset))
        }
        return null
    }
}
