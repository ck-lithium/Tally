package io.github.cklithium.tally.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate

class BatchPlannerTest {
    private val mon = LocalDate.of(2026, 12, 14)
    private val tue = mon.plusDays(1)
    private val wed = mon.plusDays(2)
    private val thu = mon.plusDays(3)
    private val monToWed = setOf(MONDAY, TUESDAY, WEDNESDAY)

    private val portions = mapOf("burrito" to 3, "chili" to 6, "muffins" to 12)
    private fun o(id: String, portions: Double = 1.0) = MealOption(id, portions, Macros(600.0, 50.0))
    private fun meal(date: LocalDate, slot: Slot, recipeId: String?, fixed: Boolean = false) =
        DayMeal("$date-$slot-$recipeId", date, slot, recipeId, 1.0, fixed)

    private fun boxes(day: LocalDate, meals: List<Pair<Slot, MealOption>>, days: Set<DayOfWeek> = monToWed, taken: List<DayMeal> = emptyList()) =
        BatchPlanner.boxes(day, meals, days, taken, portions::get).map { Triple(it.date, it.slot, it.meal.recipeId) }

    @Test fun `later days are the picked ones a batch lasts for`() {
        assertEquals(listOf(tue, wed), BatchPlanner.laterDays(mon, monToWed))
        assertEquals(listOf(wed), BatchPlanner.laterDays(tue, monToWed))
        assertEquals(emptyList<LocalDate>(), BatchPlanner.laterDays(wed, monToWed))
        assertEquals(emptyList<LocalDate>(), BatchPlanner.laterDays(thu, monToWed))
        assertEquals(emptyList<LocalDate>(), BatchPlanner.laterDays(mon, emptySet()))
        // Days need not be adjacent, but Friday is 4 days after Monday: too late for its boxes.
        assertEquals(listOf(wed), BatchPlanner.laterDays(mon, setOf(MONDAY, WEDNESDAY, FRIDAY)))
        // A run may cross into the next week.
        assertEquals(listOf(mon, tue), BatchPlanner.laterDays(mon.minusDays(1), setOf(SUNDAY, MONDAY, TUESDAY)))
    }

    @Test fun `a batch lunch or dinner is boxed for the same slot on the later days`() {
        assertEquals(listOf(Triple(tue, Slot.LUNCH, "burrito"), Triple(wed, Slot.LUNCH, "burrito")), boxes(mon, listOf(Slot.LUNCH to o("burrito"))))
        assertEquals(
            listOf(Triple(wed, Slot.LUNCH, "burrito"), Triple(wed, Slot.DINNER, "chili")),
            boxes(tue, listOf(Slot.LUNCH to o("burrito"), Slot.DINNER to o("chili"))),
        )
    }

    @Test fun `other days, other slots and single-portion recipes get no boxes`() {
        assertEquals(emptyList<Any>(), boxes(thu, listOf(Slot.LUNCH to o("burrito"))))
        assertEquals(emptyList<Any>(), boxes(mon, listOf(Slot.BREAKFAST to o("muffins"), Slot.DINNER to o("pizza"))))
    }

    @Test fun `never more boxes than one batch makes`() {
        val everyDay = DayOfWeek.entries.toSet()
        assertEquals(2, boxes(mon, listOf(Slot.LUNCH to o("burrito")), everyDay).size)
        assertEquals(3, boxes(mon, listOf(Slot.LUNCH to o("chili")), everyDay).size) // 4 days at most
        assertEquals(1, boxes(mon, listOf(Slot.LUNCH to o("burrito", 1.5)), everyDay).size)
        assertEquals(0, boxes(mon, listOf(Slot.LUNCH to o("burrito", 2.0)), everyDay).size)
    }

    @Test fun `a day whose slot is taken or that already has the recipe is left alone`() {
        val lunch = listOf(Slot.LUNCH to o("burrito"))
        assertEquals(listOf(Triple(wed, Slot.LUNCH, "burrito")), boxes(mon, lunch, taken = listOf(meal(tue, Slot.LUNCH, null))))
        assertEquals(listOf(Triple(wed, Slot.LUNCH, "burrito")), boxes(mon, lunch, taken = listOf(meal(tue, Slot.DINNER, "burrito"))))
        assertEquals(2, boxes(mon, lunch, taken = listOf(meal(tue, Slot.DINNER, "chili"))).size)
    }

    @Test fun `replanning the cooking day takes its boxes along, except eaten and pinned ones`() {
        val replaced = listOf(meal(mon, Slot.LUNCH, "burrito"))
        val around = listOf(meal(tue, Slot.LUNCH, "burrito", fixed = true), meal(wed, Slot.LUNCH, "burrito"), meal(wed, Slot.DINNER, "chili"), meal(thu, Slot.LUNCH, "burrito"))
        assertEquals(setOf(around[1].id), BatchPlanner.boxesOf(mon, replaced, around, monToWed, portions::get))
        assertEquals(emptySet<String>(), BatchPlanner.boxesOf(mon, replaced, around, emptySet(), portions::get))
    }

    @Test fun `replanning a later day keeps the other boxes of an earlier batch`() {
        val around = listOf(meal(mon, Slot.LUNCH, "burrito"), meal(wed, Slot.LUNCH, "burrito"))
        assertEquals(emptySet<String>(), BatchPlanner.boxesOf(tue, listOf(meal(tue, Slot.LUNCH, "burrito")), around, monToWed, portions::get))
    }

    @Test fun `a nearby batch is open until all its boxes are planned`() {
        val two = listOf(meal(tue, Slot.LUNCH, "burrito"), meal(wed, Slot.LUNCH, "burrito"))
        assertEquals(setOf("burrito"), BatchPlanner.openBatches(thu, two, portions::get))
        assertEquals(emptySet<String>(), BatchPlanner.openBatches(thu, two + meal(mon, Slot.LUNCH, "burrito"), portions::get))
        assertEquals(emptySet<String>(), BatchPlanner.openBatches(thu, listOf(meal(tue, Slot.LUNCH, "burrito"), meal(wed, Slot.DINNER, "pizza")), portions::get))
    }
}
