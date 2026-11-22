package com.fanson.ime.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.HanjaConversion
import com.fanson.ime.engine.HanjaLexicon
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import org.json.JSONObject

/** Worker-confined, read-only. Resource failure is isolated from normal typing. */
class HanjaRepository(context: Context) : HanjaLexicon, AutoCloseable {
    private val db: SQLiteDatabase
    init {
        val info = context.assets.open("data_info.json").bufferedReader().use { JSONObject(it.readText()) }
        val checksum = info.getJSONObject("assets").getString("hanja.db")
        val file = File(context.noBackupFilesDir, "hanja-${checksum.take(12)}.db")
        // Unlike older repositories, check an existing copy too. A corrupt Hanja
        // resource disables only this optional conversion feature.
        fun verified(candidate: File) = candidate.isFile && candidate.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            digest.digest().joinToString("") { "%02x".format(it) } == checksum
        }
        if (!verified(file)) {
            val temporary = File(context.noBackupFilesDir, "hanja-${checksum.take(12)}.tmp")
            context.assets.open("hanja.db").use { input -> temporary.outputStream().use { input.copyTo(it) } }
            check(verified(temporary)) { "汉字词典校验失败" }
            check(temporary.renameTo(file)) { "无法准备汉字词典" }
        }
        db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
    }
    override fun lookup(reading: String): List<Candidate> {
        require(reading.length <= HanjaConversion.MAX_SYLLABLES && HanjaConversion.hangul(reading))
        return db.rawQuery("SELECT text FROM entries WHERE reading=? ORDER BY rank,text", arrayOf(reading)).use { cursor ->
            buildList { while (cursor.moveToNext()) add(Candidate(cursor.getString(0), reading)) }
        }
    }
    override fun reverse(text: String): List<Candidate> {
        require(text.codePointCount(0, text.length) <= HanjaConversion.MAX_SYLLABLES && HanjaConversion.hanja(text))
        val readings = linkedSetOf<String>()
        // Exact spellings precede compatibility/simplified aliases. Both indexed
        // queries retain every legal reading; identical outputs appear only once.
        val spellings = linkedSetOf(text, Normalizer.normalize(text, Normalizer.Form.NFC))
        for (sql in listOf("SELECT reading FROM entries WHERE text=? ORDER BY rank,reading",
                           "SELECT reading FROM reverse_aliases WHERE alias=? ORDER BY rank,reading,text")) {
            for (spelling in spellings) db.rawQuery(sql, arrayOf(spelling)).use { cursor -> while (cursor.moveToNext()) readings += cursor.getString(0) }
        }
        return readings.map { Candidate(it, text) }
    }
    override fun close() = db.close()
}
