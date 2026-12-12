package com.fanson.ime.voice

internal data class SpeechLanguage(
    val model: String,
    val sampleRate: Int,
    val separator: String,
    val normalize: (String) -> String
)

internal val mandarin = SpeechLanguage("vosk-model-small-cn-0.22", 16000, "") {
    it.replace(Regex("\\s+"), "")
}

// Only endpoint results are stable. A partial hypothesis replaces the previous one.
internal class Dictation(private val language: SpeechLanguage) {
    private var complete = ""

    fun update(raw: String, stable: Boolean): String {
        val part = language.normalize(raw)
        val preview = when {
            part.isEmpty() -> complete
            complete.isEmpty() -> part
            else -> complete + language.separator + part
        }
        if (stable) complete = preview
        return preview
    }
}
