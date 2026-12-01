package nl.stekkinger.nizi.fakeapi

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer

/**
 * OkHttp interceptor that pretends to be the (Strapi style) Nizi backend.
 * Every request made through Retrofit is answered from a local SQLite database,
 * so data (meals, consumptions, patients, dietary restrictions, ...) is persisted on the device.
 */
class FakeApiInterceptor(private val db: FakeApiDatabase) : Interceptor {

    private val json: MediaType? = MediaType.parse("application/json; charset=utf-8")

    /** Field name -> collection it references (Strapi relations). */
    private val relations = mapOf(
        "patient" to "patients",
        "patients_id" to "patients",
        "doctor" to "doctors",
        "user" to "users",
        "weight_unit" to "weight-units",
        "dietary_restriction" to "dietary-restrictions",
        "food" to "foods",
        "role" to "roles",
        "meal" to "meals"
    )

    /** Collection -> (output field -> (child collection, child field pointing back)). */
    private val reverseRelations = mapOf(
        "patients" to mapOf(
            "feedbacks" to ("feedbacks" to "patient"),
            "dietary_managements" to ("dietary-managements" to "patient"),
            "my_foods" to ("my-foods" to "patients_id"),
            "consumptions" to ("consumptions" to "patient")
        ),
        "meals" to mapOf("meal_foods" to ("meal-foods" to "meal")),
        "foods" to mapOf("meal_foods" to ("meal-foods" to "food"))
    )

