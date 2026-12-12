package com.fanson.ime.handwriting

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingRecognizerTest {
    private val across = listOf(InkPoint(.15f, .48f), InkPoint(.85f, .48f))
    private val down = listOf(InkPoint(.51f, .12f), InkPoint(.51f, .82f))
    private val lower = listOf(InkPoint(.1f, .9f), InkPoint(.9f, .9f))

    private fun recognizer(entries: Map<String, List<List<InkPoint>>>): HandwritingRecognizer {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { bytes ->
            bytes.writeInt(0x46494d31)
            bytes.writeUTF("Synthetic test fixtures")
            bytes.writeInt(entries.size)
            for ((character, strokes) in entries) {
                bytes.writeInt(character.codePointAt(0))
                bytes.writeByte(strokes.size)
                for (stroke in strokes) InkStroke.sample(stroke).coordinates.forEach { bytes.writeByte((it * 255).toInt()) }
            }
        }
        return HandwritingRecognizer.read(output.toByteArray().inputStream())
    }

    @Test fun firstStrokeSuggestsBothCompleteAndUnfinishedGlyphs() {
        val engine = recognizer(mapOf("一" to listOf(across), "十" to listOf(across, down), "工" to listOf(across, down, lower)))
        assertEquals(listOf("一", "十", "工"), engine.recognize(listOf(InkStroke.sample(across))))
        assertEquals("十", engine.recognize(listOf(across, down).map(InkStroke::sample)).first())
        assertEquals("工", engine.recognize(listOf(across, down, lower).map(InkStroke::sample)).first())
    }

    @Test fun shiftedScaledInkAndAdjacentStrokeSwapAreRecognized() {
        val engine = recognizer(mapOf("十" to listOf(across, down), "二" to listOf(across, lower)))
        val ink = listOf(down, across).map { stroke ->
            InkStroke.sample(stroke.map { point -> InkPoint(.2f + point.x * .4f, .1f + point.y * .4f) })
        }
        assertEquals("十", engine.recognize(ink).first())
    }

    @Test fun repeatedShapesHaveBoundedResultsAndEmptyInkReturnsNothing() {
        val engine = recognizer((0 until 200).associate { i -> String(Character.toChars(0x4e00 + i)) to listOf(across) })
        assertTrue(engine.recognize(emptyList()).isEmpty())
        assertEquals(64, engine.recognize(listOf(InkStroke.sample(across))).size)
    }
}
