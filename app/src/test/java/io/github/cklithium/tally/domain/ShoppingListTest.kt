package io.github.cklithium.tally.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ShoppingListTest {
    private val sat = LocalDate.of(2026, 12, 19)
    private val burrito = ShoppingDish(listOf(Ingredient("chicken", 600.0), Ingredient("rice", 180.0)), 1)
    private val teriyaki = ShoppingDish(listOf(Ingredient("chicken", 500.0), Ingredient("soy", 40.0)), 2)

    private fun used(date: LocalDate, id: String, portions: Double = 1.0) = DayMeal("$date-$id", date, Slot.LUNCH, id, portions)

    @Test fun `shared ingredients are summed and each food is listed once`() {
        val rows = ShoppingList.rows(listOf(burrito, teriyaki), setOf("rice", "banana"), emptyMap()).associateBy { it.foodId }
        assertEquals(setOf("chicken", "rice", "soy", "banana"), rows.keys)
        assertEquals(1600.0, rows.getValue("chicken").grams, 1e-9) // 600 + 2 × 500
        assertTrue(rows.getValue("rice").single)
        assertEquals(0.0, rows.getValue("banana").grams, 1e-9)
    }

    @Test fun `a bought food is open again when another dish needs more of it`() {
        val bought = mapOf("chicken" to 600.0, "banana" to 0.0)
        assertTrue(ShoppingList.rows(listOf(burrito), emptySet(), bought).first { it.foodId == "chicken" }.bought)
        assertFalse(ShoppingList.rows(listOf(burrito), emptySet(), bought).first { it.foodId == "rice" }.bought)
        assertFalse(ShoppingList.rows(listOf(burrito, teriyaki), emptySet(), bought).first { it.foodId == "chicken" }.bought)
        assertTrue(ShoppingList.rows(emptyList(), setOf("banana"), bought).single().bought)
    }

    @Test fun `a shopped dish is to cook until its portions are planned or eaten`() {
        val shopped = listOf(ShoppedDish("burrito", 3.0, sat))
        val two = listOf(used(sat.plusDays(2), "burrito"), used(sat.plusDays(3), "burrito"), used(sat.plusDays(3), "pizza"))
        assertEquals(setOf("burrito"), ShoppingList.toCook(shopped, two))
        assertEquals(setOf("burrito"), ShoppingList.toCook(shopped, two + used(sat.minusDays(1), "burrito"))) // before shopping
        assertEquals(emptySet<String>(), ShoppingList.toCook(shopped, two + used(sat.plusDays(4), "burrito")))
    }
}
