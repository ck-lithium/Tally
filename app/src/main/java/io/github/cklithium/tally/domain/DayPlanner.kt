package io.github.cklithium.tally.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One recipe at a set number of portions, as "Suggest a day" can place it. */
data class MealOption(val recipeId: String, val portions: Double, val macros: Macros)

data class DayPlanInput(
    val target: Macros,
    val tolerance: Double,
    /** Already eaten plus the planned items that stay. */
    val fixed: Macros,
    /** Slots to fill. Breakfast, lunch and dinner get one recipe each; Snacks gets 0–2. */
    val fill: Set<Slot>,
    val options: Map<Slot, List<MealOption>>,
    /** Batch recipes planned on a neighbouring day: their boxes are cooked anyway. */
    val batchNearby: Set<String> = emptySet(),
    /** Dinners planned or eaten within 3 days of this one. */
    val recentDinners: Set<String> = emptySet(),
    /** 1.0 = used most recently, towards 0 = longer ago; absent = not used lately. */
    val recency: Map<String, Double> = emptyMap(),
    /** Recipes already on this day, not repeated. */
    val alreadyPlanned: Set<String> = emptySet(),
)

data class DaySuggestion(val meals: List<Pair<Slot, MealOption>>, val total: Macros, val score: Double)

/**
 * "Suggest a day": brute force over the candidate recipes per slot (≤ ~30 each), pruning any partial
 * day already over the upper bound. A day is valid when its kcal are within [target − 150,
 * target + tolerance] and protein ≥ target − 10 g. Valid days are scored (lower is better) on
 * closeness to the kcal target, protein above the minimum, reuse of cooked batches and recently
 * used recipes; repeating a dinner from the last 3 days is avoided when another dinner exists.
 * Deterministic: equal scores are ordered by recipe ids.
 */
object DayPlanner {
    const val LOWER_MARGIN = 150.0
    const val MAX_OPTIONS_PER_SLOT = 30
    const val MAX_SNACKS = 2

    private val MAINS = listOf(Slot.BREAKFAST, Slot.LUNCH, Slot.DINNER)
    private const val EPS = 1e-6

    /** Every valid day, best first, with at most one day per combination of main meals. */
    fun suggest(input: DayPlanInput): List<DaySuggestion> {
        val lower = input.target.kcal - LOWER_MARGIN
        val upper = input.target.kcal + input.tolerance
        val minProtein = input.target.protein - MacroMath.PROTEIN_SLACK

        fun candidates(slot: Slot): List<MealOption> {
            var list = input.options[slot].orEmpty()
                .filter { it.recipeId !in input.alreadyPlanned }
                .distinctBy { it.recipeId }
            if (slot == Slot.DINNER) list.filter { it.recipeId !in input.recentDinners }.let { if (it.isNotEmpty()) list = it }
            return list
                .sortedWith(compareByDescending<MealOption> { input.recency[it.recipeId] ?: 0.0 }.thenBy { it.recipeId })
                .take(MAX_OPTIONS_PER_SLOT)
                .sortedWith(compareBy<MealOption> { it.macros.kcal }.thenBy { it.recipeId })
        }

        val mains = MAINS.filter { it in input.fill }.map { it to candidates(it) }.filter { it.second.isNotEmpty() }
        val snackCombos: List<List<MealOption>> = if (Slot.SNACK in input.fill) {
            val s = candidates(Slot.SNACK)
            // 0, 1 or MAX_SNACKS (= 2) different snacks.
            (listOf(emptyList<MealOption>()) + s.map { listOf(it) } +
                s.indices.flatMap { i -> (i + 1 until s.size).map { j -> listOf(s[i], s[j]) } })
                .sortedWith(compareBy<List<MealOption>> { c -> c.sumOf { it.macros.kcal } }.thenBy { c -> c.joinToString { it.recipeId } })
        } else listOf(emptyList())
        if (mains.isEmpty() && snackCombos.all { it.isEmpty() }) return emptyList()

        val best = HashMap<List<String>, DaySuggestion>()
        val chosen = ArrayList<Pair<Slot, MealOption>>()

        fun leaf(sum: Macros) {
            val usedIds = chosen.map { it.second.recipeId }.toSet()
            for (combo in snackCombos) {
                val total = sum + MacroMath.sum(combo.map { it.macros })
                if (total.kcal > upper + EPS) break // combos are sorted by kcal
                if (total.kcal < lower - EPS || total.protein < minProtein - EPS) continue
                if (combo.any { it.recipeId in usedIds }) continue
                val meals = chosen.toList() + combo.map { Slot.SNACK to it }
                if (meals.isEmpty()) continue
                val s = score(input, meals, total, minProtein)
                val key = chosen.map { it.second.recipeId }
                val old = best[key]
                if (old == null || s < old.score - EPS || (abs(s - old.score) <= EPS && ids(meals) < ids(old.meals))) {
                    best[key] = DaySuggestion(meals, total, s)
                }
            }
        }

        fun walk(i: Int, sum: Macros) {
            if (i == mains.size) return leaf(sum)
            val (slot, options) = mains[i]
            for (o in options) {
                val next = sum + o.macros
                if (next.kcal > upper + EPS) break // options are sorted by kcal: the rest are bigger
                if (chosen.any { it.second.recipeId == o.recipeId }) continue
                chosen += slot to o
                walk(i + 1, next)
                chosen.removeAt(chosen.size - 1)
            }
        }
        walk(0, input.fixed)

        return best.values.sortedWith(compareBy<DaySuggestion> { it.score }.thenBy { ids(it.meals) })
    }

    /** Lower is better. Each 50 kcal from the target costs 1; protein, batch reuse and recency earn up to a few points. */
    private fun score(input: DayPlanInput, meals: List<Pair<Slot, MealOption>>, total: Macros, minProtein: Double): Double {
        var s = abs(total.kcal - input.target.kcal) / 50.0
        s -= min(max(total.protein - minProtein, 0.0), 30.0) / 10.0
        meals.forEach { (_, m) ->
            if (m.recipeId in input.batchNearby) s -= 2.0
            s -= 1.5 * (input.recency[m.recipeId] ?: 0.0)
        }
        return s
    }

    private fun ids(meals: List<Pair<Slot, MealOption>>) = meals.joinToString("|") { "${it.first.ordinal}:${it.second.recipeId}" }

    /** Page [page] (0-based) of [perPage] suggestions, wrapping around at the end. */
    fun page(all: List<DaySuggestion>, page: Int, perPage: Int = 3): List<DaySuggestion> {
        if (all.isEmpty()) return emptyList()
        val pages = (all.size + perPage - 1) / perPage
        val p = ((page % pages) + pages) % pages
        return all.drop(p * perPage).take(perPage)
    }
}
