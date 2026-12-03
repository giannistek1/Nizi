package nl.stekkinger.nizi.classes.diary

fun ConsumptionResponse.toMealProduct(): Food {
    require(amount > 0 && food_meal_component.foodId > 0)
    val component = food_meal_component
    return Food(
        id = component.foodId,
        amount = amount,
        name = component.name,
        description = component.description,
        kcal = component.kcal / amount,
        protein = component.protein / amount,
        potassium = component.potassium / amount,
        sodium = component.sodium / amount,
        water = component.water / amount,
        fiber = component.fiber / amount,
        portion_size = component.portion_size / amount,
        weight_unit = weight_unit,
        weight_amount = component.portion_size / amount,
        image_url = component.image_url,
        foodId = component.foodId
    )
}
