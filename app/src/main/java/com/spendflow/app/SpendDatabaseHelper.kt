package com.spendflow.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SpendDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "spendflow.db"
        private const val DB_VERSION = 1
        private const val TABLE_SPENDS = "spends"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SPENDS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                sms_id TEXT UNIQUE NOT NULL,
                timestamp_millis INTEGER NOT NULL,
                amount REAL NOT NULL,
                merchant TEXT NOT NULL,
                category TEXT NOT NULL,
                payment_method TEXT NOT NULL,
                sender TEXT NOT NULL,
                raw_sms TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_spends_time ON $TABLE_SPENDS(timestamp_millis DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_SPENDS")
        onCreate(db)
    }

    fun insertIfNotExists(tx: SpendTransaction): Boolean {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("sms_id", tx.smsId)
            put("timestamp_millis", tx.timestampMillis)
            put("amount", tx.amount)
            put("merchant", tx.merchant)
            put("category", tx.category)
            put("payment_method", tx.paymentMethod)
            put("sender", tx.sender)
            put("raw_sms", tx.rawSms)
        }
        val rowId = db.insertWithOnConflict(
            TABLE_SPENDS,
            null,
            values,
            SQLiteDatabase.CONFLICT_IGNORE
        )
        return rowId != -1L
    }

    fun getAllSpends(): List<SpendTransaction> {
        val list = mutableListOf<SpendTransaction>()
        val db = readableDatabase
        db.query(
            TABLE_SPENDS,
            null,
            null,
            null,
            null,
            null,
            "timestamp_millis DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    SpendTransaction(
                        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                        smsId = cursor.getString(cursor.getColumnIndexOrThrow("sms_id")),
                        timestampMillis = cursor.getLong(cursor.getColumnIndexOrThrow("timestamp_millis")),
                        amount = cursor.getDouble(cursor.getColumnIndexOrThrow("amount")),
                        merchant = cursor.getString(cursor.getColumnIndexOrThrow("merchant")),
                        category = cursor.getString(cursor.getColumnIndexOrThrow("category")),
                        paymentMethod = cursor.getString(cursor.getColumnIndexOrThrow("payment_method")),
                        sender = cursor.getString(cursor.getColumnIndexOrThrow("sender")),
                        rawSms = cursor.getString(cursor.getColumnIndexOrThrow("raw_sms"))
                    )
                )
            }
        }
        return list
    }

    fun updateCategory(id: Long, newCategory: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("category", newCategory)
        }
        db.update(TABLE_SPENDS, values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteSpend(id: Long) {
        writableDatabase.delete(TABLE_SPENDS, "id = ?", arrayOf(id.toString()))
    }
}
