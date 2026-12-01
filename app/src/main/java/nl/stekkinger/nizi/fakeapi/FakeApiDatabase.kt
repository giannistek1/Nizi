package nl.stekkinger.nizi.fakeapi

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Simple SQLite document store used by the fake API.
 * Every "collection" (patients, meals, consumptions, ...) is stored in one table as JSON rows.
 */
class FakeApiDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE $TABLE (" +
                    "collection TEXT NOT NULL, " +
                    "id INTEGER NOT NULL, " +
                    "json TEXT NOT NULL, " +
                    "PRIMARY KEY (collection, id))"
        )
        FakeApiSeeder.seed(this, db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE")
        onCreate(db)
    }

    @Synchronized
    fun all(collection: String): List<JsonObject> {
        val result = arrayListOf<JsonObject>()
        readableDatabase.rawQuery(
            "SELECT json FROM $TABLE WHERE collection = ? ORDER BY id", arrayOf(collection)
        ).use { c ->
            while (c.moveToNext()) result.add(JsonParser.parseString(c.getString(0)).asJsonObject)
        }
        return result
    }

    @Synchronized
    fun get(collection: String, id: Int): JsonObject? {
        readableDatabase.rawQuery(
            "SELECT json FROM $TABLE WHERE collection = ? AND id = ?", arrayOf(collection, id.toString())
        ).use { c ->
            return if (c.moveToFirst()) JsonParser.parseString(c.getString(0)).asJsonObject else null
        }
    }

    /** Inserts a new object; assigns a new id. */
    @Synchronized
    fun insert(collection: String, obj: JsonObject, db: SQLiteDatabase = writableDatabase): JsonObject {
        var id = if (obj.has("id") && !obj.get("id").isJsonNull) obj.get("id").asInt else 0
        if (id <= 0 || exists(db, collection, id)) id = nextId(db, collection)
        obj.addProperty("id", id)
        val now: String = FakeApiSeeder.now()
        if (!obj.has("created_at") || obj.get("created_at").isJsonNull) obj.addProperty("created_at", now)
        obj.addProperty("updated_at", now)
        val values = ContentValues().apply {
            put("collection", collection); put("id", id); put("json", obj.toString())
        }
        db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        return obj
    }

    @Synchronized
    fun update(collection: String, id: Int, obj: JsonObject): JsonObject {
        obj.addProperty("id", id)
        obj.addProperty("updated_at", FakeApiSeeder.now())
        val values = ContentValues().apply { put("json", obj.toString()) }
        writableDatabase.update(TABLE, values, "collection = ? AND id = ?", arrayOf(collection, id.toString()))
        return obj
    }

    @Synchronized
    fun delete(collection: String, id: Int) {
        writableDatabase.delete(TABLE, "collection = ? AND id = ?", arrayOf(collection, id.toString()))
    }

    /** Wipes everything and re-seeds the demo data. */
    @Synchronized
    fun reset() {
        val db = writableDatabase
        db.delete(TABLE, null, null)
        FakeApiSeeder.seed(this, db)
    }

    private fun exists(db: SQLiteDatabase, collection: String, id: Int): Boolean =
        db.rawQuery("SELECT 1 FROM $TABLE WHERE collection = ? AND id = ?", arrayOf(collection, id.toString()))
            .use { it.moveToFirst() }

    private fun nextId(db: SQLiteDatabase, collection: String): Int =
        db.rawQuery("SELECT IFNULL(MAX(id), 0) + 1 FROM $TABLE WHERE collection = ?", arrayOf(collection))
            .use { it.moveToFirst(); it.getInt(0) }

    companion object {
        private const val DB_NAME = "nizi_fake_api.db"
        private const val DB_VERSION = 4
        private const val TABLE = "records"
    }
}
