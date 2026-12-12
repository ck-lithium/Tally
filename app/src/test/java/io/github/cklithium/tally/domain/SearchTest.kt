package io.github.cklithium.tally.domain

import io.github.cklithium.tally.data.seed.SeedData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SearchTest {
    private val items: List<Searchable> by lazy {
        val foods = SeedTestFiles.foods().foods.map { Searchable(it.id, Kind.FOOD, it.name, it.aliases) }
        val recipes = SeedData.parseRecipes(SeedTestFiles.recipesText(), 0).recipes.map { Searchable(it.id, Kind.RECIPE, it.name, it.tags) }
        foods + recipes
    }

    @Test fun `chicken breast is the first result`() {
        assertEquals("chicken-breast-raw", Search.rank(items, "chicken breast").first().id)
        assertEquals("chicken-breast-raw", Search.rank(items, "Chicken").first().id)
    }

    @Test fun `alias pollo finds chicken breast`() {
        assertEquals("chicken-breast-raw", Search.rank(items, "pollo").first().id)
    }

    @Test fun `accents and case are ignored`() {
        assertEquals("chicken-breast-raw", Search.rank(items, "PÓLLO").first().id)
        assertEquals(Search.normalize("creme brulee"), Search.normalize("Crème Brûlée"))
    }

    @Test fun `typos still find the food`() {
        assertEquals("broccoli", Search.rank(items, "brocoli").first().id)
        assertEquals("banana", Search.rank(items, "bananna").first().id)
    }

    @Test fun `exact alias beats starts-with`() {
        assertEquals("rice-white-basmati-dry", Search.rank(items, "rice").first().id)
        assertEquals("egg-whole", Search.rank(items, "egg").first().id)
        assertEquals("tuna-canned-in-water-drained", Search.rank(items, "tuna").first().id)
    }

    @Test fun `recipes appear alongside foods`() {
        val r = Search.rank(items, "chicken")
        assertTrue(r.any { it.kind == Kind.RECIPE })
    }

    @Test fun `recent boost does not jump a better tier`() {
        val r = Search.rank(items, "chicken breast", recentIds = setOf("chicken-burrito-bowls"))
        assertEquals("chicken-breast-raw", r.first().id)
    }
}

/** Reads the real seed files from the repo (unit tests run with the app module as working dir). */
object SeedTestFiles {
    private fun root(): File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "data/foods.csv").exists() }
    fun foodsJson(): String = File(root(), "app/build/generated/foods/foods.json").readText()
    fun foods() = SeedData.parseFoods(foodsJson())
    fun recipesText(): String = File(root(), "data/recipes.json").readText()
}
