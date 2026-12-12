package com.fanson.ime

import android.app.Instrumentation
import android.os.ParcelFileDescriptor
import android.widget.Button
import com.fanson.ime.keyboard.Palette
import com.fanson.ime.keyboard.Ui
import com.fanson.ime.voice.OfflineSpeech
import com.fanson.ime.voice.VoicePanel
import com.fanson.ime.voice.mandarin
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object VoiceChecks {
    fun run(test: Instrumentation, sample: Boolean): List<String> {
        val passed = mutableListOf<String>()
        val context = test.targetContext
        var sentence = "今天天气很好我们一起去公园"
        OfflineSpeech(context, mandarin).use { speech ->
            speech.open().use { decoder ->
                decoder.feed(ShortArray(1600), 1600)
                check(decoder.finish().isBlank())
                passed += "voice_offline_model_silence"
            }
            if (sample) {
                val fd = test.uiAutomation.executeShellCommand("cat /data/local/tmp/fanson-synthetic-cn.pcm")
                val bytes = ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
                check(bytes.size in 32000..640000)
                val audio = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                speech.open().use { decoder ->
                    val block = ShortArray(1600)
                    while (audio.hasRemaining()) {
                        val n = minOf(audio.remaining(), block.size)
                        audio.get(block, 0, n)
                        decoder.feed(block, n)
                    }
                    sentence = decoder.finish()
                    check(sentence.contains("天气") && sentence.contains("公园") && !sentence.contains(" "))
                    passed += "voice_synthetic_mandarin_both_clauses"
                }
            }
        }
        var result: Result<Unit>? = null
        test.runOnMainSync {
            result = runCatching {
                val ui = Ui(context, Palette.of(context, "system"))
                val root = ui.column()
                val commits = mutableListOf<String>()
                val panel = VoicePanel(ui, root, {}) { commits.add(it) }
                panel.listening {}
                panel.preview("今天", 100, 0)
                panel.review(sentence)
                check(commits.isEmpty())
                val buttons = arrayListOf<android.view.View>()
                root.findViewsWithText(buttons, "确认上屏", android.view.View.FIND_VIEWS_WITH_TEXT)
                (buttons.single() as Button).performClick()
                check(commits == listOf(sentence))
            }
        }
        checkNotNull(result).getOrThrow()
        passed += "voice_preview_then_single_commit"
        return passed
    }
}
