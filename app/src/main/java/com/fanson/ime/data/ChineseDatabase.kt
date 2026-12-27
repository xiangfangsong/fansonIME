package com.fanson.ime.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** One immutable file, independent read handles for the IME and settings. */
internal val ChineseDatabase = VerifiedDictionary("chinese")

internal class VerifiedDictionary(private val name: String) {
    private var verified: File? = null
    private var stamp = 0L

    @Synchronized fun open(context: Context): SQLiteDatabase {
        val hash = context.assets.open("data_info.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONObject("assets").getString("$name.db")
        }
        val file = File(context.noBackupFilesDir, "$name-${hash.take(16)}.db")
        if (verified != file || !file.isFile || stamp != file.lastModified()) {
            if (!file.isFile || digest(file) != hash) {
                val tmp = File.createTempFile("$name-", ".tmp", context.noBackupFilesDir)
                try {
                    context.assets.open("$name.db").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                    check(digest(tmp) == hash && tmp.renameTo(file)) { "中文词库校验失败" }
                } finally { tmp.delete() }
            }
            verified = file
            stamp = file.lastModified()
        }
        return SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
    }

    private fun digest(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }
}
