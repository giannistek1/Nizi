package nl.stekkinger.nizi.classes.diary

import nl.stekkinger.nizi.classes.weight_unit.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class MealFoodImportTest {
    private fun consumption(amount: Float, foodId: Int = 42) = ConsumptionResponse(
        amount = amount,
        date = "2026-12-03",
        meal_time = "Lunch",
        patient = PatientDiary(gender = "", date_of_birth = ""),
        weight_unit = WeightUnit(1, "gram", "g"),
        food_meal_component = FoodMealComponent(
            id = 99, name = "Food", description = "", kcal = 150f,
            protein = 6f, potassium = 3f, sodium = 1.5f, water = 90f,
            fiber = 4.5f, portion_size = 300f, image_url = "", foodId = foodId
        )
    )

    @Test
    fun preservesFoodIdentityAndConsumedNutrition() {
        val food = consumption(1.5f).toMealProduct()
        assertEquals(42, food.id)
        assertEquals(1.5f, food.amount, 0f)
        assertEquals(150f, food.kcal * food.amount, 0.001f)
        assertEquals(6f, food.protein * food.amount, 0.001f)
        assertEquals(3f, food.potassium * food.amount, 0.001f)
        assertEquals(1.5f, food.sodium * food.amount, 0.001f)
        assertEquals(90f, food.water * food.amount, 0.001f)
        assertEquals(4.5f, food.fiber * food.amount, 0.001f)
        assertEquals(300f, food.portion_size * food.amount, 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroPortions() {
        consumption(0f).toMealProduct()
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEntriesWithoutFoodIdentity() {
        consumption(1f, 0).toMealProduct()
    }
}
