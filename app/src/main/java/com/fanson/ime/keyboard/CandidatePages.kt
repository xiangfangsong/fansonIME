package com.fanson.ime.keyboard

/** Visibility window over an immutable result, not a truncation of the dictionary. */
class CandidatePages(val total: Int, val columns: Int, private val batch: Int = 40) {
    init { require(total >= 0 && columns > 0 && batch > 0) }
    var loaded = minOf(total, batch)
        private set
    val rows get() = ((loaded.toLong() + columns - 1) / columns).toInt()
    val hasMore get() = loaded < total
    fun append(): Boolean {
        if (!hasMore) return false
        loaded = minOf(total.toLong(), loaded.toLong() + batch).toInt()
        return true
    }
    fun index(row: Int, column: Int): Int? {
        if (row < 0 || column !in 0 until columns) return null
        val index = row.toLong() * columns + column
        return index.takeIf { it < loaded }?.toInt()
    }
}
