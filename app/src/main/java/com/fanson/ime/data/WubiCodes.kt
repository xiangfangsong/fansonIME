package com.fanson.ime.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.PhraseEncoder
import com.fanson.ime.engine.TraditionalConverter
import java.util.concurrent.Executors

/** Access from the dedicated queue only. Dictionary failure never blocks ordinary input. */
internal object WubiCodes {
    val queue = Executors.newSingleThreadExecutor()
    private val reverse = VerifiedDictionary("wubi_reverse")
    private var converter: TraditionalConverter? = null
    private data class Entry(val codes: List<String>, val stem: String?)

    private fun SQLiteDatabase.entry(text: String): Entry? =
        rawQuery("SELECT codes,stem FROM reverse WHERE text=?", arrayOf(text)).use {
            if (it.moveToFirst()) Entry(it.getString(0).split(' '), it.getString(1)) else null
        }

    private fun characters(text: String) = text.codePoints().toArray().map { String(Character.toChars(it)) }

    fun describe(context: Context, candidate: Candidate): String = reverse.open(context).use { db ->
        buildString {
            fun show(word: String) {
                val codes = db.entry(word)?.codes.orEmpty()
                append(word)
                if (codes.isEmpty()) append("　未收录")
                val (short, others) = codes.partition { code -> codes.any { it != code && it.startsWith(code) } }
                val (full, other) = others.partition { it.length == 4 }
                if (short.isNotEmpty()) append("　简码 " + short.joinToString("  "))
                if (other.isNotEmpty()) append("　编码 " + other.joinToString("  "))
                if (full.isNotEmpty()) append("　完整码 " + full.joinToString("  "))
                appendLine()
            }
            show(candidate.text)
            if (candidate.sourceText != candidate.text && db.entry(candidate.text) == null) {
                append("来源字形  ")
                show(candidate.sourceText)
            }
            val chars = characters(candidate.text)
            if (chars.size > 1) chars.forEach { show(it) }
        }.trimEnd()
    }

    data class Suggestion(val code: String?, val message: String)

    fun suggest(context: Context, text: String): Suggestion = reverse.open(context).use { db ->
        val chars = characters(text)
        if (chars.size == 1) {
            val codes = db.entry(text)?.codes.orEmpty()
            return if (codes.isEmpty()) Suggestion(null, "未收录，请手填编码")
            else Suggestion(codes.last(), "可用编码 " + codes.joinToString("  "))
        }
        val stems = chars.mapIndexed { index, char ->
            db.entry(char)?.stem ?: return Suggestion(null, "第${index + 1}个字缺码或有歧义，请手填编码")
        }
        val code = PhraseEncoder.encode(stems)
        Suggestion(code, if (code == null) "请手填编码" else "建议编码 $code")
    }

    fun preview(context: Context, store: LocalStore, code: String, text: String): String {
        val personal = store.phrases(code)
        if (personal.any { it.text == text }) return "这条短语已保存"
        val rows = personal.toMutableList()
        ChineseDatabase.open(context).use { db ->
            db.rawQuery("SELECT text FROM entries WHERE code=? ORDER BY weight DESC,text LIMIT 200", arrayOf(code)).use {
                while (it.moveToNext()) rows.add(Candidate(it.getString(0), code))
            }
        }
        val traditional = converter ?: context.assets.open("traditional.tsv").bufferedReader().use {
            TraditionalConverter.read(it.lineSequence())
        }.also { converter = it }
        fun impact(old: Set<String>, added: Set<String>): String {
            val count = (old + added).size
            return when {
                count == 1 -> if (code.length == 4) "唯一码" else "无重码"
                code.length == 4 && old.size == 1 -> "重码，将不再唯一上屏"
                else -> "重码（$count 项）"
            }
        }
        val plain = rows.map { it.text }.toSet()
        val variants = plain.flatMap { traditional.convert(it) }.toSet()
        return "简体 " + impact(plain, setOf(text)) + "\n繁体 " + impact(variants, traditional.convert(text).toSet())
    }
}
