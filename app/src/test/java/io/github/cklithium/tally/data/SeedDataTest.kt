package io.github.cklithium.tally.data

import io.github.cklithium.tally.data.seed.FoodRow
import io.github.cklithium.tally.data.seed.SeedData
import io.github.cklithium.tally.data.seed.SeedFormatException
import io.github.cklithium.tally.data.seed.StrictMacros
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.SeedTestFiles
import io.github.cklithium.tally.domain.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SeedDataTest {
    private val foods by lazy { SeedTestFiles.foods() }
    private val seed by lazy { SeedData.parseRecipes(SeedTestFiles.recipesText(), 0) }

    @Test fun `bundled foods parse with stable ids`() {
        assertTrue(foods.foods.size >= 60)
        val chicken = foods.foods.first { it.id == "chicken-breast-raw" }
        assertEquals("Chicken breast (raw)", chicken.name)
        assertEquals(listOf("chicken", "chicken fillet", "petto di pollo"), chicken.aliases)
        assertEquals("1 egg", foods.foods.first { it.id == "egg-whole" }.units.single().label)
        assertEquals(foods.foods.size, foods.foods.map { it.id }.toSet().size)
    }

    @Test fun `every recipe ingredient and template item points at a real food or recipe`() {
        val foodIds = foods.foods.map { it.id }.toSet()
        val recipeIds = seed.recipes.map { it.id }.toSet()
        assertEquals(23, seed.recipes.size)
        seed.recipes.forEach { r -> r.ingredients.forEach { assertTrue("${r.name}: ${it.foodId}", it.foodId in foodIds) } }
        val week = seed.templates.single { it.id == "sample-week" }
        week.items.forEach {
            val ok = if (it.kind == Kind.FOOD) it.refId in foodIds else it.refId in recipeIds
            assertTrue("template ${it.refId}", ok)
        }
        assertEquals(7, week.items.map { it.dayOfWeek }.toSet().size)
        assertEquals(4.0, week.items.single { it.refId == "egg-muffins" }.portions)
        assertEquals(180.0, week.items.single { it.kind == Kind.FOOD }.grams)
    }

    @Test fun `burrito bowl loses about 45 g protein per portion without chicken`() {
        val per100 = foods.foods.associate { it.id to it.per100g.toMacros() }
        val bowl = seed.recipes.single { it.id == "chicken-burrito-bowls" }
        val with = MacroMath.perPortion(MacroMath.recipeTotal(bowl.ingredients, per100::get), bowl.portions)
        val without = MacroMath.perPortion(MacroMath.recipeTotal(bowl.ingredients.filter { it.foodId != "chicken-breast-raw" }, per100::get), bowl.portions)
        assertEquals(45.0, with.protein - without.protein, 0.01)
    }

    @Test fun `merge adds new, updates unedited seed, never touches edited or user foods, deletes nothing`() {
        val now = 1L
        val row = { id: String, kcal: Double -> FoodRow(id, id, per100g = StrictMacros(kcal, 1.0, 1.0, 1.0)) }
        val existing = listOf(
            SeedData.toFood(row("seed-a", 100.0), 0),
            SeedData.toFood(row("seed-edited", 100.0), 0).copy(userEdited = true, per100g = Macros(999.0)),
            SeedData.toFood(row("user-food", 100.0), 0).copy(source = Source.USER),
            SeedData.toFood(row("seed-same", 50.0), 0),
            SeedData.toFood(row("seed-gone", 50.0), 0),
        )
        val incoming = listOf(row("seed-a", 110.0), row("seed-edited", 110.0), row("user-food", 110.0), row("seed-same", 50.0), row("new", 10.0))
        val r = SeedData.mergeFoods(existing, incoming, now)
        assertEquals(1, r.added)
        assertEquals(1, r.updated)
        assertEquals(setOf("seed-a", "new"), r.upserts.map { it.id }.toSet())
        assertEquals(110.0, r.upserts.first { it.id == "seed-a" }.per100g.kcal, 0.0)
    }

    @Test fun `invalid food files are rejected`() {
        listOf(
            "not json",
            """{"version":"1","foods":[]}""",
            """{"version":"1","foods":[{"id":"a","name":"","per100g":{"kcal":1,"protein":1,"carbs":1,"fat":1}}]}""",
            """{"version":"1","foods":[{"id":"a","name":"A","per100g":{"kcal":-1,"protein":1,"carbs":1,"fat":1}}]}""",
            """{"version":"1","foods":[{"id":"a","name":"A","per100g":{"kcal":1,"protein":1}}]}""",
        ).forEach { text ->
            try {
                SeedData.parseFoods(text); fail("accepted: $text")
            } catch (_: SeedFormatException) {
            }
        }
    }

    @Test fun `template entries parse`() {
        val f = SeedData.parseTemplateEntry(5, io.github.cklithium.tally.domain.Slot.SNACK, "food:apple=180")
        assertEquals(Kind.FOOD, f.kind); assertEquals("apple", f.refId); assertEquals(180.0, f.grams)
        val r = SeedData.parseTemplateEntry(2, io.github.cklithium.tally.domain.Slot.BREAKFAST, "egg-muffins*4")
        assertEquals(Kind.RECIPE, r.kind); assertEquals(4.0, r.portions)
    }
}
