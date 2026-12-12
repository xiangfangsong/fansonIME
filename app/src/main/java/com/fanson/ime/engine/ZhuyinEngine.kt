package com.fanson.ime.engine

/** marks has one position per symbol. 0 means a syllable continues, 1..5 end it. */
internal data class ZhuyinQuery(val symbols: String, val marks: String) {
    companion object {
        const val TONES = "ˉˊˇˋ˙"
        fun parse(input: String): ZhuyinQuery {
            val symbols = StringBuilder()
            val marks = StringBuilder()
            for (ch in input) {
                val tone = TONES.indexOf(ch)
                if (tone < 0) {
                    symbols.append(ch)
                    marks.append('?')
                } else if (marks.isNotEmpty()) marks[marks.lastIndex] = '1' + tone
            }
            return ZhuyinQuery(symbols.toString(), marks.toString())
        }

        fun reading(symbols: String, marks: String) = buildString {
            var start = 0
            for (i in marks.indices) {
                if (marks[i] == '0') continue
                if (start > 0) append(' ')
                if (marks[i] == '5') append('˙')
                append(symbols, start, i + 1)
                if (marks[i] in '2'..'4') append(TONES[marks[i] - '1'])
                start = i + 1
            }
        }
    }
}

internal class ZhuyinEngine(
    private val lookup: (ZhuyinQuery) -> List<Candidate>,
    private val traditional: TraditionalConverter,
    private val simplified: TraditionalConverter
) : InputEngine {
    override var code = ""
        private set
    override var candidates = emptyList<Candidate>()
        private set
    var traditionalMode = true
        set(value) { if (value != field) { field = value; refresh() } }

    private fun refresh() {
        if (code.isEmpty()) return reset()
        val source = lookup(ZhuyinQuery.parse(code))
        val converter = if (traditionalMode) traditional else simplified
        candidates = converter.candidates(source).flatMap {
            if (traditionalMode && it.text.contains("臺灣"))
                listOf(it.copy(text = it.text.replace("臺灣", "台灣")), it)
            else listOf(it)
        }.distinctBy { it.text }
    }

    override fun reset() { code = ""; candidates = emptyList() }

    override fun letter(char: Char): EngineResult {
        if (char in ZhuyinQuery.TONES) {
            if (code.isEmpty()) return EngineResult(hint = "请先输入注音")
            if (code.last() in ZhuyinQuery.TONES) code = code.dropLast(1)
        } else if (char !in 'ㄅ'..'ㄩ') return EngineResult()
        if (code.length >= 32) return EngineResult(hint = "请先选词或清空")
        code += char
        refresh()
        return EngineResult()
    }

    override fun select(index: Int): EngineResult {
        val selected = candidates.getOrNull(index) ?: return EngineResult()
        reset()
        return EngineResult(listOf(selected.text))
    }

    override fun backspace(): Boolean {
        if (code.isEmpty()) return false
        code = code.dropLast(1)
        refresh()
        return true
    }

    override fun space() = if (code.isEmpty()) EngineResult(listOf(" ")) else letter('ˉ')
    override fun resolve() = EngineResult(hint = if (code.isEmpty()) null else "请点选候选或按回车清空")
    override fun enter(): EngineResult { reset(); return EngineResult() }
    override fun punctuation(text: String) = if (code.isEmpty()) EngineResult(listOf(text)) else resolve()
}
