package io.github.cklithium.tally.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MacroMathTest {
    private val chicken = Macros(120.0, 22.5, 0.0, 2.6)
    private val rice = Macros(360.0, 7.0, 79.0, 0.6)

    @Test fun `150 g chicken breast is 180 kcal and 33_8 g protein`() {
        val m = MacroMath.forGrams(chicken, 150.0)
        assertEquals(180.0, m.kcal, 1e-9)
        assertEquals(33.75, m.protein, 1e-9)
        assertEquals(180, MacroMath.roundKcal(m.kcal))
        assertEquals(34, MacroMath.roundGrams(m.protein))
    }

    @Test fun `recipe total, per portion and cooked weight`() {
        val foods = mapOf("chicken" to chicken, "rice" to rice)
        val ings = listOf(Ingredient("chicken", 600.0), Ingredient("rice", 180.0))
        val total = MacroMath.recipeTotal(ings, foods::get)
        assertEquals(720.0 + 648.0, total.kcal, 1e-9)
        assertEquals(135.0 + 12.6, total.protein, 1e-9)
        val pp = MacroMath.perPortion(total, 3)
        assertEquals(total.kcal / 3, pp.kcal, 1e-9)
        val byWeight = MacroMath.byCookedWeight(total, cookedWeightG = 1200.0, gramsEaten = 400.0)
        assertEquals(total.kcal / 3, byWeight.kcal, 1e-9)
    }

    @Test fun `missing food counts as zero`() {
        val total = MacroMath.recipeTotal(listOf(Ingredient("gone", 100.0))) { null }
        assertEquals(Macros.ZERO, total)
    }

    @Test fun `removing 600 g chicken drops per-portion protein by 45 g`() {
        val foods = mapOf("chicken" to chicken, "rice" to rice)
        val with = MacroMath.perPortion(MacroMath.recipeTotal(listOf(Ingredient("chicken", 600.0), Ingredient("rice", 180.0)), foods::get), 3)
        val without = MacroMath.perPortion(MacroMath.recipeTotal(listOf(Ingredient("rice", 180.0)), foods::get), 3)
        assertEquals(45.0, with.protein - without.protein, 1e-9)
    }

    @Test fun `recipe amount by portions or grams`() {
        val total = Macros(900.0, 90.0, 60.0, 30.0)
        assertEquals(150.0, MacroMath.recipeAmount(total, 3, null, 900.0, 0.5, null).kcal, 1e-9)
        assertEquals(300.0, MacroMath.recipeAmount(total, 3, 600.0, 900.0, null, 200.0).kcal, 1e-9)
        assertEquals(200.0, MacroMath.recipeAmount(total, 3, null, 900.0, null, 200.0).kcal, 1e-9) // raw weight fallback
    }

    @Test fun `rounding, remaining and shares`() {
        assertEquals(2300, MacroMath.roundKcal(2304.9))
        assertEquals(2310, MacroMath.roundKcal(2305.0))
        assertEquals(-100.0, MacroMath.remaining(Macros(2300.0), Macros(2400.0)).kcal, 1e-9)
        assertEquals(0.5, MacroMath.share(90.0, 180.0), 1e-9)
        assertEquals(0.0, MacroMath.share(90.0, 0.0), 1e-9)
    }

    @Test fun `portion scaling divides by three going from 3 to 1`() {
        assertEquals(200.0, MacroMath.scale(600.0, 3, 1.0), 1e-9)
        assertEquals(1200.0, MacroMath.scale(600.0, 3, 6.0), 1e-9)
    }

    @Test fun `auto carbs fill the remaining kcal`() {
        // 2300 - 180*4 - 70*9 = 950 kcal -> 237.5 g
        assertEquals(237.5, MacroMath.autoCarbs(2300.0, 180.0, 70.0), 1e-9)
        assertEquals(0.0, MacroMath.autoCarbs(500.0, 180.0, 70.0), 1e-9)
    }
}
