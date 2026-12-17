package io.github.cklithium.tally.domain

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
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

    // ---------------------------------------------------------------------------------------------
    // "Fits my day": what a candidate costs, what is left of the day, and how the two compare.
    // ---------------------------------------------------------------------------------------------

    /** Comparisons allow for floating-point noise, so "exactly at the limit" counts as at the limit. */
    private const val EPS = 1e-6

    const val MIN_TOLERANCE_KCAL = 50.0
    const val TOLERANCE_SHARE = 0.05
    const val HIGH_PROTEIN_PER_100_KCAL = 8.0

    /** A fix must land the day within [target − 200, target + tolerance]. */
    const val FIX_LOWER_MARGIN = 200.0

    /** Protein counts as met within 10 g of the target. */
    const val PROTEIN_SLACK = 10.0

    /** Smaller-portion hints never go below half a portion. */
    const val MIN_HINT_PORTIONS = 0.5

    /** A cooked batch is eaten within 4 days (the cooking day and the 3 after it). */
    const val BATCH_DAYS = 4L

    /** max(50, 5 % of the kcal target), unless the user set their own value. */
    fun tolerance(targetKcal: Double, customKcal: Double? = null): Double =
        customKcal?.takeIf { it >= 0.0 && it.isFinite() } ?: max(MIN_TOLERANCE_KCAL, targetKcal * TOLERANCE_SHARE)

    /** A recipe costs one portion's share of the whole recipe per portion eaten; never the whole batch. */
    fun recipeCost(total: Macros, portions: Int, amountPortions: Double): Macros = perPortion(total, portions) * amountPortions

    /** A recipe eaten by weight: recipeTotal × grams / cookedWeightG. */
    fun recipeCostByWeight(total: Macros, cookedWeightG: Double, grams: Double): Macros = byCookedWeight(total, cookedWeightG, grams)

    /** A food: per100g × grams / 100. */
    fun foodCost(per100g: Macros, grams: Double): Macros = forGrams(per100g, grams)

    /** A recipe tagged "batch", or one that makes more than one portion, is logged and planned per portion. */
    fun isBatch(tags: List<String>, portions: Int): Boolean = portions > 1 || tags.any { it.trim().equals("batch", ignoreCase = true) }

    /**
     * Planned items that still hold kcal back: not ticked yet, not the item being swapped, and, when
     * planning into a slot, not the pending items of that slot (they are what is being chosen between).
     */
    fun reservedPlans(plans: List<PlannedCost>, excludeId: String? = null, planningSlot: Slot? = null): List<PlannedCost> =
        plans.filter { !it.ticked && it.id != excludeId && it.slot != planningSlot }

    /**
     * What is left of a day: availableKcal = target − eaten − reservedPlans. With [reservePlans] off,
     * planned meals are ignored and available = target − eaten.
     */
    fun dayBudget(
        target: Macros,
        eaten: Macros,
        plans: List<PlannedCost>,
        tolerance: Double,
        reservePlans: Boolean = true,
        excludeId: String? = null,
        planningSlot: Slot? = null,
    ): DayBudget {
        val reserved = if (reservePlans) reservedPlans(plans, excludeId, planningSlot) else emptyList()
        return DayBudget(
            target = target,
            eaten = eaten,
            reserved = sum(reserved.map { it.macros }),
            reservedSlots = reserved.map { it.slot }.distinct().sortedBy { it.ordinal },
            tolerance = tolerance,
        )
    }

    /** Fits: cost ≤ available. Tight: up to [tolerance] over. Over: more than that. */
    fun fitStatus(cost: Double, available: Double, tolerance: Double): FitStatus = when {
        cost <= available + EPS -> FitStatus.FITS
        cost <= available + tolerance + EPS -> FitStatus.TIGHT
        else -> FitStatus.OVER
    }

    /**
     * For an Over recipe: the largest amount in steps of ¼ portion, at least ½ portion and below the
     * current amount, that would Fit. Null when even ½ portion does not fit.
     */
    fun portionHint(perPortionKcal: Double, amountPortions: Double, availableKcal: Double): Double? {
        if (perPortionKcal <= 0.0) return null
        val quarters = floor(availableKcal / perPortionKcal * 4 + EPS) / 4
        return quarters.takeIf { it >= MIN_HINT_PORTIONS - EPS && it < amountPortions - EPS }
    }

    /** For an Over food (or recipe by weight): the largest amount, rounded down to 10 g, that would Fit. */
    fun gramsHint(kcalPerGram: Double, grams: Double, availableKcal: Double): Double? {
        if (kcalPerGram <= 0.0) return null
        val g = floor(availableKcal / kcalPerGram / 10 + EPS) * 10
        return g.takeIf { it >= 10.0 && it < grams - EPS }
    }

    /** Grams of protein per 100 kcal; 0 for something without kcal. */
    fun proteinPer100kcal(m: Macros): Double = if (m.kcal <= 0.0) 0.0 else m.protein / m.kcal * 100

    fun isHighProtein(m: Macros): Boolean = m.kcal > 0.0 && proteinPer100kcal(m) >= HIGH_PROTEIN_PER_100_KCAL - EPS

    /**
     * Order for the add sheet before the user types: batch boxes still in the fridge first (Lunch
     * only), then Fits, Tight, Over; within each, recent and frequent items, then higher protein
     * density. Stable, so equal items keep their incoming order.
     */
    fun <T> browseOrder(
        items: List<T>,
        status: (T) -> FitStatus,
        familiar: (T) -> Boolean,
        density: (T) -> Double,
        boxesFirst: (T) -> Boolean = { false },
    ): List<T> = items.sortedWith(
        compareBy<T>({ if (boxesFirst(it)) 0 else 1 }, { status(it).ordinal }, { if (familiar(it)) 0 else 1 })
            .thenByDescending(density),
    )

    /**
     * Up to [limit] one-change fixes for a planned day that is over: swap one pending item for another
     * recipe tagged for its slot (one portion), or make one pending item ¾ or ½ as big. Pinned items
     * are left alone. Only fixes landing within [target − 200, target + tolerance] are kept, ranked by
     * protein (≥ target − 10 g first), then fixes that leave cooked batch recipes alone, then the
     * smallest change in kcal.
     */
    fun planFixes(
        target: Macros,
        tolerance: Double,
        day: Macros,
        items: List<FixItem>,
        alternatives: List<FixAlternative>,
        limit: Int = 3,
    ): List<PlanFix> {
        val lower = target.kcal - FIX_LOWER_MARGIN
        val upper = target.kcal + tolerance
        val fixes = mutableListOf<PlanFix>()
        fun consider(item: FixItem, kind: FixKind, recipeId: String?, factor: Double, newMacros: Macros) {
            val after = day - item.macros + newMacros
            if (after.kcal < lower - EPS || after.kcal > upper + EPS) return
            fixes += PlanFix(
                itemId = item.id, kind = kind, recipeId = recipeId, factor = factor, newMacros = newMacros,
                dayAfter = after, deltaKcal = after.kcal - day.kcal,
                proteinOk = after.protein >= target.protein - PROTEIN_SLACK - EPS, touchesBatch = item.batch,
            )
        }
        items.filter { !it.pinned }.forEach { item ->
            alternatives.filter { item.slot in it.slots && it.recipeId != item.refId }
                .forEach { alt -> consider(item, FixKind.SWAP, alt.recipeId, 1.0, alt.macros) }
            listOf(0.75, 0.5).forEach { f -> consider(item, FixKind.SMALLER, null, f, item.macros * f) }
        }
        return fixes.sortedWith(
            compareBy<PlanFix>({ if (it.proteinOk) 0 else 1 }, { if (it.touchesBatch) 1 else 0 }, { abs(it.deltaKcal) })
                .thenBy { it.itemId }.thenBy { it.kind }.thenBy { it.recipeId ?: "" }.thenByDescending { it.factor },
        ).take(limit)
    }

    /**
     * Boxes left per recipe on [on]: the latest batch cooked within [BATCH_DAYS] days, minus the
     * portions of that recipe logged from its cooking day on. Finished or expired batches are absent.
     */
    fun boxesLeft(batches: List<BatchInfo>, logged: List<LoggedPortion>, on: LocalDate): Map<String, Double> =
        batches.filter { !it.date.isAfter(on) && on.isBefore(it.date.plusDays(BATCH_DAYS)) }
            .groupBy { it.recipeId }
            .mapValues { (_, list) -> list.maxWith(compareBy<BatchInfo> { it.date }.thenBy { it.order }) }
            .mapValues { (recipeId, b) ->
                val end = b.date.plusDays(BATCH_DAYS)
                b.portions - logged.filter { it.recipeId == recipeId && !it.date.isBefore(b.date) && it.date.isBefore(end) }.sumOf { it.portions }
            }
            .filterValues { it > EPS }
}

