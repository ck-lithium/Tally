package io.github.cklithium.tally.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/** All macro arithmetic. Pure Kotlin: no Android imports, fully unit-tested. Compute in full precision, round only for display. */
object MacroMath {

    /** macros = per100g × grams / 100 */
    fun forGrams(per100g: Macros, grams: Double): Macros = per100g * (grams / 100.0)

    /** Sum of all ingredients. Ingredients whose food no longer exists count as zero. */
    fun recipeTotal(ingredients: List<Ingredient>, per100gById: (String) -> Macros?): Macros =
        ingredients.fold(Macros.ZERO) { acc, ing ->
            acc + (per100gById(ing.foodId)?.let { forGrams(it, ing.grams) } ?: Macros.ZERO)
        }

    /** Raw weight of all ingredients together. */
    fun rawWeight(ingredients: List<Ingredient>): Double = ingredients.sumOf { it.grams }

    fun perPortion(total: Macros, portions: Int): Macros = if (portions <= 0) total else total / portions.toDouble()

    /** total × gramsEaten / cookedWeightG */
    fun byCookedWeight(total: Macros, cookedWeightG: Double, gramsEaten: Double): Macros =
        if (cookedWeightG <= 0.0) Macros.ZERO else total * (gramsEaten / cookedWeightG)

    /**
     * Macros of a recipe for an amount given either in portions or, when the recipe has a cooked
     * weight (else its raw weight), in grams.
     */
    fun recipeAmount(total: Macros, portions: Int, cookedWeightG: Double?, rawWeightG: Double, eatenPortions: Double?, eatenGrams: Double?): Macros = when {
        eatenPortions != null -> perPortion(total, portions) * eatenPortions
        eatenGrams != null -> byCookedWeight(total, cookedWeightG ?: rawWeightG, eatenGrams)
        else -> Macros.ZERO
    }

    fun sum(items: Iterable<Macros>): Macros = items.fold(Macros.ZERO, Macros::plus)

    /** target − eaten; negative means over. */
    fun remaining(target: Macros, eaten: Macros): Macros = target - eaten

    /** Share of a daily target, 0..∞ (1.0 = 100 %). */
    fun share(value: Double, target: Double): Double = if (target <= 0.0) 0.0 else value / target

    /** Carbs that fill the kcal left after protein (4 kcal/g) and fat (9 kcal/g). */
    fun autoCarbs(kcal: Double, protein: Double, fat: Double): Double =
        ((kcal - protein * 4 - fat * 9) / 4).coerceAtLeast(0.0)

    /** Display rounding: kcal to the nearest 10. */
    fun roundKcal(kcal: Double): Int = (kcal / 10.0).roundToInt() * 10

    /** Display rounding: grams to 1 g. */
    fun roundGrams(g: Double): Int = g.roundToInt()

    /** Scale a quantity when cooking [cooking] portions of a recipe written for [portions]. */
    fun scale(grams: Double, portions: Int, cooking: Double): Double =
        if (portions <= 0) grams else grams * cooking / portions

    fun nearlyEqual(a: Double, b: Double) = abs(a - b) < 1e-6
}
