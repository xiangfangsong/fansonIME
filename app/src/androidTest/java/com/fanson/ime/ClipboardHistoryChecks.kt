package com.fanson.ime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.fanson.ime.data.LocalStore
import java.io.File

/** Synthetic old database and clock, without changing Android's clock. */
object ClipboardHistoryChecks {
    fun run(context: Context): List<String> {
        val fixture = File.createTempFile("clipboard-v2-", ".db", context.cacheDir)
        try {
            val migratedAt = 1_800_000_000_000L
            val ttl = 15 * 60 * 1000L
            var now = migratedAt
            SQLiteDatabase.openOrCreateDatabase(fixture, null).use { old ->
                old.execSQL("CREATE TABLE clipboard_history(id INTEGER PRIMARY KEY AUTOINCREMENT,text TEXT NOT NULL UNIQUE)")
                old.execSQL("INSERT INTO clipboard_history VALUES(5,'旧条目'),(8,'上次复制')")
                old.execSQL("CREATE TABLE wubi_frequency(input_code TEXT NOT NULL,source_code TEXT NOT NULL,source_text TEXT NOT NULL,text TEXT NOT NULL,score REAL NOT NULL,updated_at INTEGER NOT NULL,custom INTEGER NOT NULL,PRIMARY KEY(input_code,source_code,source_text,text))")
                old.execSQL("INSERT INTO wubi_frequency VALUES('a','abcd','合成学习','合成学习',4,?,0)", arrayOf(now))
                old.version = 2
            }
            LocalStore(fixture) { now }.use { store ->
                check(store.clipboardHistory().map { it.id to it.text } == listOf(8L to "上次复制", 5L to "旧条目"))
                check(store.frequencyRecords().single().key.sourceText == "合成学习")
                now += ttl - 1
                store.purgeExpiredClipboardHistory()
                check(store.clipboardHistory().size == 2)
                store.recordClipboard("新复制", copiedAt = now)
                val copiedAt = now
                now++
                store.recordClipboard("旧条目", copiedAt = migratedAt)
                store.recordClipboard("新复制", copiedAt = copiedAt)
                store.recordClipboard("未知时间", copiedAt = 0)
                store.recordClipboard("未来时间", copiedAt = now + 1)
                store.purgeExpiredClipboardHistory()
                check(store.clipboardHistory().single().let { it.id == 9L && it.text == "新复制" })
                store.recordClipboard("新复制")
                check(store.clipboardHistory().single().id == 10L)
            }
            LocalStore(fixture) { now }.use { store ->
                check(store.clipboardHistory().single().text == "新复制")
                now += ttl
                store.purgeExpiredClipboardHistory()
                check(store.clipboardHistory().isEmpty())
                check(store.frequencyRecords().size == 1)
                store.recordClipboard("时钟回拨")
                now--
                store.purgeExpiredClipboardHistory()
                check(store.clipboardHistory().isEmpty())
            }
            SQLiteDatabase.openDatabase(fixture.path, null, SQLiteDatabase.OPEN_READONLY).use { actual ->
                check(actual.version == 3)
                check(actual.rawQuery("SELECT 1 FROM clipboard_history LIMIT 1", null).use { !it.moveToFirst() })
            }
            return listOf("clipboard_v2_migration_retains_history_and_frequency",
                "clipboard_expiry_boundary_recopy_clock_and_reopen")
        } finally {
            SQLiteDatabase.deleteDatabase(fixture)
        }
    }
}
