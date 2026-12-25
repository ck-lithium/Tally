package io.github.cklithium.tally.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayPlannerTest {
    private val target = Macros(2300.0, 180.0)
    private val tol = 115.0

    private fun o(id: String, kcal: Double, protein: Double) = MealOption(id, 1.0, Macros(kcal, protein))

    private val options = mapOf(
        Slot.BREAKFAST to listOf(o("oats", 500.0, 50.0), o("scramble", 420.0, 40.0), o("shake", 330.0, 35.0)),
        Slot.LUNCH to listOf(o("burrito", 690.0, 62.0), o("teriyaki", 620.0, 55.0), o("wrap", 495.0, 57.0)),
        Slot.DINNER to listOf(o("cottage-pasta", 725.0, 80.0), o("roast", 530.0, 54.0), o("pizza", 385.0, 28.0), o("wrap", 495.0, 57.0)),
        Slot.SNACK to listOf(o("pudding", 295.0, 48.0), o("hot-choc", 155.0, 21.0), o("almonds", 210.0, 5.0)),
    )
    private val all = Slot.entries.toSet()

    private fun valid(s: DaySuggestion) =
        s.total.kcal in (2300.0 - 150.0)..(2300.0 + tol) && s.total.protein >= 170.0

    @Test fun `every suggestion is within range with enough protein`() {
        val result = DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, options))
        assertTrue(result.size >= 3)
        result.forEach { assertTrue("${it.total}", valid(it)) }
        // One recipe per main slot, at most two different snacks, never a recipe twice.
        result.forEach { s ->
            Slot.entries.filter { it != Slot.SNACK }.forEach { slot -> assertEquals(1, s.meals.count { it.first == slot }) }
            assertTrue(s.meals.count { it.first == Slot.SNACK } <= 2)
            assertEquals(s.meals.size, s.meals.map { it.second.recipeId }.toSet().size)
        }
        // At most one day per combination of main meals, best first.
        assertEquals(result.size, result.map { r -> r.meals.filter { it.first != Slot.SNACK }.map { it.second.recipeId } }.toSet().size)
        assertEquals(result.map { it.score }.sorted(), result.map { it.score })
    }

    @Test fun `deterministic for the same inputs`() {
        val input = DayPlanInput(target, tol, Macros.ZERO, all, options)
        assertEquals(DayPlanner.suggest(input), DayPlanner.suggest(input.copy(options = options.mapValues { it.value.reversed() })))
    }

    @Test fun `kept food counts and only remaining slots are filled`() {
        val eatenBreakfast = Macros(600.0, 45.0)
        val result = DayPlanner.suggest(DayPlanInput(target, tol, eatenBreakfast, setOf(Slot.LUNCH, Slot.DINNER, Slot.SNACK), options))
        assertTrue(result.isNotEmpty())
        result.forEach { s ->
            assertTrue(s.meals.none { it.first == Slot.BREAKFAST })
            assertEquals(eatenBreakfast.kcal + s.meals.sumOf { it.second.macros.kcal }, s.total.kcal, 1e-9)
            assertTrue(valid(s))
        }
    }

    @Test fun `a dinner from the last 3 days is not repeated`() {
        val result = DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, options, recentDinners = setOf("cottage-pasta", "roast")))
        assertTrue(result.isNotEmpty())
        assertTrue(result.none { s -> s.meals.any { it.first == Slot.DINNER && it.second.recipeId in setOf("cottage-pasta", "roast") } })
    }

    @Test fun `a batch planned on a neighbouring day and recent recipes are preferred`() {
        val base = DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, options)).first()
        val baseLunch = base.meals.first { it.first == Slot.LUNCH }.second.recipeId
        val other = listOf("burrito", "teriyaki").first { it != baseLunch }
        val withBatch = DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, options, batchNearby = setOf(other))).first()
        assertEquals(other, withBatch.meals.first { it.first == Slot.LUNCH }.second.recipeId)
        val withRecent = DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, options, recency = mapOf(other to 1.0))).first()
        assertTrue(withRecent.meals.any { it.second.recipeId == other })
    }

    @Test fun `a shopped dish is preferred, but never at the cost of the range`() {
        val base = DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, options)).first()
        val other = listOf("oats", "scramble", "shake").last { id -> base.meals.none { it.second.recipeId == id } }
        val result = DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, options, shopped = setOf(other)))
        assertTrue(result.first().meals.any { it.second.recipeId == other })
        result.forEach { assertTrue(valid(it)) }
    }

    @Test fun `when nothing is valid the closest days say how they miss`() {
        val input = DayPlanInput(target, tol, Macros(2200.0, 150.0), setOf(Slot.DINNER), options)
        assertEquals(emptyList<DaySuggestion>(), DayPlanner.suggest(input))
        val closest = DayPlanner.closest(input)
        assertEquals("pizza", closest.first().meals.single().second.recipeId)
        assertEquals("+290 kcal over target", DayPlanner.missText(closest.first().total, target, tol))
        assertTrue(closest.size in 3..DayPlanner.MAX_CLOSEST)
        // A day already far over has nothing close, and too little food says so too.
        assertEquals(emptyList<DaySuggestion>(), DayPlanner.closest(input.copy(fixed = Macros(4000.0, 200.0))))
        assertEquals("1,300 kcal under target · protein below target", DayPlanner.missText(Macros(1000.0, 90.0), target, tol))
        assertEquals("", DayPlanner.missText(Macros(2415.0, 170.0), target, tol))
    }

    @Test fun `nothing valid gives no suggestions`() {
        val tiny = options.mapValues { (_, list) -> list.map { it.copy(macros = Macros(100.0, 10.0)) } }
        assertEquals(emptyList<DaySuggestion>(), DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, all, tiny)))
        assertEquals(emptyList<DaySuggestion>(), DayPlanner.suggest(DayPlanInput(target, tol, Macros.ZERO, emptySet(), options)))
    }

    @Test fun `recipes already on the day are not suggested again`() {
        val result = DayPlanner.suggest(DayPlanInput(target, tol, Macros(500.0, 50.0), setOf(Slot.LUNCH, Slot.DINNER, Slot.SNACK), options, alreadyPlanned = setOf("wrap")))
        assertFalse(result.any { s -> s.meals.any { it.second.recipeId == "wrap" } })
    }

    @Test fun `shuffle pages through three at a time and wraps`() {
        val days = (1..7).map { DaySuggestion(listOf(Slot.SNACK to o("r$it", 1.0, 1.0)), Macros.ZERO, it.toDouble()) }
        assertEquals(listOf(1.0, 2.0, 3.0), DayPlanner.page(days, 0).map { it.score })
        assertEquals(listOf(4.0, 5.0, 6.0), DayPlanner.page(days, 1).map { it.score })
        assertEquals(listOf(7.0), DayPlanner.page(days, 2).map { it.score })
        assertEquals(listOf(1.0, 2.0, 3.0), DayPlanner.page(days, 3).map { it.score })
    }

    @Test fun `slot tags include the user's slot name`() {
        assertEquals(setOf(Slot.SNACK), slotsForTags(listOf("dessert")))
        assertEquals(setOf(Slot.DINNER, Slot.LUNCH), slotsForTags(listOf("Dinner", "lunch")))
        assertEquals(setOf(Slot.SNACK), slotsForTags(listOf("treats")) { if (it == Slot.SNACK) "Treats" else null })
        assertEquals(emptySet<Slot>(), slotsForTags(listOf("batch")))
    }
}
