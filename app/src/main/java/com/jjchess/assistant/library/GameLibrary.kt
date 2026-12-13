package com.jjchess.assistant.library

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class GameLibrary(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE games (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                fen TEXT NOT NULL,
                moves TEXT NOT NULL,
                result TEXT NOT NULL,
                source TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                UNIQUE(fen, title, source)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX games_fen_idx ON games(fen)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun save(record: GameRecord) {
        val rowId = writableDatabase.insertWithOnConflict(
            "games",
            null,
            recordValues(record),
            SQLiteDatabase.CONFLICT_REPLACE
        )
        check(rowId != -1L) { "无法写入本地棋谱数据库" }
    }

    fun saveAll(records: List<GameRecord>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            records.forEach { record ->
                val rowId = db.insertWithOnConflict(
                    "games",
                    null,
                    recordValues(record),
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                check(rowId != -1L) { "无法写入本地棋谱数据库" }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun recordValues(record: GameRecord): ContentValues {
        val values = ContentValues().apply {
            put("title", record.title)
            put("fen", record.fen)
            put("moves", record.moves)
            put("result", record.result)
            put("source", record.source)
            put("updated_at", System.currentTimeMillis())
        }
        return values
    }

    fun findByPosition(fen: String, limit: Int = 20): List<GameRecord> {
        val records = mutableListOf<GameRecord>()
        readableDatabase.query(
            "games",
            arrayOf("title", "fen", "moves", "result", "source"),
            "fen = ?",
            arrayOf(fen),
            null,
            null,
            "updated_at DESC",
            limit.coerceIn(1, 50).toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                records += GameRecord(
                    title = cursor.getString(0),
                    fen = cursor.getString(1),
                    moves = cursor.getString(2),
                    result = cursor.getString(3),
                    source = cursor.getString(4)
                )
            }
        }
        return records
    }

    companion object {
        private const val DATABASE_NAME = "jj_games.db"
        private const val DATABASE_VERSION = 1
    }
}
