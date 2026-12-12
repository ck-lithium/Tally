package io.github.cklithium.tally.domain

import kotlinx.serialization.Serializable

/** The only four numbers Tally tracks. */
@Serializable
data class Macros(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
    operator fun minus(o: Macros) = Macros(kcal - o.kcal, protein - o.protein, carbs - o.carbs, fat - o.fat)
    operator fun times(f: Double) = Macros(kcal * f, protein * f, carbs * f, fat * f)
    operator fun div(d: Double) = if (d == 0.0) ZERO else Macros(kcal / d, protein / d, carbs / d, fat / d)

    companion object {
        val ZERO = Macros()
    }
}

@Serializable
data class FoodUnit(val label: String, val grams: Double)

/** Grams of one food in the WHOLE recipe. */
@Serializable
data class Ingredient(val foodId: String, val grams: Double)

@Serializable
enum class Source { SEED, USER }

@Serializable
enum class Kind { FOOD, RECIPE, QUICK }

/** A food or recipe placed on a weekday of a week template. Foods use grams, recipes portions. */
@Serializable
data class TemplateItem(
    val dayOfWeek: Int, // 1 = Monday … 7 = Sunday
    val slot: Slot,
    val kind: Kind,
    val refId: String,
    val portions: Double? = null,
    val grams: Double? = null,
)
