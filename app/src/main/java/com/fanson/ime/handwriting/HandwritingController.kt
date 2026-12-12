package com.fanson.ime.handwriting

import android.content.Context
import android.os.Handler
import com.fanson.ime.data.PronunciationRepository
import com.fanson.ime.engine.Candidate
import java.util.concurrent.Executors
import java.util.concurrent.Future

enum class HandwritingOutput(val label: String) {
    ORIGINAL("原字"), SIMPLIFIED("简体"), TRADITIONAL("繁體");

    companion object {
        fun fromPreference(value: String) = entries.firstOrNull { it.name == value } ?: ORIGINAL
    }
}

/** Main-thread pen session with a private, latest-request-only recognition worker. */
class HandwritingController(
    private val context: Context,
    private val main: Handler,
    private val changed: () -> Unit
) : AutoCloseable {
    private val worker = Executors.newSingleThreadExecutor()
    private var assets: HandwritingAssets? = null // worker-confined
    private var pending: Future<*>? = null
    private var revision = 0L
    private var writing = false
    private var closed = false
    private val pen = mutableListOf<List<InkPoint>>()
    private val samples = mutableListOf<InkStroke>()
    val strokes: List<List<InkPoint>> get() = pen
    val hasInk: Boolean get() = writing || pen.isNotEmpty()
    var isPending = false
        private set
    var failed = false
        private set
    var output = HandwritingOutput.ORIGINAL
        private set
    var candidates = emptyList<Candidate>()
        private set

    fun startStroke(): Boolean {
        if (closed || pen.size >= HandwritingRecognizer.MAX_STROKES) return false
        writing = true
        invalidate()
        changed()
        return true
    }

    fun finishStroke(points: List<InkPoint>) {
        if (!writing) return
        writing = false
        pen.add(points)
        samples.add(InkStroke.sample(points))
        recognize()
    }

    fun cancelStroke() {
        if (!writing) return
        writing = false
        recognize()
    }

    fun undo() {
        if (pen.isEmpty()) return
        writing = false
        pen.removeAt(pen.lastIndex)
        samples.removeAt(samples.lastIndex)
        recognize()
    }

    fun clear(notify: Boolean = true) {
        val hadInk = hasInk
        writing = false
        pen.clear()
        samples.clear()
        invalidate()
        if (notify && hadInk) changed()
    }

    fun setOutput(next: HandwritingOutput) {
        if (output == next) return
        output = next
        if (!writing && hasInk) recognize()
    }

    fun select(candidate: Candidate, commit: (String) -> Boolean) {
        if (candidate in candidates && commit(candidate.text)) clear()
    }

    private fun invalidate() {
        revision++
        pending?.cancel(false)
        pending = null
        candidates = emptyList()
        isPending = false
        failed = false
    }

    private fun recognize() {
        invalidate()
        if (samples.isNotEmpty() && !closed) {
            val snapshot = samples.toList()
            val token = revision
            val mode = output
            isPending = true
            pending = worker.submit {
                val result = try {
                    val data = assets ?: HandwritingAssets(context).also { assets = it }
                    data.candidates(snapshot, mode, token)
                } catch (_: Exception) {
                    null
                }
                main.post {
                    if (!closed && token == revision) {
                        candidates = result.orEmpty()
                        failed = result == null
                        isPending = false
                        changed()
                    }
                }
            }
        }
        changed()
    }

    override fun close() {
        closed = true
        clear(notify = false)
        worker.execute { assets?.close() }
        worker.shutdown()
    }
}

private class HandwritingAssets(context: Context) : AutoCloseable {
    private val recognizer = context.assets.open("handwriting.bin").use(HandwritingRecognizer::read)
    private val mappings = context.assets.open("handwriting-scripts.tsv").bufferedReader().useLines { lines ->
        lines.map { it.split('\t') }.groupBy { HandwritingOutput.valueOf(it[0]) }
            .mapValues { (_, entries) -> entries.associate { it[1] to it[2].split(' ') } }
    }
    private val pronunciation = try { PronunciationRepository(context) } catch (_: Exception) { null }

    fun candidates(strokes: List<InkStroke>, output: HandwritingOutput, revision: Long): List<Candidate> {
        val mapping = mappings[output].orEmpty()
        return recognizer.recognize(strokes).asSequence().flatMap { mapping[it] ?: listOf(it) }
            .distinct().take(24).map { text ->
                val reading = try { pronunciation?.reading(text) } catch (_: Exception) { null }
                Candidate(text, revision.toString(), reading = reading ?: "暂无读音")
            }.toList()
    }

    override fun close() { pronunciation?.close() }
}
