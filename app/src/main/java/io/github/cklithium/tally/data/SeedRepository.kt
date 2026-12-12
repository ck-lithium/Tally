package io.github.cklithium.tally.data

import android.content.Context
import androidx.room.withTransaction
import io.github.cklithium.tally.data.db.TallyDatabase
import io.github.cklithium.tally.data.seed.FoodsFile
import io.github.cklithium.tally.data.seed.SeedData
import io.github.cklithium.tally.data.settings.SettingsRepository
import io.github.cklithium.tally.data.db.Food
import java.io.File

/** Loads the bundled foods and recipes on first run and merges newer versions later. */
class SeedRepository(
    private val context: Context,
    private val db: TallyDatabase,
    private val settings: SettingsRepository,
) {
    private val downloadedFoods = File(context.filesDir, "foods.json")

    private fun bundledFoods(): FoodsFile =
        SeedData.parseFoods(context.assets.open("foods.json").bufferedReader().use { it.readText() })

    /** Newest food list this phone has seen: the bundled one, or a newer downloaded one. */
    private fun newestFoods(): FoodsFile {
        val bundled = bundledFoods()
        val downloaded = runCatching { SeedData.parseFoods(downloadedFoods.readText()) }.getOrNull()
        return if (downloaded != null && downloaded.version > bundled.version) downloaded else bundled
    }

    /** First run: load everything. App update with a newer bundled list: merge it. */
    suspend fun ensureSeeded() {
        val s = settings.current()
        val now = System.currentTimeMillis()
        val foods = bundledFoods()
        if (s.foodDataVersion == null || foods.version > s.foodDataVersion) {
            val merge = SeedData.mergeFoods(db.foods().getAll(), foods.foods, now)
            db.foods().upsertAll(merge.upserts)
            settings.setFoodData(foods.version, now)
        }
        val seed = SeedData.parseRecipes(context.assets.open("recipes.json").bufferedReader().use { it.readText() }, now)
        if (s.recipeDataVersion == null || seed.version > s.recipeDataVersion) {
            db.withTransaction {
                val merge = SeedData.mergeRecipes(db.recipes().getAll(), seed.recipes)
                db.recipes().upsertAll(merge.upserts)
                val existing = db.templates().getAll().map { it.id }.toSet()
                db.templates().upsertAll(seed.templates.filter { it.id !in existing })
            }
            settings.setRecipeDataVersion(seed.version)
        }
    }

    data class UpdateResult(val added: Int, val updated: Int, val version: String)

    /** Validate and merge a downloaded foods.json. Throws SeedFormatException if it is not valid. */
    suspend fun applyDownloadedFoods(text: String): UpdateResult {
        val file = SeedData.parseFoods(text)
        val now = System.currentTimeMillis()
        val merge = SeedData.mergeFoods(db.foods().getAll(), file.foods, now)
        db.foods().upsertAll(merge.upserts)
        val current = settings.current().foodDataVersion
        if (current == null || file.version >= current) {
            downloadedFoods.writeText(text)
            settings.setFoodData(file.version, now)
        }
        return UpdateResult(merge.added, merge.updated, file.version)
    }

    /** Default values of one seed food (for "Reset to default" in the food editor). */
    fun seedDefault(id: String): Food? =
        newestFoods().foods.firstOrNull { it.id == id }?.let { SeedData.toFood(it, System.currentTimeMillis()) }

    /** Put every seed food and recipe back to its default (also those deleted). User items are untouched. */
    suspend fun resetSeeds() {
        val now = System.currentTimeMillis()
        val seed = SeedData.parseRecipes(context.assets.open("recipes.json").bufferedReader().use { it.readText() }, now)
        db.withTransaction {
            db.foods().upsertAll(newestFoods().foods.map { SeedData.toFood(it, now) })
            db.recipes().upsertAll(seed.recipes)
            db.templates().upsertAll(seed.templates)
        }
    }
}
