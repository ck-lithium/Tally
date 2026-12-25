package io.github.cklithium.tally.data

import io.github.cklithium.tally.data.db.LogEntry
import io.github.cklithium.tally.data.db.PlanItem
import io.github.cklithium.tally.data.db.ShoppingPick
import io.github.cklithium.tally.data.seed.SeedData
import io.github.cklithium.tally.data.settings.AppSettings
import io.github.cklithium.tally.domain.BatchPlanner
import io.github.cklithium.tally.domain.DayPlanInput
import io.github.cklithium.tally.domain.DayPlanner
import io.github.cklithium.tally.domain.FitStatus
import io.github.cklithium.tally.domain.FixAlternative
import io.github.cklithium.tally.domain.FixItem
import io.github.cklithium.tally.domain.FoodGroup
import io.github.cklithium.tally.domain.Kind
import io.github.cklithium.tally.domain.MacroMath
import io.github.cklithium.tally.domain.Macros
import io.github.cklithium.tally.domain.MealOption
import io.github.cklithium.tally.domain.SeedTestFiles
import io.github.cklithium.tally.domain.Slot
import io.github.cklithium.tally.domain.slotsForTags
import io.github.cklithium.tally.ui.components.AddMode
import io.github.cklithium.tally.ui.components.Amount
import io.github.cklithium.tally.ui.components.amountLabel
import io.github.cklithium.tally.ui.components.candidate
import io.github.cklithium.tally.ui.components.dayBudgetFor
import io.github.cklithium.tally.ui.components.defaultAmount
import io.github.cklithium.tally.ui.components.hintText
import io.github.cklithium.tally.ui.components.plannedDayTotal
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/** The change request's acceptance checks against the bundled foods and recipes (2,300 kcal / 180 g, tolerance 115). */
class FitsMyDaySeedTest {
    private val seed by lazy { SeedData.parseRecipes(SeedTestFiles.recipesText(), 0) }
    private val cat by lazy { Catalog(SeedTestFiles.foods().foods.map { SeedData.toFood(it, 0) }, seed.recipes) }
    private val settings = AppSettings()
    private val date = LocalDate.of(2026, 12, 17)

    private fun log(slot: Slot, kcal: Double, protein: Double = 0.0, planItemId: String? = null) =
        LogEntry("log-$slot-$kcal", date.toString(), slot, Kind.QUICK, null, null, null, "x", Macros(kcal, protein), planItemId, 0)

    private fun plan(id: String, slot: Slot, recipeId: String, portions: Double = 1.0) =
        PlanItem(id, date.toString(), slot, Kind.RECIPE, recipeId, portions, null, 0)

    @Test fun `settings default to 115 kcal tolerance, dimming on, plans reserved, fits-only off`() {
        assertEquals(115.0, settings.tolerance, 1e-9)
        assertTrue(settings.dimOver)
        assertTrue(settings.reservePlans)
        assertTrue(!settings.fitsOnly)
    }

    @Test fun `500 breakfast eaten and 600 dinner planned leaves 1,200 for lunch, and the burrito bowl fits at one portion`() {
        // A 600 kcal planned dinner: Smash burger tacos are ~460, so plan 600 kcal worth of a 1-portion recipe.
        val tacos = cat.recipes.getValue("smash-burger-tacos")
        val dinnerPortions = 600.0 / cat.perPortion(tacos).kcal
        val day = DayData(date, listOf(log(Slot.BREAKFAST, 500.0, 40.0)), listOf(plan("dinner", Slot.DINNER, tacos.id, dinnerPortions)))
        val budget = dayBudgetFor(day, cat, settings, Slot.LUNCH, AddMode.LOG)
        assertEquals(1200.0, budget.availableKcal, 1e-6)

        val amount = defaultAmount(cat, Kind.RECIPE, "chicken-burrito-bowls", null)
        assertEquals(Amount(portions = 1.0), amount)
        val c = cat.candidate(Kind.RECIPE, "chicken-burrito-bowls", amount, budget)!!
        assertEquals("1 of 3 portions", c.amountText)
        val wholeBatch = cat.recipeTotal(cat.recipes.getValue("chicken-burrito-bowls")).kcal
        assertEquals(wholeBatch / 3, c.cost.kcal, 1e-6) // ~690 per box, not ~2,070
        assertTrue(c.cost.kcal in 600.0..720.0)
        assertEquals(FitStatus.FITS, c.status)
        // A batch recipe defaults to its last-used portion count, never to grams or the batch.
        assertEquals(Amount(portions = 2.0), defaultAmount(cat, Kind.RECIPE, "chicken-burrito-bowls", Amount(portions = 2.0)))
        assertEquals(Amount(portions = 1.0), defaultAmount(cat, Kind.RECIPE, "chicken-burrito-bowls", Amount(grams = 400.0)))
    }

    @Test fun `with plans not reserved, available is target minus eaten`() {
        val day = DayData(date, listOf(log(Slot.BREAKFAST, 500.0)), listOf(plan("dinner", Slot.DINNER, "cottage-cheese-chicken-pasta")))
        val budget = dayBudgetFor(day, cat, settings.copy(reservePlans = false), Slot.LUNCH, AddMode.LOG)
        assertEquals(1800.0, budget.availableKcal, 1e-6)
    }

