package com.fanson.ime.handwriting

import java.io.DataInputStream
import java.io.InputStream
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class InkPoint(val x: Float, val y: Float)

/** A small fixed set of samples at equal distances along a pen trace. */
internal class InkStroke private constructor(val coordinates: FloatArray) {
    companion object {
        const val SAMPLES = 5

        fun sample(points: List<InkPoint>): InkStroke {
            val distances = FloatArray(points.size)
            for (i in 1 until points.size) {
                distances[i] = distances[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
            }
            var end = 0
            val coordinates = FloatArray(SAMPLES * 2)
            for (i in 0 until SAMPLES) {
                val target = distances.last() * i / (SAMPLES - 1)
                while (end < points.lastIndex && distances[end] < target) end++
                val start = (end - 1).coerceAtLeast(0)
                val length = distances[end] - distances[start]
                val fraction = if (length > 0) (target - distances[start]) / length else 0f
                coordinates[i * 2] = points[start].x + (points[end].x - points[start].x) * fraction
                coordinates[i * 2 + 1] = points[start].y + (points[end].y - points[start].y) * fraction
            }
            return InkStroke(coordinates)
        }

        fun read(input: DataInputStream) = InkStroke(FloatArray(SAMPLES * 2) { input.readUnsignedByte() / 255f })
    }
}

private class InkBounds(val x: Float, val y: Float, val scale: Float) {
    companion object {
        fun prefixes(strokes: List<InkStroke>): List<InkBounds> {
            var left = Float.POSITIVE_INFINITY
            var top = Float.POSITIVE_INFINITY
            var right = Float.NEGATIVE_INFINITY
            var bottom = Float.NEGATIVE_INFINITY
            return strokes.map { stroke ->
                val points = stroke.coordinates
                for (i in points.indices step 2) {
                    left = min(left, points[i]); right = max(right, points[i])
                    top = min(top, points[i + 1]); bottom = max(bottom, points[i + 1])
                }
                InkBounds((left + right) / 2, (top + bottom) / 2, 1f / max(0.025f, max(right - left, bottom - top)))
            }
        }
    }

    fun normalize(stroke: InkStroke): FloatArray = FloatArray(stroke.coordinates.size) { i ->
        (stroke.coordinates[i] - if (i % 2 == 0) x else y) * scale
    }
}

/** Matches finished characters and prefixes of longer characters using local geometry. */
internal class HandwritingRecognizer private constructor(private val glyphs: List<Glyph>) {
    private class Glyph(val text: String, val strokes: List<InkStroke>) {
        val bounds = InkBounds.prefixes(strokes)
    }
    private data class Match(val glyph: Glyph, val score: Float)
    private val rank = compareBy<Match> { it.score }.thenBy { it.glyph.strokes.size }.thenBy { it.glyph.text }

    fun recognize(ink: List<InkStroke>): List<String> {
        if (ink.isEmpty()) return emptyList()
        val count = ink.size
        val bounds = InkBounds.prefixes(ink).last()
        val normalized = ink.map(bounds::normalize)
        val best = PriorityQueue(MAX_MATCHES, rank.reversed())
        for (glyph in glyphs) {
            val size = glyph.strokes.size
            if (size < count - 1) continue
            val prefixCount = min(count, size)
            val prefix = glyph.bounds[prefixCount - 1]
            var total = 0f
            var adjustment = 0f
            var previous = 0f
            for (i in 0 until prefixCount) {
                val direct = distance(normalized[i], glyph.strokes[i], prefix)
                if (i > 0) {
                    val swap = distance(normalized[i], glyph.strokes[i - 1], prefix) +
                        distance(normalized[i - 1], glyph.strokes[i], prefix) + 0.12f - direct - previous
                    adjustment = min(adjustment, swap)
                }
                total += direct
                previous = direct
            }
            val remaining = size - count
            val lengthCost = if (remaining < 0) 0.20f else min(8, remaining) * 0.012f
            val score = (total + adjustment) / prefixCount + lengthCost
            if (score > 0.72f) continue
            val match = Match(glyph, score)
            if (best.size < MAX_MATCHES || rank.compare(match, best.peek()) < 0) {
                if (best.size == MAX_MATCHES) best.poll()
                best.add(match)
            }
        }
        return best.sortedWith(rank).map { it.glyph.text }
    }

    private fun distance(stroke: FloatArray, template: InkStroke, bounds: InkBounds): Float {
        val points = template.coordinates
        var sum = 0f
        for (i in points.indices step 2) {
            sum += abs(stroke[i] - (points[i] - bounds.x) * bounds.scale) +
                abs(stroke[i + 1] - (points[i + 1] - bounds.y) * bounds.scale)
        }
        return sum / InkStroke.SAMPLES
    }

    companion object {
        private const val MAX_MATCHES = 64
        const val MAX_STROKES = 48

        fun read(source: InputStream): HandwritingRecognizer = DataInputStream(source.buffered()).use { input ->
            require(input.readInt() == 0x46494d31)
            input.readUTF() // Provenance and change notice for the packaged derivatives.
            val count = input.readInt()
            require(count in 1..30_000)
            val glyphs = List(count) {
                val character = input.readInt()
                require(Character.isValidCodePoint(character))
                val strokes = input.readUnsignedByte()
                require(strokes in 1..MAX_STROKES)
                Glyph(String(Character.toChars(character)), List(strokes) { InkStroke.read(input) })
            }
            require(input.read() == -1)
            HandwritingRecognizer(glyphs)
        }
    }
}
