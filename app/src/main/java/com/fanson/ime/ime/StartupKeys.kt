package com.fanson.ime.ime

/** Main-thread, single-session buffer. An expired or overflowing batch must be cancelled as a whole. */
internal class StartupKeys {
    companion object {
        const val TIMEOUT_MS = 500L
        private const val LIMIT = 8
    }

    private val keys = CharArray(LIMIT)
    private var count = 0
    private var started = 0L

    fun expired(now: Long) = count > 0 && now - started >= TIMEOUT_MS

    fun offer(key: Char, now: Long): Boolean {
        if (key !in 'a'..'z' && key != ' ' || count == LIMIT || expired(now)) return false
        if (count == 0) started = now
        keys[count++] = key
        return true
    }

    fun take(): CharArray = keys.copyOf(count).also { clear() }

    fun clear(): Boolean {
        val hadKeys = count > 0
        keys.fill('\u0000')
        count = 0
        return hadKeys
    }
}