enum class FitStatus { FITS, TIGHT, OVER }

/** A planned item as the day budget sees it: its live cost and whether it has been ticked (eaten). */
data class PlannedCost(val id: String, val slot: Slot, val macros: Macros, val ticked: Boolean)

/** What is left of a day for the meal being added or planned. */
data class DayBudget(
    val target: Macros,
    val eaten: Macros,
    /** Pending planned meals held back from what is available. */
    val reserved: Macros,
    val reservedSlots: List<Slot>,
    val tolerance: Double,
) {
    val availableKcal: Double get() = target.kcal - eaten.kcal - reserved.kcal
    val proteinToGo: Double get() = max(0.0, target.protein - eaten.protein - reserved.protein)

    fun status(costKcal: Double): FitStatus = MacroMath.fitStatus(costKcal, availableKcal, tolerance)

    /** The day (eaten plus reserved plans) after adding [cost]. */
    fun after(cost: Macros): Macros = eaten + reserved + cost
}

/** A pending planned item a fix may change, with its live cost; [batch] marks a cooked batch recipe. */
data class FixItem(
    val id: String,
    val slot: Slot,
    val refId: String,
    val macros: Macros,
    val batch: Boolean,
    val pinned: Boolean,
)

/** A recipe that could replace a planned item in any of [slots], at one portion costing [macros]. */
data class FixAlternative(val recipeId: String, val slots: Set<Slot>, val macros: Macros)

enum class FixKind { SWAP, SMALLER }

/** One change to one planned item: swap it for [recipeId] (one portion), or scale it by [factor]. */
data class PlanFix(
    val itemId: String,
    val kind: FixKind,
    val recipeId: String?,
    val factor: Double,
    val newMacros: Macros,
    val dayAfter: Macros,
    val deltaKcal: Double,
    val proteinOk: Boolean,
    val touchesBatch: Boolean,
)

/** A cooked batch; [order] breaks ties between batches cooked on the same day (later wins). */
data class BatchInfo(val recipeId: String, val date: LocalDate, val portions: Double, val order: Long = 0)

/** Portions of a recipe logged on a day. */
data class LoggedPortion(val recipeId: String, val date: LocalDate, val portions: Double)
