package io.github.cklithium.tally.domain

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.floor

/** Something on a day: a planned item or food already eaten. [recipeId] is null for foods and quick adds. */
data class DayMeal(
    val id: String,
    val date: LocalDate,
    val slot: Slot,
    val recipeId: String?,
    val portions: Double? = null,
    /** Eaten or pinned: never replaced. */
    val fixed: Boolean = false,
)

/** A box of a batch cooked on an earlier day. */
data class BatchBox(val date: LocalDate, val slot: Slot, val meal: MealOption)

/**
 * Batch-cooking days: a batch lunch or dinner suggested on one of them is also planned, in the same
 * slot, on the later ones its boxes last for ([MacroMath.BATCH_DAYS] days counting the cooking day).
 * On any other day a batch recipe is a single portion. In every function, batchPortions gives the
 * portions one batch makes, or null for a recipe that is not a batch.
 */
object BatchPlanner {
    private val SLOTS = setOf(Slot.LUNCH, Slot.DINNER)
    private const val EPS = 1e-6

    /** The batch-cooking days after [cookDay] that its boxes reach; none when it isn't one itself. */
    fun laterDays(cookDay: LocalDate, batchDays: Set<DayOfWeek>): List<LocalDate> =
        if (cookDay.dayOfWeek !in batchDays) emptyList()
        else (1L until MacroMath.BATCH_DAYS).map { cookDay.plusDays(it) }.filter { it.dayOfWeek in batchDays }

    /**
     * Boxes for the later days when [meals] are planned on [cookDay]. Never more than one batch makes;
     * a day whose slot is [taken], or that already has the recipe, is left alone.
     */
    fun boxes(
        cookDay: LocalDate,
        meals: List<Pair<Slot, MealOption>>,
        batchDays: Set<DayOfWeek>,
        taken: List<DayMeal>,
        batchPortions: (String) -> Int?,
    ): List<BatchBox> {
        val days = laterDays(cookDay, batchDays)
        return meals.filter { it.first in SLOTS }.flatMap { (slot, m) ->
            val made = floor((batchPortions(m.recipeId) ?: 0) / m.portions + EPS).toInt()
            days.filter { d -> taken.none { it.date == d && (it.slot == slot || it.recipeId == m.recipeId) } }
                .take((made - 1).coerceAtLeast(0))
                .map { BatchBox(it, slot, m) }
        }
    }

    /**
     * Ids of the boxes in [around] that came from the batches in [replaced] (planned items of
     * [cookDay] about to be replaced), so replanning the cooking day leaves no box of a batch that is
     * never cooked. If the recipe is also on an earlier day, the boxes may be from that batch and stay.
     */
    fun boxesOf(
        cookDay: LocalDate,
        replaced: List<DayMeal>,
        around: List<DayMeal>,
        batchDays: Set<DayOfWeek>,
        batchPortions: (String) -> Int?,
    ): Set<String> {
        val days = laterDays(cookDay, batchDays)
        return replaced
            .filter { r -> r.slot in SLOTS && r.recipeId?.let(batchPortions) != null }
            .filter { r -> around.none { it.recipeId == r.recipeId && it.date.isBefore(cookDay) } }
            .flatMap { r -> around.filter { !it.fixed && it.date in days && it.slot == r.slot && it.recipeId == r.recipeId } }
            .map { it.id }.toSet()
    }

    /** Batch recipes planned the day before or after [day] whose boxes are not all planned already. */
    fun openBatches(day: LocalDate, planned: List<DayMeal>, batchPortions: (String) -> Int?): Set<String> {
        val neighbours = setOf(day.minusDays(1), day.plusDays(1))
        return planned.filter { it.date in neighbours }.mapNotNull { it.recipeId }.filter { id ->
            val made = batchPortions(id) ?: return@filter false
            planned.filter { it.recipeId == id }.sumOf { it.portions ?: 0.0 } < made - EPS
        }.toSet()
    }
}
