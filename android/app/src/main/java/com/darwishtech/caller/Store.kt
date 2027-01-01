package com.darwishtech.caller

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.edit
import java.io.File

/** [id] is the row on the phone, and 0 until it is saved. */
data class SeenCall(val phone: String, val caller: Caller, val time: Long, val id: Long = 0)

/** Everything the app keeps on the phone. */
class Store(context: Context) : SQLiteOpenHelper(context, "calls.db", null, 1) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val photoFile = File(context.filesDir, "photo.jpg")

    var token: String?
        get() = prefs.getString("token", null)
        set(value) = prefs.edit(commit = true) { putString("token", value) }
    var country: String
        get() = prefs.getString("country", null) ?: "EG"
        set(value) = prefs.edit { putString("country", value) }
    var setupDone: Boolean
        get() = prefs.getBoolean("setupDone", false)
        set(value) = prefs.edit { putBoolean("setupDone", value) }
    var namesUploadedAt: Long
        get() = prefs.getLong("namesUploadedAt", 0)
        set(value) = prefs.edit { putLong("namesUploadedAt", value) }
    var card: Card
        get() = prefs.getString("card", null)?.let(Card::fromJson) ?: Card()
        set(value) = prefs.edit { putString("card", value.toJson()) }

    /** The picture on the card, a JPEG. */
    var photo: ByteArray?
        get() = photoFile.takeIf(File::exists)?.readBytes()
        set(value) {
            if (value == null) photoFile.delete() else photoFile.writeBytes(value)
        }

    /** Full international numbers. */
    var blocked: Set<String>
        get() = prefs.getStringSet("blocked", null).orEmpty().toSet()
        set(value) = prefs.edit(commit = true) { putStringSet("blocked", value) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE calls (id INTEGER PRIMARY KEY, phone TEXT NOT NULL, kind TEXT NOT NULL, name TEXT, reason TEXT, complaint TEXT, reporters INTEGER NOT NULL, time INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun addCall(call: SeenCall) {
        writableDatabase.insert("calls", null, ContentValues().apply {
            put("phone", call.phone)
            put("kind", call.caller.kind.name)
            put("name", call.caller.name)
            put("reason", call.caller.reason)
            put("complaint", call.caller.complaint?.key)
            put("reporters", call.caller.reporters)
            put("time", call.time)
        })
        writableDatabase.execSQL("DELETE FROM calls WHERE id NOT IN (SELECT id FROM calls ORDER BY id DESC LIMIT 500)")
    }

    fun calls(): List<SeenCall> =
        readableDatabase.rawQuery("SELECT phone, kind, name, reason, complaint, reporters, time, id FROM calls ORDER BY id DESC", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(SeenCall(c.getString(0), Caller(Kind.valueOf(c.getString(1)), c.getString(2), c.getString(3), Complaint.of(c.getString(4)), c.getInt(5)), c.getLong(6), c.getLong(7)))
                }
            }
        }

    fun deleteCalls(ids: Collection<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { db.delete("calls", "id = ?", arrayOf(it.toString())) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clear() {
        prefs.edit(commit = true) { clear() }
        photo = null
        writableDatabase.delete("calls", null, null)
    }
}
