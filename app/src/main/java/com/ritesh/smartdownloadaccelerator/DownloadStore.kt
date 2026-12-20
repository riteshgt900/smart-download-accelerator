package com.ritesh.smartdownloadaccelerator

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class DownloadItem(
    val id: Long,
    val url: String,
    val name: String,
    val status: String,
    val downloaded: Long,
    val total: Long,
    val path: String?,
    val error: String?,
    val createdAt: Long
) {
    val progress: Int
        get() = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
}

class DownloadStore(context: Context) : SQLiteOpenHelper(context, "smart_downloads.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE downloads (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                name TEXT NOT NULL,
                status TEXT NOT NULL,
                downloaded INTEGER NOT NULL DEFAULT 0,
                total INTEGER NOT NULL DEFAULT -1,
                path TEXT,
                error TEXT,
                created_at INTEGER NOT NULL
            )""".trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun add(url: String, name: String): Long {
        val values = ContentValues().apply {
            put("url", url)
            put("name", name)
            put("status", "QUEUED")
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("downloads", null, values)
    }

    @Synchronized
    fun get(id: Long): DownloadItem? =
        readableDatabase.query("downloads", null, "_id=?", arrayOf(id.toString()), null, null, null)
            .use { c -> if (c.moveToFirst()) c.toItem() else null }

    @Synchronized
    fun all(): List<DownloadItem> =
        readableDatabase.query("downloads", null, null, null, null, null, "created_at DESC")
            .use { c -> buildList { while (c.moveToNext()) add(c.toItem()) } }

    @Synchronized
    fun updateStatus(id: Long, status: String, error: String? = null) {
        val values = ContentValues().apply {
            put("status", status)
            put("error", error)
        }
        writableDatabase.update("downloads", values, "_id=?", arrayOf(id.toString()))
    }

    @Synchronized
    fun updateProgress(id: Long, downloaded: Long, total: Long) {
        val values = ContentValues().apply {
            put("downloaded", downloaded)
            put("total", total)
        }
        writableDatabase.update("downloads", values, "_id=?", arrayOf(id.toString()))
    }

    @Synchronized
    fun complete(id: Long, path: String, bytes: Long) {
        val values = ContentValues().apply {
            put("status", "COMPLETED")
            put("path", path)
            put("downloaded", bytes)
            put("total", bytes)
            putNull("error")
        }
        writableDatabase.update("downloads", values, "_id=?", arrayOf(id.toString()))
    }

    @Synchronized
    fun delete(id: Long) {
        writableDatabase.delete("downloads", "_id=?", arrayOf(id.toString()))
    }

    @Synchronized
    fun clearFinished() {
        writableDatabase.delete("downloads", "status IN ('COMPLETED','CANCELLED','FAILED')", null)
    }

    @Synchronized
    fun recoverInterrupted() {
        val values = ContentValues().apply {
            put("status", "PAUSED")
            put("error", "Paused after app or device restart. Tap Resume to continue.")
        }
        writableDatabase.update("downloads", values, "status='DOWNLOADING'", null)
    }

    private fun android.database.Cursor.toItem(): DownloadItem = DownloadItem(
        id = getLong(getColumnIndexOrThrow("_id")),
        url = getString(getColumnIndexOrThrow("url")),
        name = getString(getColumnIndexOrThrow("name")),
        status = getString(getColumnIndexOrThrow("status")),
        downloaded = getLong(getColumnIndexOrThrow("downloaded")),
        total = getLong(getColumnIndexOrThrow("total")),
        path = getString(getColumnIndexOrThrow("path")),
        error = getString(getColumnIndexOrThrow("error")),
        createdAt = getLong(getColumnIndexOrThrow("created_at"))
    )
}
