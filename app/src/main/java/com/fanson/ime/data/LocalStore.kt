package com.fanson.ime.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.fanson.ime.clipboard.CLIPBOARD_TTL_MILLIS
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.Lexicon
import com.fanson.ime.engine.FrequencyKey
import com.fanson.ime.engine.FrequencyRecord
import com.fanson.ime.engine.FrequencyBatch
import com.fanson.ime.emoji.EmojiUsage
import java.io.File

data class ClipboardEntry(val id: Long, val text: String)

/** Private no-backup storage, including the user's requested ten-item history. */
class LocalStore(file: File, private val now: () -> Long = System::currentTimeMillis) : AutoCloseable {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "personal.db"))
    companion object {
        private val schemaLock = Any()
    }
    private val db = SQLiteDatabase.openOrCreateDatabase(file, null)
    init {
        synchronized(schemaLock) {
            // Readers should not wait for a hidden-keyboard frequency write transaction.
            db.enableWriteAheadLogging()
            db.rawQuery("PRAGMA secure_delete=ON", null).use { it.moveToFirst() }
            db.beginTransaction()
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS preferences(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS phrases(code TEXT NOT NULL,text TEXT NOT NULL,PRIMARY KEY(code,text))")
                db.execSQL("CREATE TABLE IF NOT EXISTS clipboard_history(id INTEGER PRIMARY KEY AUTOINCREMENT,text TEXT NOT NULL UNIQUE)")
                db.execSQL("CREATE TABLE IF NOT EXISTS emoji_usage(text TEXT PRIMARY KEY,uses INTEGER NOT NULL,last_used INTEGER NOT NULL)")
                if (db.version < 1) db.execSQL("DROP TABLE IF EXISTS favorites")
                if (db.version < 2) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS wubi_frequency(input_code TEXT NOT NULL,source_code TEXT NOT NULL,source_text TEXT NOT NULL,text TEXT NOT NULL,score REAL NOT NULL,updated_at INTEGER NOT NULL,custom INTEGER NOT NULL,PRIMARY KEY(input_code,source_code,source_text,text))")
                    db.version = 2
                }
                if (db.version < 3) {
                    db.execSQL("ALTER TABLE clipboard_history ADD COLUMN copied_at INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("UPDATE clipboard_history SET copied_at=?", arrayOf(now()))
                    db.version = 3
                }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
    }
    @Synchronized fun get(key: String, default: String): String = db.rawQuery(
        "SELECT value FROM preferences WHERE key=?", arrayOf(key)
    ).use { if (it.moveToFirst()) it.getString(0) else default }
    @Synchronized fun keyboardSettings(): Map<String, String> = db.rawQuery(
        """SELECT key,value FROM preferences WHERE key IN (
            'handwriting_output','key_height','haptic','haptic_strength','roots','zhuyin_traditional',
            'number_row','english_auto_capitalize','symbol_auto_return','calculation_candidates',
            'wubi_frequency','theme','auto_unique','fifth_commit','wubi_enter_action')""", null
    ).use { cursor -> buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) } }

    @Synchronized fun put(key: String, value: String) {
        db.execSQL("INSERT OR REPLACE INTO preferences VALUES(?,?)", arrayOf(key, value))
    }
    @Synchronized fun putAll(values: Map<String, String>) {
        db.beginTransaction()
        try {
            values.forEach { (key, value) -> put(key, value) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun phrases(code: String? = null): List<Candidate> {
        val sql = if (code == null) "SELECT text,code FROM phrases ORDER BY code,text" else "SELECT text,code FROM phrases WHERE code=? ORDER BY text"
        return db.rawQuery(sql, code?.let { arrayOf(it) }).use { cursor ->
            buildList { while (cursor.moveToNext()) add(Candidate(cursor.getString(0), cursor.getString(1), custom = true)) }
        }
    }
    @Synchronized fun hasPhrase(item: Candidate): Boolean =
        db.rawQuery("SELECT 1 FROM phrases WHERE code=? AND text=?", arrayOf(item.code, item.text)).use { it.moveToFirst() }

    @Synchronized fun addPhrase(code: String, text: String) {
        require(code.matches(Regex("[a-y]{1,4}")) && text.isNotBlank() && text.length <= 200)
        db.execSQL("INSERT OR REPLACE INTO phrases VALUES(?,?)", arrayOf(code, text))
    }
    /** Snapshot categories from one SQLite transaction; shared model supplies live frequency. */
    @Synchronized fun personalBackup(sections: Set<BackupSection>, frequency: List<FrequencyRecord>): PersonalBackup {
        require(sections.isNotEmpty())
        db.beginTransaction()
        try {
            val preferences = if (BackupSection.SETTINGS in sections) BackupPreferences.defaults.mapValues { (key, default) ->
                val fallback = if (key == "input_language") get("default_language", default) else default
                get(key, fallback).takeIf { BackupPreferences.valid(key, it) } ?: default
            } else null
            val result = PersonalBackup(
                if (BackupSection.PHRASES in sections) phrases().map { BackupPhrase(it.code, it.text) } else null,
                if (BackupSection.EMOJI in sections) emojiUsage() else null,
                frequency.takeIf { BackupSection.FREQUENCY in sections }, preferences
            )
            PersonalBackupJson.validate(result)
            db.setTransactionSuccessful()
            return result
        } finally { db.endTransaction() }
    }

    /** All selected categories succeed or roll back together; schema and clipboard stay intact. */
    @Synchronized fun importPersonalBackup(data: PersonalBackup) {
        PersonalBackupJson.validate(data)
        db.beginTransaction()
        try {
            data.phrases?.forEach { addPhrase(it.code, it.text) }
            data.emojiUsage?.let { rows ->
                db.delete("emoji_usage", null, null)
                rows.forEach { (text, value) -> db.execSQL("INSERT INTO emoji_usage VALUES(?,?,?)", arrayOf(text, value.count, value.lastUsed)) }
            }
            data.wubiFrequency?.let { rows ->
                clearFrequency()
                rows.forEach { row -> db.execSQL("INSERT INTO wubi_frequency VALUES(?,?,?,?,?,?,?)",
                    arrayOf(row.key.inputCode, row.key.sourceCode, row.key.sourceText, row.key.text, row.score, row.updatedAt, if (row.custom) 1 else 0)) }
            }
            data.settings?.let(::putAll)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun removePhrase(code: String, text: String) {
        db.execSQL("DELETE FROM phrases WHERE code=? AND text=?", arrayOf(code, text))
    }
    @Synchronized fun emojiUsage(): Map<String, EmojiUsage> = db.rawQuery("SELECT text,uses,last_used FROM emoji_usage", null).use {
        buildMap { while (it.moveToNext()) put(it.getString(0), EmojiUsage(it.getLong(1), it.getLong(2))) }
    }
    @Synchronized fun recordEmojiUsage(text: String) {
        db.beginTransaction()
        try {
            val next = db.rawQuery("SELECT COALESCE(MAX(last_used),0)+1 FROM emoji_usage", null).use { it.moveToFirst(); it.getLong(0) }
            db.execSQL("INSERT INTO emoji_usage(text,uses,last_used) VALUES(?,1,?) ON CONFLICT(text) DO UPDATE SET uses=uses+1,last_used=excluded.last_used", arrayOf(text, next))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun clearEmojiUsage() { db.execSQL("DELETE FROM emoji_usage") }
    @Synchronized fun clearPhrases() { db.execSQL("DELETE FROM phrases") }
    @Synchronized fun frequencyRecords(): List<FrequencyRecord> = db.rawQuery(
        "SELECT input_code,source_code,source_text,text,score,updated_at,custom FROM wubi_frequency ORDER BY updated_at DESC LIMIT 20000", null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(FrequencyRecord(
                FrequencyKey(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3)),
                cursor.getDouble(4), cursor.getLong(5), cursor.getInt(6) != 0
            ))
        }
    }
    @Synchronized fun saveFrequency(batch: FrequencyBatch) {
        if (batch.changes.isEmpty()) return
        db.beginTransaction()
        try {
            batch.changes.forEach { (key, change) ->
                val row = change.record
                if (row == null) db.execSQL("DELETE FROM wubi_frequency WHERE input_code=? AND source_code=? AND source_text=? AND text=?",
                    arrayOf(key.inputCode, key.sourceCode, key.sourceText, key.text))
                else db.execSQL("INSERT OR REPLACE INTO wubi_frequency VALUES(?,?,?,?,?,?,?)",
                    arrayOf(key.inputCode, key.sourceCode, key.sourceText, key.text, row.score, row.updatedAt, if (row.custom) 1 else 0))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun clearFrequency() { db.execSQL("DELETE FROM wubi_frequency") }
    @Synchronized fun deletePhrasesWithFrequency(phrases: List<Pair<String, String>>, batch: FrequencyBatch) {
        db.beginTransaction()
        try {
            phrases.forEach { (code, text) -> removePhrase(code, text) }
            saveFrequency(batch)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun clipboardHistory(): List<ClipboardEntry> {
        val time = now()
        return db.rawQuery(
            "SELECT id,text FROM clipboard_history WHERE copied_at>? AND copied_at<=? ORDER BY id DESC LIMIT 10",
            arrayOf((time - CLIPBOARD_TTL_MILLIS).toString(), time.toString())
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(ClipboardEntry(cursor.getLong(0), cursor.getString(1))) } }
    }

    @Synchronized fun purgeExpiredClipboardHistory() {
        val time = now()
        db.execSQL("DELETE FROM clipboard_history WHERE copied_at<=? OR copied_at>?",
            arrayOf(time - CLIPBOARD_TTL_MILLIS, time))
    }

    @Synchronized fun recordClipboard(text: String, sensitive: Boolean = false, copiedAt: Long = now()) {
        val time = now()
        if (sensitive || text.isBlank() || copiedAt <= 0 || copiedAt <= time - CLIPBOARD_TTL_MILLIS || copiedAt > time) return
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM clipboard_history WHERE text=? AND copied_at<?", arrayOf(text, copiedAt))
            db.execSQL(
                "INSERT INTO clipboard_history(text,copied_at) SELECT ?,? WHERE NOT EXISTS (SELECT 1 FROM clipboard_history WHERE text=?)",
                arrayOf(text, copiedAt, text)
            )
            db.execSQL("DELETE FROM clipboard_history WHERE id NOT IN (SELECT id FROM clipboard_history ORDER BY id DESC LIMIT 10)")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    @Synchronized fun deleteClipboardEntry(id: Long) {
        db.execSQL("DELETE FROM clipboard_history WHERE id=?", arrayOf(id))
    }
    @Synchronized fun clearClipboardHistory() { db.execSQL("DELETE FROM clipboard_history") }
    @Synchronized override fun close() = db.close()
}

/** Open and query only from the IME worker. SQL values are always bound. */
class WubiRepository(context: Context, private val personal: LocalStore) : Lexicon, AutoCloseable {
    private val db = ChineseDatabase.open(context)
    // Only immutable dictionary rows. Never cache the merged result, custom phrases or scores.
    private val prefixes = arrayOfNulls<List<Candidate>>(25)
    internal var cachePrefixes = true

    private inline fun visitCompletions(code: String, accept: (Candidate) -> Boolean) {
        val slot = if (cachePrefixes && code.length == 1) code[0] - 'a' else -1
        if (slot >= 0) prefixes[slot]?.let { rows ->
            for (row in rows) if (!accept(row)) break
            return
        }
        val rows = if (slot >= 0) ArrayList<Candidate>(80) else null
        db.rawQuery(
            "SELECT text,code FROM entries WHERE code>? AND code<? ORDER BY length(code),weight DESC,text LIMIT 80",
            arrayOf(code, code + "z")
        ).use { cursor ->
            var more = true
            while ((more || rows != null) && cursor.moveToNext()) {
                val row = Candidate(cursor.getString(0), cursor.getString(1), false)
                rows?.add(row)
                if (more) more = accept(row)
            }
        }
        if (rows != null) prefixes[slot] = rows
    }

    override fun lookup(code: String): List<Candidate> {
        require(code.matches(Regex("[a-y]{1,4}")))
        val result = personal.phrases(code).toMutableList()
        val seen = result.map { it.text }.toMutableSet()
        db.rawQuery("SELECT text,code FROM entries WHERE code=? ORDER BY weight DESC,text LIMIT 200", arrayOf(code)).use {
            while (it.moveToNext()) if (seen.add(it.getString(0))) result += Candidate(it.getString(0), it.getString(1))
        }
        if (code.length < 4 && result.size < 40) {
            visitCompletions(code) { candidate ->
                if (seen.add(candidate.text)) result += candidate
                result.size < 40
            }
        }
        return result
    }
    override fun lookupRemembered(code: String, remembered: List<Candidate>): List<Candidate> {
        val result = lookup(code).toMutableList()
        val seen = result.map { it.text }.toMutableSet()
        val missing = remembered.filter {
            it.text !in seen && it.code.startsWith(code) && it.code.length in code.length..4 && it.code.all { char -> char in 'a'..'y' }
        }.distinctBy { it.code to it.text }.take(64)
        // Bound both SQL length and bind count. Revalidate source rows; history is not a dictionary.
        missing.chunked(64).forEach { chunk ->
            val where = chunk.joinToString(" OR ") { "(code=? AND text=?)" }
            val args = chunk.flatMap { listOf(it.code, it.text) }.toTypedArray()
            db.rawQuery("SELECT text,code FROM entries WHERE $where ORDER BY length(code),weight DESC,text", args).use {
                while (it.moveToNext()) if (seen.add(it.getString(0))) result += Candidate(it.getString(0), it.getString(1), it.getString(1) == code)
            }
        }
        return result.filter { it.exact } + result.filterNot { it.exact }
    }
    fun containsBuiltin(code: String, text: String): Boolean = db.rawQuery(
        "SELECT 1 FROM entries WHERE code=? AND text=? LIMIT 1", arrayOf(code, text)
    ).use { it.moveToFirst() }
    override fun close() {
        prefixes.fill(null)
        db.close()
    }
}
