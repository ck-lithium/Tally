package io.github.cklithium.tally.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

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

    // ---------------------------------------------------------------------------------------------
    // "Fits my day" — target 2,300 kcal / 180 g protein, tolerance 115 kcal
    // ---------------------------------------------------------------------------------------------

    private val target = Macros(2300.0, 180.0, 235.0, 70.0)
    private val tol = MacroMath.tolerance(target.kcal)

    @Test fun `tolerance is 5 percent of target, at least 50, or the user's value`() {
        assertEquals(115.0, tol, 1e-9)
        assertEquals(50.0, MacroMath.tolerance(800.0), 1e-9)
        assertEquals(80.0, MacroMath.tolerance(2300.0, 80.0), 1e-9)
        assertEquals(115.0, MacroMath.tolerance(2300.0, -1.0), 1e-9) // invalid custom value ignored
    }

    @Test fun `cost of a food is per 100 g times grams`() {
        val egg = Macros(143.0, 12.6, 0.7, 9.5)
        assertEquals(71.5, MacroMath.foodCost(egg, 50.0).kcal, 1e-9)
        assertEquals(6.3, MacroMath.foodCost(egg, 50.0).protein, 1e-9)
    }

    @Test fun `cost of a batch recipe is one portion, never the whole batch`() {
        val batchTotal = Macros(1950.0, 180.0, 150.0, 60.0)
        assertEquals(650.0, MacroMath.recipeCost(batchTotal, 3, 1.0).kcal, 1e-9)
        assertEquals(487.5, MacroMath.recipeCost(batchTotal, 3, 0.75).kcal, 1e-9)
        assertEquals(1300.0, MacroMath.recipeCost(batchTotal, 3, 2.0).kcal, 1e-9)
        assertTrue(MacroMath.isBatch(listOf("lunch", "batch"), 1))
        assertTrue(MacroMath.isBatch(listOf("dessert"), 4))
        assertFalse(MacroMath.isBatch(listOf("dinner"), 1))
    }

    @Test fun `cost of a recipe by grams uses the cooked weight`() {
        val total = Macros(1950.0, 180.0, 150.0, 60.0)
        assertEquals(650.0, MacroMath.recipeCostByWeight(total, cookedWeightG = 1500.0, grams = 500.0).kcal, 1e-9)
        assertEquals(0.0, MacroMath.recipeCostByWeight(total, cookedWeightG = 0.0, grams = 500.0).kcal, 1e-9)
    }

    private val breakfast500 = Macros(500.0, 40.0, 50.0, 15.0)
    private val dinner600 = PlannedCost("dinner", Slot.DINNER, Macros(600.0, 50.0, 60.0, 20.0), ticked = false)

    @Test fun `available subtracts eaten and pending plans`() {
        // Breakfast of 500 logged, dinner planned at 600 not ticked: Lunch has 1,200 available.
        val b = MacroMath.dayBudget(target, breakfast500, listOf(dinner600), tol)
        assertEquals(1200.0, b.availableKcal, 1e-9)
        assertEquals(90.0, b.proteinToGo, 1e-9)
        assertEquals(listOf(Slot.DINNER), b.reservedSlots)
        assertEquals(2300.0 - 1200.0 + 650.0, b.after(Macros(650.0)).kcal, 1e-9)
    }

    @Test fun `ticked, swapped and same-slot plans are not reserved`() {
        val tickedLunch = PlannedCost("lunch", Slot.LUNCH, Macros(700.0), ticked = true)
        val snack = PlannedCost("snack", Slot.SNACK, Macros(200.0, 20.0), ticked = false)
        val plans = listOf(dinner600, tickedLunch, snack)
        assertEquals(800.0, MacroMath.dayBudget(target, Macros.ZERO, plans, tol).reserved.kcal, 1e-9)
        assertEquals(200.0, MacroMath.dayBudget(target, Macros.ZERO, plans, tol, excludeId = "dinner").reserved.kcal, 1e-9)
        // Planning into Dinner: the pending dinner is what is being chosen between.
        assertEquals(200.0, MacroMath.dayBudget(target, Macros.ZERO, plans, tol, planningSlot = Slot.DINNER).reserved.kcal, 1e-9)
    }

    @Test fun `with plans not reserved, available is target minus eaten`() {
        val b = MacroMath.dayBudget(target, breakfast500, listOf(dinner600), tol, reservePlans = false)
        assertEquals(1800.0, b.availableKcal, 1e-9)
        assertEquals(140.0, b.proteinToGo, 1e-9)
        assertEquals(emptyList<Slot>(), b.reservedSlots)
    }

    @Test fun `protein to go never goes below zero`() {
        val b = MacroMath.dayBudget(target, Macros(1500.0, 200.0), emptyList(), tol)
        assertEquals(0.0, b.proteinToGo, 0.0)
    }

    @Test fun `status boundaries`() {
        assertEquals(FitStatus.FITS, MacroMath.fitStatus(200.0, 200.0, tol)) // exactly at available
        assertEquals(FitStatus.TIGHT, MacroMath.fitStatus(200.01, 200.0, tol))
        assertEquals(FitStatus.TIGHT, MacroMath.fitStatus(315.0, 200.0, tol)) // exactly at available + tolerance
        assertEquals(FitStatus.OVER, MacroMath.fitStatus(315.01, 200.0, tol))
        // Floating-point noise at the boundary still counts as at the boundary.
        assertEquals(FitStatus.FITS, MacroMath.fitStatus(0.1 + 0.2, 0.3, tol))
        // Nothing left: everything is Tight or Over.
        assertEquals(FitStatus.TIGHT, MacroMath.fitStatus(100.0, 0.0, tol))
        assertEquals(FitStatus.OVER, MacroMath.fitStatus(100.0, -50.0, tol))
    }

    @Test fun `2100 eaten - hot chocolate fits, pudding is tight, pasta is over`() {
        val b = MacroMath.dayBudget(target, Macros(2100.0, 150.0), emptyList(), tol)
        assertEquals(FitStatus.FITS, b.status(170.0))
        assertEquals(FitStatus.TIGHT, b.status(250.0))
        assertEquals(FitStatus.OVER, b.status(650.0))
        assertEquals(450.0, 650.0 - b.availableKcal, 1e-9) // labelled "+450 kcal"
    }

    @Test fun `portion hint is the largest quarter at or above a half that fits`() {
        assertEquals(0.75, MacroMath.portionHint(400.0, 1.0, 300.0)!!, 1e-9)
        assertEquals(0.75, MacroMath.portionHint(400.0, 1.0, 399.0)!!, 1e-9)
        assertEquals(0.5, MacroMath.portionHint(400.0, 1.0, 200.0)!!, 1e-9) // exactly ½ fits
        assertNull(MacroMath.portionHint(400.0, 1.0, 199.0)) // not even ½
        assertEquals(1.75, MacroMath.portionHint(400.0, 2.0, 700.0)!!, 1e-9)
        assertNull(MacroMath.portionHint(400.0, 1.0, 500.0)) // the full amount already fits
        assertNull(MacroMath.portionHint(0.0, 1.0, 100.0))
        // 650 kcal pasta with 200 left: ½ portion is 325, too much.
        assertNull(MacroMath.portionHint(650.0, 1.0, 200.0))
    }

    @Test fun `grams hint rounds down to 10 g`() {
        assertEquals(120.0, MacroMath.gramsHint(1.43, 200.0, 180.0)!!, 1e-9) // 125.9 g -> 120 g
        assertNull(MacroMath.gramsHint(1.43, 200.0, 5.0))
        assertNull(MacroMath.gramsHint(1.0, 100.0, 300.0))
    }

    @Test fun `protein density and high protein label`() {
        assertEquals(10.0, MacroMath.proteinPer100kcal(Macros(500.0, 50.0)), 1e-9)
        assertTrue(MacroMath.isHighProtein(Macros(100.0, 8.0))) // exactly 8 g per 100 kcal
        assertFalse(MacroMath.isHighProtein(Macros(100.0, 7.9)))
        assertFalse(MacroMath.isHighProtein(Macros.ZERO))
        assertEquals(0.0, MacroMath.proteinPer100kcal(Macros.ZERO), 0.0)
    }

    private data class Item(val id: String, val status: FitStatus, val familiar: Boolean, val density: Double, val boxes: Boolean = false)

    @Test fun `browse order - fits first, then familiar, then protein density`() {
        val items = listOf(
            Item("over-recent", FitStatus.OVER, true, 12.0),
            Item("tight", FitStatus.TIGHT, false, 9.0),
            Item("fits-lean", FitStatus.FITS, false, 12.0),
            Item("fits-recent", FitStatus.FITS, true, 3.0),
            Item("fits-fat", FitStatus.FITS, false, 4.0),
            Item("box", FitStatus.OVER, false, 1.0, boxes = true),
        )
        val ordered = MacroMath.browseOrder(items, { it.status }, { it.familiar }, { it.density }, { it.boxes }).map { it.id }
        assertEquals(listOf("box", "fits-recent", "fits-lean", "fits-fat", "tight", "over-recent"), ordered)
    }

    // A day of 2,560 kcal / 185 g protein: breakfast 500, batch lunch 690, dinner 730, two snacks.
    private val overItems = listOf(
        FixItem("b", Slot.BREAKFAST, "oats", Macros(500.0, 50.0), batch = false, pinned = false),
        FixItem("l", Slot.LUNCH, "burrito", Macros(690.0, 62.0), batch = true, pinned = false),
        FixItem("d", Slot.DINNER, "pasta", Macros(730.0, 40.0), batch = false, pinned = false),
        FixItem("s1", Slot.SNACK, "pudding", Macros(300.0, 25.0), batch = false, pinned = true),
        FixItem("s2", Slot.SNACK, "almonds", Macros(340.0, 8.0), batch = false, pinned = false),
    )
    private val overDay = MacroMath.sum(overItems.map { it.macros })
    private val alternatives = listOf(
        FixAlternative("chicken-wrap", setOf(Slot.DINNER, Slot.LUNCH), Macros(500.0, 57.0)),
        FixAlternative("pizza", setOf(Slot.DINNER), Macros(390.0, 28.0)),
        FixAlternative("hot-choc", setOf(Slot.SNACK), Macros(160.0, 21.0)),
        FixAlternative("skyr", setOf(Slot.SNACK), Macros(140.0, 17.0)),
        FixAlternative("salad-tiny", setOf(Slot.DINNER), Macros(100.0, 5.0)),
    )

    @Test fun `fixes land in range and rank protein first, batch last, then smallest change`() {
        assertEquals(1860.0 + 700.0, overDay.kcal, 1e-9)
        val fixes = MacroMath.planFixes(target, tol, overDay, overItems, alternatives)
        assertEquals(3, fixes.size)
        fixes.forEach {
            assertTrue("${it.dayAfter.kcal}", it.dayAfter.kcal in (2300.0 - 200.0)..(2300.0 + 115.0))
            assertTrue(it.itemId != "s1") // pinned items are left alone
        }
        // Protein-keeping, non-batch fixes by smallest change: ½ almonds (−170), almonds → hot chocolate
        // (−180), ¾ pasta (−182.5). Halving breakfast (protein 160 g) and every lunch change rank lower.
        assertEquals(
            listOf(Triple("s2", FixKind.SMALLER, 0.5), Triple("s2", FixKind.SWAP, 1.0), Triple("d", FixKind.SMALLER, 0.75)),
            fixes.map { Triple(it.itemId, it.kind, it.factor) },
        )
        assertEquals("hot-choc", fixes[1].recipeId)
        assertEquals(listOf(-170.0, -180.0, -182.5), fixes.map { it.deltaKcal })
        assertTrue(fixes.all { it.proteinOk && !it.touchesBatch })
        // With more room, the protein-keeping batch lunch swap still comes after every non-batch one.
        val all = MacroMath.planFixes(target, tol, overDay, overItems, alternatives, limit = 100)
        val firstBatch = all.indexOfFirst { it.touchesBatch && it.proteinOk }
        assertEquals("l", all[firstBatch].itemId)
        assertTrue(all.take(firstBatch).all { it.proteinOk && !it.touchesBatch })
    }

    @Test fun `a fix that keeps protein beats a smaller one that does not`() {
        val items = listOf(
            FixItem("d", Slot.DINNER, "pasta", Macros(800.0, 70.0), batch = false, pinned = false),
            FixItem("rest", Slot.LUNCH, "x", Macros(1700.0, 110.0), batch = false, pinned = false),
        )
        val day = MacroMath.sum(items.map { it.macros }) // 2,500 kcal, 180 g
        val alts = listOf(
            FixAlternative("lean", setOf(Slot.DINNER), Macros(560.0, 65.0)), // -240 kcal, protein 175: ok
            FixAlternative("low-p", setOf(Slot.DINNER), Macros(680.0, 20.0)), // -120 kcal, protein 130: not ok
        )
        val fixes = MacroMath.planFixes(target, tol, day, items, alts)
        assertEquals("lean", fixes.first().recipeId)
        assertTrue(fixes.first().proteinOk)
        assertFalse(fixes.first { it.recipeId == "low-p" }.proteinOk)
    }

    @Test fun `batch lunch is touched only after other fixes`() {
        val items = listOf(
            FixItem("l", Slot.LUNCH, "burrito", Macros(700.0, 60.0), batch = true, pinned = false),
            FixItem("d", Slot.DINNER, "pasta", Macros(700.0, 60.0), batch = false, pinned = false),
            FixItem("rest", Slot.BREAKFAST, "x", Macros(1100.0, 80.0), batch = false, pinned = true),
        )
        val day = MacroMath.sum(items.map { it.macros }) // 2,500
        val fixes = MacroMath.planFixes(target, tol, day, items, emptyList(), limit = 4)
        // Only smaller portions: ¾ of either main lands at 2,325 (in range), ½ at 2,150 (in range).
        assertEquals(listOf("d", "d", "l", "l"), fixes.map { it.itemId })
        assertEquals(listOf(0.75, 0.5, 0.75, 0.5), fixes.map { it.factor })
    }

    @Test fun `no fix when no single change lands in range`() {
        val items = listOf(FixItem("x", Slot.DINNER, "huge", Macros(3500.0, 200.0), batch = false, pinned = false))
        assertEquals(emptyList<PlanFix>(), MacroMath.planFixes(target, tol, Macros(3500.0, 200.0), items, alternatives))
    }

    @Test fun `boxes left count down logged portions within 4 days`() {
        val mon = LocalDate.of(2026, 12, 14)
        val batches = listOf(BatchInfo("bowls", mon, 3.0))
        val logs = listOf(
            LoggedPortion("bowls", mon, 1.0),
            LoggedPortion("bowls", mon.plusDays(1), 0.5),
            LoggedPortion("bowls", mon.minusDays(1), 1.0), // before cooking: not this batch
            LoggedPortion("other", mon, 1.0),
        )
        assertEquals(1.5, MacroMath.boxesLeft(batches, logs, mon.plusDays(1))["bowls"]!!, 1e-9)
        assertEquals(1.5, MacroMath.boxesLeft(batches, logs, mon.plusDays(3))["bowls"]!!, 1e-9) // last day
        assertNull(MacroMath.boxesLeft(batches, logs, mon.plusDays(4))["bowls"]) // expired
        assertNull(MacroMath.boxesLeft(batches, logs, mon.minusDays(1))["bowls"]) // not cooked yet
        val finished = logs + LoggedPortion("bowls", mon.plusDays(2), 1.5)
        assertNull(MacroMath.boxesLeft(batches, finished, mon.plusDays(2))["bowls"]) // all eaten
        // A newer batch replaces the old one.
        val two = batches + BatchInfo("bowls", mon.plusDays(2), 4.0)
        assertEquals(4.0, MacroMath.boxesLeft(two, logs, mon.plusDays(2))["bowls"]!!, 1e-9)
    }
}
