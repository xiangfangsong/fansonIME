package com.fanson.ime.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.Executors
import kotlin.math.abs

internal class VoiceController(private val context: Context, language: SpeechLanguage = mandarin) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val speech = OfflineSpeech(context, language)
    private val rate = language.sampleRate
    private var current: Take? = null
    private val unload = Runnable { worker.execute { speech.close() } }

    private class Take {
        @Volatile var cancelled = false
        @Volatile var stop = false
    }

    val active get() = current != null

    fun cancel() {
        current?.cancelled = true
        current = null
        main.removeCallbacks(unload)
        if (!worker.isShutdown) main.postDelayed(unload, 30000)
    }

    fun close() {
        cancel()
        main.removeCallbacks(unload)
        worker.execute { speech.close() }
        worker.shutdown()
    }

    fun start(panel: VoicePanel) {
        cancel()
        main.removeCallbacks(unload)
        val take = Take()
        current = take
        fun publish(action: () -> Unit) {
            main.post { if (current === take) action() }
        }
        worker.execute {
            var failure = "离线模型加载失败，请检查可用空间"
            try {
                if (take.cancelled) return@execute
                speech.open().use { decoder ->
                    if (take.cancelled) return@execute
                    failure = "无法录音，请检查麦克风权限或占用情况"
                    capture(take, { publish { panel.listening { take.stop = true } } }) { pcm, count, peak, seconds ->
                        val preview = decoder.feed(pcm, count)
                        publish { panel.preview(preview, peak, seconds) }
                    }
                    if (!take.cancelled) {
                        val sentence = decoder.finish()
                        publish { panel.review(sentence) }
                    }
                }
            } catch (_: Exception) {
                publish { panel.failure(failure) }
            } catch (_: LinkageError) {
                publish { panel.failure("当前设备无法加载离线识别引擎") }
            }
        }
    }

    private fun capture(take: Take, started: () -> Unit, frame: (ShortArray, Int, Int, Int) -> Unit) {
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val channel = AudioFormat.CHANNEL_IN_MONO
        val format = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(rate, channel, format)
        check(minimum > 0)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, channel, format, maxOf(rate * 2, minimum))
        try {
            if (take.cancelled) return
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            started()
            val start = SystemClock.elapsedRealtime()
            val pcm = ShortArray(rate / 10)
            while (!take.cancelled && !take.stop) {
                val elapsed = SystemClock.elapsedRealtime() - start
                if (elapsed >= 60000) break
                val n = mic.read(pcm, 0, pcm.size)
                check(n > 0)
                if (take.cancelled) break
                var peak = 0
                for (i in 0 until n) peak = maxOf(peak, abs(pcm[i].toInt()))
                frame(pcm, n, peak, (elapsed / 1000).toInt())
            }
        } finally {
            mic.release()
        }
    }
}
