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

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (!db.isReadOnly) {
            val serving = JsonObject().apply {
                addProperty("id", 8)
                addProperty("unit", "portie")
                addProperty("short", "portie")
            }
            db.insertWithOnConflict(TABLE, null, ContentValues().apply {
                put("collection", "weight-units")
                put("id", 8)
                put("json", serving.toString())
            }, SQLiteDatabase.CONFLICT_IGNORE)
            removeBrokenPatients(db)
            syncSeededFoods(db)
        }
    }

    /**
     * Copies the foods from FakeApiSeeder into the existing database, so changes to the seeder
     * (images, nutrition values, barcodes) show up without wiping all data.
     * Consumptions keep their own copy of the food, so their image is updated as well.
     */
    private fun syncSeededFoods(db: SQLiteDatabase) {
        val seeded = FakeApiSeeder.foods()
        db.beginTransaction()
        try {
            for (food in seeded) {
                val id = food.get("id").asInt
                val values = ContentValues().apply {
                    put("collection", "foods"); put("id", id); put("json", food.toString())
                }
                db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }

            val images = seeded.associate {
                it.get("id").asInt to it.getAsJsonObject("food_meal_component").get("image_url").asString
            }
            db.rawQuery("SELECT id, json FROM $TABLE WHERE collection = ?", arrayOf("consumptions")).use { c ->
                while (c.moveToNext()) {
                    val obj = JsonParser.parseString(c.getString(1)).asJsonObject
                    val component = obj.get("food_meal_component")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                    val foodId = component.get("foodId")?.takeIf { !it.isJsonNull }?.asInt ?: continue
                    val image = images[foodId] ?: continue
                    if (component.get("image_url")?.takeIf { !it.isJsonNull }?.asString == image) continue
                    component.addProperty("image_url", image)
                    db.update(TABLE, ContentValues().apply { put("json", obj.toString()) },
                        "collection = ? AND id = ?", arrayOf("consumptions", c.getInt(0).toString()))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Removes users with a non-existing role (e.g. old patients created with role 4) and
     * patients without a login user, including all their linked data.
     */
    private fun removeBrokenPatients(db: SQLiteDatabase) {
        fun rows(collection: String): List<JsonObject> {
            val list = arrayListOf<JsonObject>()
            db.rawQuery("SELECT json FROM $TABLE WHERE collection = ?", arrayOf(collection)).use { c ->
                while (c.moveToNext()) list.add(JsonParser.parseString(c.getString(0)).asJsonObject)
            }
            return list
        }
        fun ref(o: JsonObject, field: String): Int? {
            val el = o.get(field) ?: return null
            if (el.isJsonNull) return null
            if (el.isJsonObject) return el.asJsonObject.get("id")?.takeIf { !it.isJsonNull }?.asInt
            return runCatching { el.asInt }.getOrNull()
        }
        fun del(collection: String, id: Int) =
            db.delete(TABLE, "collection = ? AND id = ?", arrayOf(collection, id.toString()))

        val roleIds = rows("roles").mapNotNull { ref(it, "id") }.toSet()
        if (roleIds.isEmpty()) return
        val users = rows("users")
        val badUsers = users.filter { ref(it, "role") !in roleIds }
        val badUserIds = badUsers.mapNotNull { ref(it, "id") }.toSet()
        val validUserIds = users.mapNotNull { ref(it, "id") }.toSet() - badUserIds

        val badPatientIds = rows("patients").filter {
            val userId = ref(it, "user")
            userId == null || userId !in validUserIds
        }.mapNotNull { ref(it, "id") }.toSet() + badUsers.mapNotNull { ref(it, "patient") }

        if (badUserIds.isEmpty() && badPatientIds.isEmpty()) return

        db.beginTransaction()
        try {
            badUserIds.forEach { del("users", it) }
            // Users of removed patients
            users.filter { ref(it, "patient") in badPatientIds }.mapNotNull { ref(it, "id") }.forEach { del("users", it) }
            badPatientIds.forEach { del("patients", it) }
            val children = mapOf(
                "dietary-managements" to "patient", "consumptions" to "patient", "feedbacks" to "patient",
                "meals" to "patient", "my-foods" to "patients_id"
            )
            for ((collection, field) in children) {
                rows(collection).filter { ref(it, field) in badPatientIds }
                    .mapNotNull { ref(it, "id") }.forEach { del(collection, it) }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        android.util.Log.i("FakeApi", "Removed broken users $badUserIds and patients $badPatientIds")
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
