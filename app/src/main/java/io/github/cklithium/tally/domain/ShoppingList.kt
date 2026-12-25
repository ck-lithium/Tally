package io.github.cklithium.tally.domain

import java.time.LocalDate

/** Everyday shopping groups, by what a food is bought for rather than its largest macro. */
enum class FoodGroup(val label: String) {
    PROTEINS("Proteins"), CARBS("Carbs"), FRUIT_VEG("Fruit and vegetables"), FATS("Fats"), OTHER("Other");

    companion object {
        /** Group of a food's category; the user's own categories go to [OTHER]. */
        fun of(category: String): FoodGroup = when (category.trim().lowercase()) {
            "meat & fish", "eggs & dairy", "protein" -> PROTEINS
            "carbs", "legumes" -> CARBS
            "fruit", "vegetables" -> FRUIT_VEG
            "fats" -> FATS
            else -> OTHER
        }
    }
}

/** A dish on the shopping list: its whole-recipe ingredients, cooked [count] times. */
data class ShoppingDish(val ingredients: List<Ingredient>, val count: Int)

/** One food to buy. [grams] is what the dishes need; [single] when it was also picked on its own. */
data class ShoppingRow(val foodId: String, val grams: Double, val single: Boolean, val boughtGrams: Double?) {
    /** Bought, and no dish added since needs more of it. */
    val bought: Boolean get() = boughtGrams != null && grams <= boughtGrams + 1e-6
}

/** Portions of a recipe shopped for on [since]. */
data class ShoppedDish(val recipeId: String, val portions: Double, val since: LocalDate)

object ShoppingList {
    /** The foods of all [dishes] summed, and the [singles], once each. */
    fun rows(dishes: List<ShoppingDish>, singles: Set<String>, bought: Map<String, Double>): List<ShoppingRow> {
        val grams = LinkedHashMap<String, Double>()
        dishes.forEach { d -> d.ingredients.forEach { i -> grams.merge(i.foodId, i.grams * d.count, Double::plus) } }
        return (grams.keys + singles).map { ShoppingRow(it, grams[it] ?: 0.0, it in singles, bought[it]) }
    }

    /** Shopped dishes with portions not planned or eaten since the shopping day. */
    fun toCook(shopped: List<ShoppedDish>, used: List<DayMeal>): Set<String> =
        shopped.filter { s ->
            used.filter { it.recipeId == s.recipeId && !it.date.isBefore(s.since) }.sumOf { it.portions ?: 0.0 } < s.portions - 1e-6
        }.map { it.recipeId }.toSet()
}
