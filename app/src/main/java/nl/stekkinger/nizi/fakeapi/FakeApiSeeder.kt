package nl.stekkinger.nizi.fakeapi

import android.database.sqlite.SQLiteDatabase
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Demo data for the fake API.
 *
 * Login accounts (password = username):
 *  - doctor   (Doctor)
 *  - patient  (Patient, has dietary guidelines, feedback and a few foods)
 */
object FakeApiSeeder {
    private val gson = Gson()

    fun now(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(Date())
    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun obj(vararg pairs: Pair<String, Any?>): JsonObject =
        gson.toJsonTree(mapOf(*pairs)).asJsonObject

    fun seed(store: FakeApiDatabase, db: SQLiteDatabase) {
        fun add(collection: String, o: JsonObject) { store.insert(collection, o, db) }

        // Roles
        add("roles", obj("id" to 1, "name" to "Patient", "description" to "Patient", "type" to "patient"))
        add("roles", obj("id" to 2, "name" to "Doctor", "description" to "Doctor", "type" to "doctor"))

        // Weight units
        add("weight-units", obj("id" to 1, "unit" to "calorien", "short" to "kcal"))
        add("weight-units", obj("id" to 2, "unit" to "gram", "short" to "gr"))
        add("weight-units", obj("id" to 3, "unit" to "milligram", "short" to "mg"))
        add("weight-units", obj("id" to 4, "unit" to "milliliter", "short" to "ml"))

        // Dietary restrictions
        add("dietary-restrictions", obj("id" to 1, "description" to "Calorieinname", "plural" to "Calorien", "weight_unit" to 1))
        add("dietary-restrictions", obj("id" to 2, "description" to "Eiwitinname", "plural" to "Eiwitten", "weight_unit" to 2))
        add("dietary-restrictions", obj("id" to 3, "description" to "Kaliuminname", "plural" to "Kalium", "weight_unit" to 3))
        add("dietary-restrictions", obj("id" to 4, "description" to "Vochtinname", "plural" to "Vocht", "weight_unit" to 4))
        add("dietary-restrictions", obj("id" to 5, "description" to "Natriuminname", "plural" to "Natrium", "weight_unit" to 3))
        add("dietary-restrictions", obj("id" to 6, "description" to "Vezelinname", "plural" to "Vezels", "weight_unit" to 2))

        // Users
        add("users", user(1, "doctor", "doctor@nizi.nl", "Dokter", "Nizi", 2, doctor = 1))
        add("users", user(2, "patient", "patient@nizi.nl", "Bas", "Bastest", 1, patient = 1))
        add("users", user(3, "abraham", "abraham@nizi.nl", "Abraham", "Abtesto", 1, patient = 2))
        add("users", user(4, "loesie", "loesie@nizi.nl", "Loesie", "Poesie", 1, patient = 3))

        // Doctors
        add("doctors", obj("id" to 1, "location" to "Ziekenhuis Nizi", "user" to 1))

        // Patients
        add("patients", obj("id" to 1, "gender" to "male", "date_of_birth" to "2000-01-01", "doctor" to 1, "user" to 2))
        add("patients", obj("id" to 2, "gender" to "male", "date_of_birth" to "1985-05-12", "doctor" to 1, "user" to 3))
        add("patients", obj("id" to 3, "gender" to "female", "date_of_birth" to "1992-09-23", "doctor" to 1, "user" to 4))

        // Dietary managements (patient 1)
        val diets = listOf(1 to (0 to 2500), 2 to (70 to 150), 3 to (2000 to 3000), 4 to (1000 to 2000), 5 to (0 to 6000), 6 to (20 to 40))
        diets.forEachIndexed { i, (restriction, range) ->
            add("dietary-managements", obj("id" to i + 1, "dietary_restriction" to restriction,
                "minimum" to range.first, "maximum" to range.second, "is_active" to true, "patient" to 1))
        }

        foods().forEach { add("foods", it) }
        seedExtras(::add)
    }

    /** Seeded foods. Also synced into an existing database on every app start (see FakeApiDatabase.onOpen). */
    fun foods(): List<JsonObject> {
        val list = arrayListOf<JsonObject>()
        fun add(@Suppress("UNUSED_PARAMETER") collection: String, o: JsonObject) { list.add(o) }

        // Foods
        add("foods", food(1, "Appel (Elstar)", "Elstar appel", 52f, 0.3f, 0.107f, 0.001f, 86f, 2.4f, 100f, 2,
            "https://fruitmasters.com/wp-content/uploads/2020/04/2020_Packshot_Elstar_500x500px-300x300.png", "08721569351915"))
        add("foods", food(2, "Volle melk (Campina)", "Volle melk van Campina", 63f, 3.4f, 0.15f, 0.045f, 88f, 0f, 250f, 4,
            "https://www.campina.nl/sites/rfc/files/styles/product_hero_md/public/media/images/13798%20Campina%20Melk%20Packshots_Verse%20Volle%20Melk%200%2C5L%204000x4000_v1.png", "8713300002712"))
        add("foods", food(3, "Volkoren brood", "Snee volkoren brood", 85f, 3.6f, 0.09f, 0.16f, 13f, 2.3f, 35f, 2, "", "8710400000003"))
        add("foods", food(4, "Banaan", "Banaan, middelgroot", 89f, 1.1f, 0.358f, 0.001f, 75f, 2.6f, 120f, 2, "https://pngimg.com/uploads/banana/banana_PNG842.png", "8710400000004"))
        add("foods", food(5, "Kipfilet", "Kipfilet, gebakken", 165f, 31f, 0.256f, 0.074f, 65f, 0f, 100f, 2, "", "8710400000005"))
        add("foods", food(6, "Water", "Kraanwater", 0f, 0f, 0f, 0f, 250f, 0f, 250f, 4, "https://www.lunch.nl/wp-content/uploads/2020/12/lunchnl-spa-blauw.jpg", "5410013128700"))

        // Values per 100 g / 100 ml (potassium & sodium in grams), portion_size = typical portion
        add("foods", food(7, "Wit brood", "Snee wit brood", 250f, 8.5f, 0.11f, 0.45f, 37f, 2.7f, 35f, 2, "", "8710400000007"))
        add("foods", food(8, "Bruin brood", "Snee bruin brood", 240f, 9.5f, 0.2f, 0.42f, 38f, 5.5f, 35f, 2, "", "8710400000008"))
        add("foods", food(9, "Beenham", "Beenham, plakje", 110f, 18f, 0.3f, 1.1f, 72f, 0f, 20f, 2, "", "8710400000009"))
        add("foods", food(10, "Achterham", "Achterham, plakje", 105f, 19f, 0.29f, 1.0f, 73f, 0f, 20f, 2, "", "8710400000010"))
        add("foods", food(11, "Goudse kaas 48+", "Jong belegen Goudse kaas, plak", 356f, 25f, 0.08f, 0.8f, 40f, 0f, 20f, 2, "", "8710400000011"))
        add("foods", food(12, "Smeerkaas 20+", "Smeerkaas light", 180f, 13f, 0.15f, 1.0f, 65f, 0f, 15f, 2, "", "8710400000012"))
        add("foods", food(13, "Halfvolle melk", "Halfvolle melk", 46f, 3.5f, 0.16f, 0.044f, 89f, 0f, 250f, 4, "", "8710400000013"))
        add("foods", food(14, "Karnemelk", "Karnemelk", 37f, 3.3f, 0.15f, 0.05f, 91f, 0f, 250f, 4, "", "8710400000014"))
        add("foods", food(15, "Spa Rood", "Bruisend mineraalwater", 0f, 0f, 0f, 0.01f, 250f, 0f, 250f, 4, "https://shinzo.nl/wp-content/uploads/2023/06/spa-rood-intense.png", "5410013137016"))
        add("foods", food(16, "Ei (gekookt)", "Kippenei, gekookt", 140f, 12.5f, 0.13f, 0.14f, 75f, 0f, 55f, 2, "", "8710400000016"))
        add("foods", food(17, "Roomboter", "Roomboter, ongezouten", 740f, 0.7f, 0.02f, 0.01f, 16f, 0f, 5f, 2, "", "8710400000017"))
        add("foods", food(18, "Halvarine", "Halvarine voor op brood", 350f, 0f, 0.01f, 0.4f, 60f, 0f, 5f, 2, "", "8710400000018"))
        add("foods", food(19, "Pindakaas", "Pindakaas", 620f, 25f, 0.6f, 0.4f, 1f, 7f, 15f, 2, "", "8710400000019"))
        add("foods", food(20, "Hagelslag (puur)", "Pure chocoladehagelslag", 490f, 5f, 0.4f, 0.01f, 1f, 6f, 15f, 2, "", "8710400000020"))
        add("foods", food(21, "Yoghurt (halfvol)", "Halfvolle yoghurt", 47f, 4f, 0.17f, 0.05f, 88f, 0f, 150f, 2, "", "8710400000021"))
        add("foods", food(22, "Sinaasappel", "Sinaasappel", 47f, 0.9f, 0.18f, 0f, 87f, 2.4f, 130f, 2, "", "8710400000022"))
        add("foods", food(23, "Aardappelen (gekookt)", "Aardappelen, gekookt", 80f, 1.8f, 0.38f, 0.005f, 79f, 1.8f, 200f, 2, "", "8710400000023"))
        add("foods", food(24, "Witte rijst (gekookt)", "Witte rijst, gekookt", 130f, 2.7f, 0.035f, 0.001f, 68f, 0.4f, 150f, 2, "", "8710400000024"))
        add("foods", food(25, "Broccoli (gekookt)", "Broccoli, gekookt", 35f, 2.4f, 0.29f, 0.04f, 89f, 3.3f, 150f, 2, "", "8710400000025"))
        add("foods", food(26, "Koffie (zwart)", "Zwarte koffie", 2f, 0.1f, 0.09f, 0.002f, 99f, 0f, 125f, 4, "", "8710400000026"))
        add("foods", food(27, "Thee", "Thee zonder suiker", 1f, 0f, 0.02f, 0.003f, 150f, 0f, 150f, 4, "", "8710400000027"))

        return list
    }

    private fun seedExtras(add: (String, JsonObject) -> Unit) {
        // Feedback (patient 1)
        add("feedbacks", obj("id" to 1, "title" to "Gesprek samenvatting",
            "comment" to "Even beter op uw eiwit-inname letten!", "date" to "2024-01-01",
            "is_read" to false, "patient" to 1, "doctor" to 1))

        // Example consumption for today (patient 1)
        add("consumptions", obj("id" to 1, "amount" to 1f, "date" to today(), "meal_time" to "Ontbijt",
            "patient" to 1, "weight_unit" to 2, "food_meal_component" to component(1, "Appel (Elstar)", "Elstar appel",
                52f, 0.3f, 0.107f, 0.001f, 86f, 2.4f, 100f,
                "https://fruitmasters.com/wp-content/uploads/2020/04/2020_Packshot_Elstar_500x500px-300x300.png", 1)))
    }

    private fun user(id: Int, username: String, email: String, first: String, last: String, role: Int,
                     patient: Int? = null, doctor: Int? = null) = obj(
        "id" to id, "username" to username, "email" to email, "password" to username,
        "first_name" to first, "last_name" to last, "role" to role, "patient" to patient, "doctor" to doctor,
        "provider" to "local", "confirmed" to true, "blocked" to false
    )

    private fun component(id: Int, name: String, desc: String, kcal: Float, protein: Float, potassium: Float,
                          sodium: Float, water: Float, fiber: Float, portion: Float, image: String, foodId: Int) =
        obj("id" to id, "name" to name, "description" to desc, "kcal" to kcal, "protein" to protein,
            "potassium" to potassium, "sodium" to sodium, "water" to water, "fiber" to fiber,
            "portion_size" to portion, "image_url" to image, "foodId" to foodId)

    private fun food(id: Int, name: String, desc: String, kcal: Float, protein: Float, potassium: Float,
                     sodium: Float, water: Float, fiber: Float, portion: Float, weightUnit: Int, image: String, barcode: String) =
        obj("id" to id, "name" to name, "weight_unit" to weightUnit, "my_food" to 0, "barcode" to barcode,
            "food_meal_component" to component(id, name, desc, kcal, protein, potassium, sodium, water, fiber, portion, image, id))
}
