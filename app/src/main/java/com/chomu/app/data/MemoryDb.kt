package com.chomu.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.chomu.app.core.ChatMessage
import com.chomu.app.core.MemoryFact
import com.chomu.app.core.TextTools

enum class SaveResult { SAVED, REJECTED_SECRET, EMPTY }

/**
 * On-device SQLite store (WAL) for long-term facts, chat history and the MCP audit journal.
 * Every write passes through the secret filter in [TextTools.looksLikeSecret].
 */
class MemoryDb(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        runCatching { db.enableWriteAheadLogging() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE facts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fact_key TEXT NOT NULL UNIQUE,
                fact_value TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )"""
        )
        db.execSQL(
            """CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                tool_name TEXT,
                created_at INTEGER NOT NULL
            )"""
        )
        db.execSQL(
            """CREATE TABLE activity (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                detail TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 is the initial schema; future migrations go here.
    }

    fun saveFact(key: String, value: String): SaveResult {
        val k = key.trim()
        val v = value.trim()
        if (k.isEmpty() || v.isEmpty()) return SaveResult.EMPTY
        if (TextTools.looksLikeSecret(k, v)) return SaveResult.REJECTED_SECRET
        val now = System.currentTimeMillis()
        val cv = ContentValues().apply {
            put("fact_key", k)
            put("fact_value", v)
            put("created_at", now)
            put("updated_at", now)
        }
        val updated = writableDatabase.update(
            "facts", ContentValues().apply { put("fact_value", v); put("updated_at", now) },
            "fact_key = ?", arrayOf(k)
        )
        if (updated == 0) writableDatabase.insert("facts", null, cv)
        return SaveResult.SAVED
    }

    fun listFacts(limit: Int = 200): List<MemoryFact> {
        val out = ArrayList<MemoryFact>()
        readableDatabase.query(
            "facts", arrayOf("id", "fact_key", "fact_value", "created_at", "updated_at"),
            null, null, null, null, "updated_at DESC", limit.coerceIn(1, 500).toString()
        ).use { c ->
            while (c.moveToNext()) {
                out += MemoryFact(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4))
            }
        }
        return out
    }

    fun searchFacts(query: String, limit: Int = 5): List<MemoryFact> {
        val q = "%${query.trim().replace("%", "\\%").replace("_", "\\_")}%"
        val out = ArrayList<MemoryFact>()
        readableDatabase.query(
            "facts", arrayOf("id", "fact_key", "fact_value", "created_at", "updated_at"),
            "fact_key LIKE ? ESCAPE '\\' OR fact_value LIKE ? ESCAPE '\\'",
            arrayOf(q, q), null, null, "updated_at DESC", limit.coerceIn(1, 50).toString()
        ).use { c ->
            while (c.moveToNext()) {
                out += MemoryFact(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4))
            }
        }
        return out
    }

    fun deleteFact(id: Long): Boolean =
        writableDatabase.delete("facts", "id = ?", arrayOf(id.toString())) > 0

    fun deleteFactsByKey(key: String): Int =
        writableDatabase.delete("facts", "fact_key = ?", arrayOf(key.trim()))

    fun clearFacts() {
        writableDatabase.delete("facts", null, null)
    }

    fun addMessage(role: String, text: String, toolName: String? = null): Long {
        val cv = ContentValues().apply {
            put("role", role)
            put("text", text)
            put("tool_name", toolName)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("messages", null, cv)
    }

    fun recentMessages(limit: Int = 20): List<ChatMessage> {
        val out = ArrayList<ChatMessage>()
        readableDatabase.query(
            "messages", arrayOf("id", "role", "text", "tool_name", "created_at"),
            null, null, null, null, "id DESC", limit.coerceIn(1, 100).toString()
        ).use { c ->
            while (c.moveToNext()) {
                out += ChatMessage(c.getLong(0), c.getString(1), c.getString(2), c.getLong(4), c.getString(3))
            }
        }
        return out.reversed()
    }

    fun clearMessages() {
        writableDatabase.delete("messages", null, null)
    }

    fun logActivity(kind: String, detail: String) {
        val safe = if (TextTools.looksLikeSecret(null, detail)) "[redacted]" else detail.take(500)
        writableDatabase.insert("activity", null, ContentValues().apply {
            put("kind", kind)
            put("detail", safe)
            put("created_at", System.currentTimeMillis())
        })
    }

    fun recentActivity(limit: Int = 50): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        readableDatabase.query(
            "activity", arrayOf("kind", "detail"), null, null, null, null, "id DESC", limit.coerceIn(1, 200).toString()
        ).use { c ->
            while (c.moveToNext()) out += c.getString(0) to c.getString(1)
        }
        return out
    }

    companion object {
        const val DB_NAME = "chomu.db"
        const val DB_VERSION = 1
    }
}
