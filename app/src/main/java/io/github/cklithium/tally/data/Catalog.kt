package io.github.cklithium.tally.data

import io.github.cklithium.tally.data.db.Food
import io.github.cklithium.tally.data.db.Recipe
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.Searchable
import io.github.cklithium.tally.domain.formatNumber
import io.github.cklithium.tally.domain.formatPortions

/** In-memory snapshot of all foods and recipes, used for search and live macro maths. */
class Catalog(foods: List<Food>, recipes: List<Recipe>) {
    val foods: Map<String, Food> = foods.associateBy { it.id }
    val recipes: Map<String, Recipe> = recipes.associateBy { it.id }

    val searchables: List<Searchable> =
        foods.map { Searchable(it.id, Kind.FOOD, it.name, it.aliases) } +
            recipes.map { Searchable(it.id, Kind.RECIPE, it.name, it.tags) }

    fun recipeTotal(r: Recipe): Macros = MacroMath.recipeTotal(r.ingredients) { foods[it]?.per100g }
    fun perPortion(r: Recipe): Macros = MacroMath.perPortion(recipeTotal(r), r.portions)

    /** Live macros for an amount of a food (grams) or recipe (portions, or grams by cooked weight). */
    fun macrosFor(kind: Kind, refId: String?, grams: Double?, portions: Double?): Macros? = when (kind) {
        Kind.FOOD -> foods[refId]?.let { MacroMath.forGrams(it.per100g, grams ?: 0.0) }
        Kind.RECIPE -> recipes[refId]?.let { r ->
            MacroMath.recipeAmount(recipeTotal(r), r.portions, r.cookedWeightG, MacroMath.rawWeight(r.ingredients), portions, grams)
        }
        Kind.QUICK -> null
    }

    /** Batch recipes (tag "batch" or more than one portion) are always logged and planned in portions. */
    fun isBatch(r: Recipe): Boolean = MacroMath.isBatch(r.tags, r.portions)

    fun isBatchRecipe(kind: Kind, refId: String?): Boolean = kind == Kind.RECIPE && recipes[refId]?.let(::isBatch) == true

    /** Portions one batch of a recipe makes; null when it is not a batch recipe. */
    fun batchPortions(recipeId: String): Int? = recipes[recipeId]?.takeIf(::isBatch)?.portions

    /** kcal per gram when eaten by weight: foods, and recipes by cooked (else raw) weight. */
    fun kcalPerGram(kind: Kind, refId: String?): Double? = when (kind) {
        Kind.FOOD -> foods[refId]?.per100g?.kcal?.div(100.0)
        Kind.RECIPE -> recipes[refId]?.let { r ->
            val w = r.cookedWeightG ?: MacroMath.rawWeight(r.ingredients)
            if (w > 0) recipeTotal(r).kcal / w else null
        }
        Kind.QUICK -> null
    }

    fun nameOf(kind: Kind, refId: String?): String? = when (kind) {
        Kind.FOOD -> foods[refId]?.name
        Kind.RECIPE -> recipes[refId]?.name
        Kind.QUICK -> null
    }

    companion object {
        val EMPTY = Catalog(emptyList(), emptyList())

        /** "150 g", "1 portion", "1 egg" style amount text. */
        fun amountText(grams: Double?, portions: Double?, food: Food? = null): String = when {
            portions != null -> formatPortions(portions)
            grams != null -> food?.units?.firstOrNull { MacroMath.nearlyEqual(it.grams, grams) }?.label?.let { "$it · ${formatNumber(grams)} g" }
                ?: "${formatNumber(grams)} g"
            else -> ""
        }
    }
}
