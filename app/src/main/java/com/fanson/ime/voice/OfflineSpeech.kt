package com.fanson.ime.voice

import android.content.Context
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.security.MessageDigest

/** Confined to the voice executor. The private copy contains only public model data. */
internal class OfflineSpeech(private val context: Context, private val language: SpeechLanguage) : AutoCloseable {
    private var model: Model? = null

    private fun prepare(): File {
        val assets = context.assets
        val hashes = assets.open("data_info.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONObject("assets")
        }
        val prefix = language.model + "/"
        val dir = File(context.noBackupFilesDir, language.model)
        val paths = hashes.keys().asSequence().filter { it.startsWith(prefix) }.toList()
        check(paths.isNotEmpty())
        for (path in paths) {
            val target = File(dir, path.removePrefix(prefix))
            val expected = hashes.getString(path)
            if (target.isFile && digest(target) == expected) continue
            target.parentFile!!.mkdirs()
            val tmp = File(target.path + ".part")
            assets.open(path).use { source -> tmp.outputStream().use { source.copyTo(it) } }
            check(digest(tmp) == expected && tmp.renameTo(target))
        }
        return dir
    }

    private fun digest(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    fun open(): Decoder {
        LibVosk.vosk_set_log_level(-1)
        val loaded = model ?: Model(prepare().absolutePath).also { model = it }
        return Decoder(Recognizer(loaded, language.sampleRate.toFloat()), Dictation(language))
    }

    override fun close() {
        model?.close()
        model = null
    }
}

internal class Decoder(private val recognizer: Recognizer, private val text: Dictation) : AutoCloseable {
    fun feed(samples: ShortArray, count: Int): String {
        val stable = recognizer.acceptWaveForm(samples, count)
        val raw = if (stable) recognizer.result else recognizer.partialResult
        return text.update(JSONObject(raw).getString(if (stable) "text" else "partial"), stable)
    }

    fun finish() = text.update(JSONObject(recognizer.finalResult).getString("text"), true)
    override fun close() = recognizer.close()
}
