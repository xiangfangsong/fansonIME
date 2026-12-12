package com.fanson.ime.data

import android.content.Context
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.Lexicon
import com.fanson.ime.engine.PinyinSpelling
import com.fanson.ime.engine.ZhuyinQuery

/** Read-only resource, opened and queried only on the shared Chinese input worker. */
class PinyinRepository(context: Context) : Lexicon, AutoCloseable {
    private val db = ChineseDatabase.open(context)

    internal fun zhuyin(query: ZhuyinQuery): List<Candidate> {
        val result = mutableListOf<Candidate>()
        fun collect(sql: String, args: Array<String>, exact: Boolean) {
            db.rawQuery(sql, args).use { rows ->
                while (rows.moveToNext()) {
                    val symbols = rows.getString(1)
                    val marks = rows.getString(2)
                    result += Candidate(rows.getString(0), symbols + marks, exact,
                        ZhuyinQuery.reading(symbols, marks))
                }
            }
        }
        val base = "SELECT text,symbols,marks FROM zhuyin JOIN words USING(id) WHERE "
        collect(base + "symbols=? AND marks GLOB ? ORDER BY weight DESC,id,marks",
            arrayOf(query.symbols, query.marks), true)
        if (result.size < 32) {
            collect(base + "symbols>? AND symbols<? AND marks GLOB ? ORDER BY weight DESC,id,marks LIMIT 32",
                arrayOf(query.symbols, query.symbols + "ㄪ", query.marks + "*"), false)
        }
        return result
    }

    override fun lookup(code: String): List<Candidate> {
        val key = PinyinSpelling.key(code)
        if (key.isEmpty()) return emptyList()
        val result = mutableListOf<Candidate>()
        val seen = mutableSetOf<String>()
        fun query(sql: String, args: Array<String>, exact: Boolean) {
            db.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) {
                    val text = cursor.getString(0)
                    if (PinyinSpelling.matchesBoundaries(code, cursor.getString(2)) && seen.add(text))
                        result += Candidate(text, cursor.getString(1), exact)
                }
            }
        }
        query("SELECT text,code,syllables FROM pinyin WHERE code=? ORDER BY weight DESC,text,syllables", arrayOf(key), true)
        if (result.size < 64) {
            if (key.length <= 3) query("SELECT text,code,syllables FROM completions WHERE prefix=? ORDER BY weight DESC,text,code", arrayOf(key), false)
            else query("SELECT text,code,syllables FROM pinyin WHERE code>? AND code<? ORDER BY weight DESC,text,code LIMIT 64", arrayOf(key, key + "{"), false)
        }
        return result
    }
    override fun close() = db.close()
}