    @Test fun `2,100 eaten - hot chocolate fits, pudding is tight, pasta is over and labelled`() {
        val day = DayData(date, listOf(log(Slot.LUNCH, 2100.0, 150.0)), emptyList())
        val budget = dayBudgetFor(day, cat, settings, Slot.SNACK, AddMode.LOG)
        fun status(id: String) = cat.candidate(Kind.RECIPE, id, Amount(portions = 1.0), budget)!!
        assertEquals(FitStatus.FITS, status("protein-hot-chocolate").status) // ~156
        assertEquals(FitStatus.TIGHT, status("chocolate-protein-pudding").status) // ~293: 200 < 293 ≤ 315
        val pasta = status("cottage-cheese-chicken-pasta") // ~726
        assertEquals(FitStatus.OVER, pasta.status)
        assertEquals(pasta.cost.kcal - 200.0, pasta.cost.kcal - budget.availableKcal, 1e-6)
        assertNull(pasta.hint) // even ½ portion (~363) is over 200
    }

    @Test fun `an over recipe where three quarters fit shows the hint`() {
        // 600 left: the ~726 kcal pasta is Over (> 715), ¾ (~545) fits.
        val day = DayData(date, listOf(log(Slot.LUNCH, 1700.0, 100.0)), emptyList())
        val budget = dayBudgetFor(day, cat, settings, Slot.DINNER, AddMode.LOG)
        val pasta = cat.candidate(Kind.RECIPE, "cottage-cheese-chicken-pasta", Amount(portions = 1.0), budget)!!
        assertEquals(FitStatus.OVER, pasta.status)
        assertEquals(Amount(portions = 0.75), pasta.hint)
        assertEquals("¾ portion fits", hintText(pasta.hint!!))
        // The chip sets ¾ portion, which then Fits.
        assertEquals(FitStatus.FITS, cat.candidate(Kind.RECIPE, pasta.refId, pasta.hint!!, budget)!!.status)
        // Foods get a grams hint rounded to 10 g.
        val oil = cat.candidate(Kind.FOOD, "olive-oil", Amount(grams = 100.0), dayBudgetFor(DayData(date, listOf(log(Slot.LUNCH, 2000.0)), emptyList()), cat, settings, Slot.DINNER, AddMode.LOG))!!
        assertEquals(FitStatus.OVER, oil.status)
        assertEquals(30.0, oil.hint!!.grams!!, 1e-9) // 300 kcal left at ~8.84 kcal/g = 33.9 g -> 30 g
    }

    @Test fun `planning into a slot does not reserve that slot's pending items`() {
        val day = DayData(date, emptyList(), listOf(plan("d", Slot.DINNER, "cottage-cheese-chicken-pasta"), plan("l", Slot.LUNCH, "chicken-burrito-bowls")))
        val dinner = dayBudgetFor(day, cat, settings, Slot.DINNER, AddMode.PLAN)
        assertEquals(listOf(Slot.LUNCH), dinner.reservedSlots)
        val swap = dayBudgetFor(day, cat, settings, Slot.LUNCH, AddMode.LOG, swappingId = "l")
        assertEquals(listOf(Slot.DINNER), swap.reservedSlots)
    }

    @Test fun `suggest a day on an empty day gives at least 3 days in range with 170 g protein or more`() {
        val options = Slot.entries.associateWith { slot ->
            cat.recipes.values.filter { slot in slotsForTags(it.tags) }.map { MealOption(it.id, 1.0, cat.perPortion(it)) }
        }
        val days = DayPlanner.suggest(DayPlanInput(settings.effectiveTargets, settings.tolerance, Macros.ZERO, Slot.entries.toSet(), options))
        assertTrue("only ${days.size}", days.size >= 3)
        DayPlanner.page(days, 0).forEach {
            assertTrue("${it.total.kcal}", it.total.kcal in 2150.0..2415.0)
            assertTrue("${it.total.protein}", it.total.protein >= 170.0)
        }
        days.forEach { assertTrue(it.total.kcal in 2150.0..2415.0 && it.total.protein >= 170.0) }
    }