    private val ignoredQueryParams = setOf("_sort", "_limit", "_start")

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        return try {
            val (code, body) = handle(request)
            respond(request, code, body)
        } catch (e: Throwable) {
            android.util.Log.e("FakeApi", "Error handling ${request.method()} ${request.url()}", e)
            respond(request, 500, error(500, e.message ?: "Fake API error"))
        }
    }

    private fun handle(request: Request): Pair<Int, JsonElement> {
        val segments = request.url().pathSegments().filter { it.isNotBlank() }
        val method = request.method()
        val body = readBody(request)

        if (segments.isEmpty()) return 404 to error(404, "Not found")

        // Auth endpoints
        if (segments[0] == "auth") {
            return when (segments.getOrNull(1)) {
                "local" -> login(body)
                "forgot-password" -> 200 to JsonObject().apply { addProperty("code", "fake-reset-code") }
                "reset-password" -> 200 to JsonObject().apply { addProperty("idk", "ok") }
                else -> 404 to error(404, "Not found")
            }
        }

        // Legacy "v1/..." endpoints are not used anymore; just answer with an empty object.
        if (segments[0] == "v1") return 200 to JsonObject()

        val collection = segments[0]
        val id = segments.getOrNull(1)?.toIntOrNull()

        return when (method) {
            "GET" -> if (id != null) {
                db.get(collection, id)?.let { 200 to output(collection, it) } ?: (404 to error(404, "Not found"))
            } else {
                200 to JsonArray().apply { query(collection, request).forEach { add(output(collection, it)) } }
            }

            "POST" -> {
                val obj = normalize(body ?: JsonObject())
                obj.remove("id")
                // A food can only be a favorite once per patient
                if (collection == "my-foods") {
                    val existing = db.all(collection).firstOrNull {
                        value(it, "food") == value(obj, "food") && value(it, "patients_id") == value(obj, "patients_id")
                    }
                    if (existing != null) return 200 to output(collection, existing)
                }
                200 to output(collection, db.insert(collection, obj))
            }

            "PUT" -> {
                if (id == null) return 400 to error(400, "Missing id")
                val existing = db.get(collection, id) ?: return 404 to error(404, "Not found")
                val changes = normalize(body ?: JsonObject())
                // PatientUpdateUserIdRequest uses "userId" instead of "user"
                if (changes.has("userId")) { changes.add("user", changes.get("userId")); changes.remove("userId") }
                changes.remove("id")
                // Don't overwrite a stored password with null
                if (changes.has("password") && changes.get("password").isJsonNull) changes.remove("password")
                for ((key, value) in changes.entrySet()) existing.add(key, value)
                200 to output(collection, db.update(collection, id, existing))
            }

            "DELETE" -> if (id != null) {
                val existing = db.get(collection, id) ?: return 404 to error(404, "Not found")
                val out = output(collection, existing)
                db.delete(collection, id)
                200 to out
            } else {
                // e.g. DELETE meal-foods?meal=5
                val matches = query(collection, request)
                matches.forEach { db.delete(collection, it.get("id").asInt) }
                200 to JsonArray().apply { matches.forEach { add(it) } }
            }

            else -> 405 to error(405, "Method not allowed")
        }
    }

    //region Auth
    private fun login(body: JsonObject?): Pair<Int, JsonElement> {
        val identifier = body?.get("identifier")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
        val password = body?.get("password")?.takeIf { !it.isJsonNull }?.asString ?: ""

        val user = db.all("users").firstOrNull {
            (str(it, "username").equals(identifier, true) || str(it, "email").equals(identifier, true)) &&
                    str(it, "password") == password
        } ?: return 400 to error(400, "Identifier or password invalid.")

        return 200 to JsonObject().apply {
            addProperty("jwt", "fake-jwt-" + user.get("id").asInt)
            add("user", output("users", user))
        }
    }
    //endregion

    //region Query
    private fun query(collection: String, request: Request): List<JsonObject> {
        val url = request.url()
        var items: List<JsonObject> = db.all(collection)

        for (name in url.queryParameterNames()) {
            if (name in ignoredQueryParams) continue
            val values = url.queryParameterValues(name).filterNotNull()
            items = items.filter { item -> values.any { matches(item, name, it) } }
        }

        url.queryParameter("_sort")?.let { sort ->
            val parts = sort.split(":")
            val field = parts[0]
            val desc = parts.getOrNull(1)?.equals("desc", true) == true
            items = items.sortedWith { a, b -> compareValues(value(a, field), value(b, field)) }
            if (desc) items = items.reversed()
        }
        return items
    }

    private fun matches(item: JsonObject, param: String, expected: String): Boolean {
        return when {
            param.endsWith("_contains") ->
                value(item, param.removeSuffix("_contains")).contains(expected, ignoreCase = true)
            param.endsWith("_gte") -> compareValues(value(item, param.removeSuffix("_gte")), expected) >= 0
            param.endsWith("_lte") -> compareValues(value(item, param.removeSuffix("_lte")), expected) <= 0
            param.endsWith("_ne") -> compareValues(value(item, param.removeSuffix("_ne")), expected) != 0
            else -> {
                val actual = value(item, param.removeSuffix(".id"))
                // "2026-12-01" and "2026-12-01T00:00:00.000Z" are the same day
                val day = Regex("^\\d{4}-\\d{2}-\\d{2}")
                val da = day.find(actual)?.value
                val de = day.find(expected)?.value
                if (da != null && de != null) da == de else compareValues(actual, expected) == 0
            }
        }
    }

    /** Returns the field as a string; relations (objects) are reduced to their id. */
    private fun value(item: JsonObject, field: String): String {
        val el = item.get(field) ?: return ""
        return when {
            el.isJsonNull -> ""
            el.isJsonObject -> el.asJsonObject.get("id")?.toString() ?: ""
            el.isJsonPrimitive -> el.asString
            else -> el.toString()
        }
    }

    private fun compareValues(a: String, b: String): Int {

        val x = a.toDoubleOrNull()
        val y = b.toDoubleOrNull()
        return if (x != null && y != null) x.compareTo(y) else a.compareTo(b, ignoreCase = true)
    }
    //endregion

    //region Transform
    /** Stores relations as ids and drops derived lists. */
    private fun normalize(obj: JsonObject): JsonObject {
        val result = obj.deepCopy()
        for (key in relations.keys) {
            val el = result.get(key) ?: continue
            if (el.isJsonObject) {
                val id = el.asJsonObject.get("id")
                result.add(key, if (id == null || id.isJsonNull) JsonNull.INSTANCE else id)
            }
        }
        reverseRelations.values.flatMap { it.keys }.forEach { result.remove(it) }
        return result
    }

    /** Populates relations one level deep (like Strapi does) and adds reverse relation lists. */
    private fun output(collection: String, obj: JsonObject, populate: Boolean = true): JsonObject {
        val result = obj.deepCopy()
        result.remove("password")
        if (!populate) return result

        for ((field, target) in relations) {
            val el = result.get(field) ?: continue
            if (el.isJsonPrimitive && el.asJsonPrimitive.isNumber) {
                val related = db.get(target, el.asInt)
                result.add(field, if (related != null) output(target, related, false) else JsonNull.INSTANCE)
            }
        }

        reverseRelations[collection]?.forEach { (field, link) ->
            val (childCollection, backField) = link
            val id = obj.get("id")?.asInt ?: return@forEach
            val children = JsonArray()
            db.all(childCollection).filter { value(it, backField) == id.toString() }
                .forEach { children.add(output(childCollection, it, false)) }
            result.add(field, children)
        }
        return result
    }
    //endregion

    //region Helpers
    private fun readBody(request: Request): JsonObject? {
        val body = request.body() ?: return null
        val buffer = Buffer()
        body.writeTo(buffer)
        val text = buffer.readUtf8()
        if (text.isBlank()) return null
        val el = JsonParser.parseString(text)
        return if (el.isJsonObject) el.asJsonObject else null
    }

    private fun str(obj: JsonObject, field: String): String? =
        obj.get(field)?.takeIf { !it.isJsonNull }?.asString

    private fun error(code: Int, message: String): JsonObject = JsonObject().apply {
        addProperty("statusCode", code)
        addProperty("error", message)
        add("message", JsonArray())
    }

    private fun respond(request: Request, code: Int, body: JsonElement): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(ResponseBody.create(json, body.toString()))
            .build()
    //endregion
}