    @Test fun `with Monday to Wednesday picked, a batch lunch suggested on Monday covers all three, on Thursday only itself`() {
        val options = Slot.entries.associateWith { slot ->
            cat.recipes.values.filter { slot in slotsForTags(it.tags) }.map { MealOption(it.id, 1.0, cat.perPortion(it)) }
        }
        val day = DayPlanner.suggest(DayPlanInput(settings.effectiveTargets, settings.tolerance, Macros.ZERO, Slot.entries.toSet(), options))
            .first { d -> d.meals.any { it.first == Slot.LUNCH && it.second.recipeId == "chicken-burrito-bowls" } }
        val picked = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY)
        val monday = LocalDate.of(2026, 12, 14)
        fun boxes(on: LocalDate) = BatchPlanner.boxes(on, day.meals, picked, emptyList()) { id -> cat.recipes[id]?.takeIf(cat::isBatch)?.portions }
        assertEquals(listOf(monday.plusDays(1), monday.plusDays(2)), boxes(monday).map { it.date })
        assertTrue(boxes(monday).all { it.slot == Slot.LUNCH && it.meal.recipeId == "chicken-burrito-bowls" && it.meal.portions == 1.0 })
        assertTrue(boxes(monday.plusDays(3)).isEmpty())
    }

    @Test fun `batch-cooking days survive a backup and are empty in older ones`() {
        val picked = settings.copy(batchDays = setOf(DayOfWeek.MONDAY, DayOfWeek.SUNDAY))
        assertEquals(picked, Json.decodeFromString<AppSettings>(Json.encodeToString(picked)))
        assertTrue(Json.decodeFromString<AppSettings>("{}").batchDays.isEmpty())
    }

    @Test fun `every bundled category has a shopping group`() {
        fun group(id: String) = FoodGroup.of(cat.foods.getValue(id).category)
        assertEquals(FoodGroup.PROTEINS, group("egg-whole"))
        assertEquals(FoodGroup.PROTEINS, group("whey-protein-powder"))
        assertEquals(FoodGroup.FRUIT_VEG, group("spinach"))
        assertEquals(setOf("Sauces", "Sweet", "Other"), cat.foods.values.filter { FoodGroup.of(it.category) == FoodGroup.OTHER }.map { it.category }.toSet())
    }

    @Test fun `a backup made before the shopping list still reads`() {
        val new = BackupData(exportedAt = 0, settings = settings, foods = emptyList(), recipes = emptyList(), log = emptyList(), plan = emptyList(),
            templates = emptyList(), weighIns = emptyList(), shoppingPicks = listOf(ShoppingPick(Kind.RECIPE, "egg-muffins", 2, "2026-12-19")))
        assertEquals(new, Json.decodeFromString<BackupData>(Json.encodeToString(new)))
        val old = """{"exportedAt":0,"settings":{},"foods":[],"recipes":[],"log":[],"plan":[],"templates":[],"weighIns":[]}"""
        assertTrue(Json.decodeFromString<BackupData>(old).shoppingPicks.isEmpty())
    }

    @Test fun `fix it offers at most 3 fixes on an over day, each within range`() {
        // Pancakes, bolognese box, cottage cheese pasta, pudding and apple with almonds: ~2,460 kcal.
        val items = listOf(
            plan("b", Slot.BREAKFAST, "protein-pancakes"), plan("l", Slot.LUNCH, "beef-bolognese-with-pasta"),
            plan("d", Slot.DINNER, "cottage-cheese-chicken-pasta"), plan("s1", Slot.SNACK, "chocolate-protein-pudding"),
            plan("s2", Slot.SNACK, "apple-and-almonds"),
        )
        val day = DayData(date, emptyList(), items)
        val total = plannedDayTotal(day, cat)
        assertTrue("${total.kcal}", total.kcal > 2415.0)
        val fixItems = items.map {
            FixItem(it.id, it.slot, it.refId, cat.macrosFor(it.kind, it.refId, it.grams, it.portions)!!, cat.isBatchRecipe(it.kind, it.refId), it.pinned)
        }
        val alts = cat.recipes.values.map { FixAlternative(it.id, slotsForTags(it.tags), cat.perPortion(it)) }
        val fixes = MacroMath.planFixes(settings.effectiveTargets, settings.tolerance, total, fixItems, alts)
        assertTrue(fixes.size in 1..3)
        fixes.forEach { assertTrue("${it.dayAfter.kcal}", it.dayAfter.kcal in 2100.0..2415.0) }
        assertTrue(fixes.none { it.itemId == "l" }) // the cooked bolognese box is left alone
    }

    @Test fun `sample week preview adds every template item to an empty week`() {
        val week = seed.templates.single { it.id == "sample-week" }
        val monday = LocalDate.of(2026, 12, 14)
        val additions = DiaryRepository.templateAdditions(week.items, monday, emptyList())
        assertEquals(7, additions.size)
        assertEquals(week.items.size, additions.values.sumOf { it.size })
        // An item already planned in the same slot on that day is skipped, as when applying.
        val existing = listOf(PlanItem("x", monday.toString(), Slot.LUNCH, Kind.RECIPE, "chicken-burrito-bowls", 1.0, null, 0))
        assertEquals(week.items.size - 1, DiaryRepository.templateAdditions(week.items, monday, existing).values.sumOf { it.size })
    }

    @Test fun `batch amounts read as portions of the batch`() {
        assertEquals("¾ of 12 portions", cat.amountLabel(Kind.RECIPE, "egg-muffins", Amount(portions = 0.75)))
        assertEquals("1 portion", cat.amountLabel(Kind.RECIPE, "protein-pancakes", Amount(portions = 1.0)))
        assertNotNull(cat.candidate(Kind.FOOD, "egg-whole", defaultAmount(cat, Kind.FOOD, "egg-whole", null), null))
        assertEquals(Amount(grams = 50.0), defaultAmount(cat, Kind.FOOD, "egg-whole", null)) // 1 egg = 50 g
    }
}
